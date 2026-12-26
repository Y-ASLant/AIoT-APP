package compose.iot.core.transport

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import compose.iot.core.Credentials
import compose.iot.core.Entity
import compose.iot.core.Link
import compose.iot.core.Point
import compose.iot.core.Protocol
import compose.iot.core.Source
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HomeAssistantTest {
    private val token = Credentials(password = "loopback-token")
    private val states = """[{"entity_id":"light.desk","state":"on","attributes":{"friendly_name":"台灯","brightness":137}},
        {"entity_id":"sensor.temp","state":"22.5","attributes":{"unit_of_measurement":"°C"}}]"""

    @Test
    fun unchangedPollingIncludesAttributesAndControlsUseDomainServices() =
        networkTest { transport, events ->
            val calls = Channel<Pair<String, JSONObject>>(Channel.UNLIMITED)
            val server =
                server { exchange ->
                    when {
                        exchange.requestHeaders.getFirst("Authorization") != "Bearer ${token.password}" -> {
                            exchange.reply(401, "")
                        }

                        exchange.requestMethod == "GET" && exchange.requestURI.path == "/ha/api/states" -> {
                            exchange.reply(200, states)
                        }

                        exchange.requestURI.path == "/ha/api/services/switch/turn_on" -> {
                            exchange.reply(403, token.password)
                        }

                        exchange.requestMethod == "POST" -> {
                            val json = JSONObject(exchange.requestBody.bufferedReader().readText())
                            calls.trySend(exchange.requestURI.path to json)
                            exchange.reply(200, "[]")
                        }

                        else -> {
                            exchange.reply(404, "")
                        }
                    }
                }
            try {
                val source = source(server)
                transport.reconcile(source, token, setOf("light.desk"), null)
                events.awaitLink(source.id, Link.CONNECTED)
                repeat(2) {
                    val message = events.messages.receive()
                    assertEquals(source.id, message.id)
                    assertEquals("light.desk", message.topic)
                    val json = JSONObject(message.payload)
                    assertEquals("on", json.getString("state"))
                    assertEquals(137, json.getJSONObject("attributes").getInt("brightness"))
                }
                assertEquals(
                    listOf(Entity("light.desk", "台灯", "on", ""), Entity("sensor.temp", "sensor.temp", "22.5", "°C")),
                    transport.entities(source.id),
                )

                suspend fun call(
                    entity: String,
                    value: String,
                    service: String,
                ): JSONObject {
                    val point = Point(deviceId = "device", name = "test", topic = entity)
                    transport.call(source.id, entity, value, point)
                    val (path, json) = calls.receive()
                    assertEquals("/ha/api/services/$service", path)
                    assertEquals(entity, json.getString("entity_id"))
                    return json
                }
                assertEquals(137, call("light.desk", "137", "light/turn_on").getInt("brightness"))
                assertEquals(2.75, call("input_number.desk", "2.75", "input_number/set_value").getDouble("value"), 0.0)
                assertEquals("点亮", call("input_text.desk", "点亮", "input_text/set_value").getString("value"))
                call("input_button.desk", "press", "input_button/press")
                call("switch.desk", "off", "switch/turn_off")
                val failure = runCatching { call("switch.desk", "on", "switch/turn_on") }.exceptionOrNull()
                assertTrue(failure is IOException)
                assertFalse(token.password in failure?.message.orEmpty())
                transport.remove(source.id)
                assertTrue(runCatching { transport.entities(source.id) }.exceptionOrNull() is IOException)
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun failuresBackOffWithoutInventingStatesOrLeakingServerErrors() =
        networkTest { transport, events ->
            val times = Channel<Long>(Channel.UNLIMITED)
            var attempts = 0
            val server =
                server { exchange ->
                    times.trySend(System.nanoTime())
                    if (++attempts <= 2) exchange.reply(401, "denied ${token.password}") else exchange.reply(200, states)
                }
            try {
                val source = source(server)
                transport.reconcile(source, token, setOf("sensor.temp", "light.desk"), null)
                val first = times.receive()
                val second = times.receive()
                val third = times.receive()
                assertTrue(second - first >= 900_000_000L)
                assertTrue(third - second >= 1_900_000_000L)
                repeat(2) {
                    val diagnostic = events.diagnostics.receive()
                    assertTrue("401" in diagnostic)
                    assertFalse(token.password in diagnostic)
                }
                events.awaitLink(source.id, Link.CONNECTED)
                assertEquals("on", JSONObject(events.messages.receive().payload).getString("state"))
                assertEquals("22.5", JSONObject(events.messages.receive().payload).getString("state"))
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun twoSourcesKeepIndependentCredentialsForTheSameEntityId() =
        networkTest { transport, events ->
            val server =
                server { exchange ->
                    val reading =
                        when (exchange.requestHeaders.getFirst("Authorization")) {
                            "Bearer north" -> "5"
                            "Bearer south" -> "34"
                            else -> "0"
                        }
                    exchange.reply(200, states.replace("22.5", reading))
                }
            try {
                val north = source(server).copy(pollSeconds = 30)
                val south = source(server).copy(pollSeconds = 30)
                val topics = setOf("sensor.temp")
                transport.reconcile(north, Credentials(password = "north"), topics, null)
                transport.reconcile(south, Credentials(password = "south"), topics, null)
                val readings = List(2) { events.messages.receive() }.associate { it.id to JSONObject(it.payload).getString("state") }
                assertEquals(mapOf(north.id to "5", south.id to "34"), readings)
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun replacingCredentialsDropsPendingOldSnapshotEvenWithSameIdAndTopic() =
        networkTest { transport, events ->
            val oldStarted = Channel<Unit>(1)
            val release = CountDownLatch(1)
            val server =
                server { exchange ->
                    if (exchange.requestHeaders.getFirst("Authorization") == "Bearer old") {
                        oldStarted.trySend(Unit)
                        release.await(5, TimeUnit.SECONDS)
                        exchange.reply(200, states.replace("22.5", "0"))
                    } else {
                        exchange.reply(200, states)
                    }
                }
            try {
                val source = source(server)
                val topics = setOf("sensor.temp")
                transport.reconcile(source, Credentials(password = "old"), topics, null)
                oldStarted.receive()
                transport.remove(source.id)
                transport.reconcile(source, token, topics, null)
                release.countDown()
                val first = events.messages.receive()
                assertEquals(source.id, first.id)
                assertEquals("22.5", JSONObject(first.payload).getString("state"))
            } finally {
                release.countDown()
                server.stop(0)
            }
        }

    private fun source(server: HttpServer) =
        Source(
            name = "HA",
            protocol = Protocol.HA,
            url = "http://127.0.0.1:${server.address.port}/ha/",
            enabled = true,
            pollSeconds = 1,
        )

    private fun server(handler: (HttpExchange) -> Unit) =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange -> exchange.use(handler) }
            start()
        }

    private fun HttpExchange.reply(
        status: Int,
        body: String,
    ) {
        val bytes = body.toByteArray()
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.write(bytes)
    }
}

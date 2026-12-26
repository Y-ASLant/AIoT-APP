package compose.iot.core.transport

import compose.iot.core.Credentials
import compose.iot.core.Link
import compose.iot.core.Protocol
import compose.iot.core.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class MqttTest {
    @Test
    fun wildcardLevelsIncludeEmptySegmentsButNotSystemTopics() {
        val system = "\$SYS/uptime"
        val topics = setOf("a", "a/", "a/b/c", "abc", system)
        assertEquals(setOf("a/#", "abc", system), Interests(topics, "a/#").filters())
        assertEquals(setOf("#", system), Interests(topics, "#").filters())
        assertEquals(setOf("a/+", "a", "a/b/c", "abc", system), Interests(topics, "a/+").filters())
        assertFalse(Interests(emptySet(), "+/uptime").accepts(system))
        assertTrue(Interests(emptySet(), "\$SYS/#").accepts(system))
        assertTrue(Interests(emptySet(), "a/+/end").accepts("a//end"))
        assertFalse(Interests(emptySet(), "a/+/end").accepts("a/end"))
    }

    @Test
    fun incrementalSubscriptionsPublishAcknowledgementAndReconnect() =
        networkTest { transport, events ->
            ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5_000
                val source =
                    Source(
                        name = "test",
                        protocol = Protocol.MQTT,
                        url = "tcp://127.0.0.1:${server.localPort}",
                        enabled = true,
                        clientId = "panel",
                        qos = 1,
                        retain = true,
                        willTopic = "lwt",
                        willPayload = "offline",
                    )
                val topics = setOf("room/a", "room/b", "outdoors")
                transport.reconcile(source, Credentials(), topics, null)
                server.accept().use { socket ->
                    val peer = BrokerPeer(socket)
                    peer.subscribe(topics)
                    events.awaitLink(source.id, Link.CONNECTED)
                    transport.reconcile(source.copy(name = "renamed"), Credentials(), topics, null)
                    transport.reconcile(source, Credentials(), topics - "room/b", null)
                    peer.unsubscribe("room/b")
                    transport.reconcile(source, Credentials(), topics, "room/#")
                    peer.unsubscribe("room/a")
                    peer.subscribe(setOf("room/#"))
                    peer.send("room/a", "first")
                    peer.send("room/a", "second")
                    assertEquals(Receipt(source.id, "room/a", "first"), events.messages.receive())
                    assertEquals(Receipt(source.id, "room/a", "second"), events.messages.receive())

                    val publication = async(Dispatchers.IO) { transport.publish(source.id, "set", "go", 1, retain = true) }
                    val publish = peer.read(0x33)
                    assertEquals("set", publish.readUTF())
                    val packetId = publish.readUnsignedShort()
                    assertEquals("go", publish.readBytes().decodeToString())
                    assertFalse(publication.isCompleted)
                    peer.reply(0x40) { writeShort(packetId) }
                    publication.await()
                }
                events.awaitLink(source.id, Link.RETRYING)
                server.accept().use { socket ->
                    val peer = BrokerPeer(socket)
                    peer.subscribe(setOf("room/#", "outdoors"))
                    events.awaitLink(source.id, Link.CONNECTED)
                    transport.reconcile(source, Credentials(), topics, null)
                    peer.unsubscribe("room/#")
                    peer.subscribe(setOf("room/a", "room/b"))
                    peer.send("room/b", "restored")
                    assertEquals(Receipt(source.id, "room/b", "restored"), events.messages.receive())
                    transport.reconcile(source.copy(enabled = false), Credentials(), topics, null)
                    events.awaitLink(source.id, Link.DISABLED)
                    peer.read(0xe0)
                    assertTrue(runCatching { transport.publish(source.id, "set", "go", 0, false) }.exceptionOrNull() is IOException)
                }
            }
        }
}

/** A loopback MQTT 3.1.1 peer. All packets in this exchange have a one-byte remaining length. */
private class BrokerPeer(
    socket: Socket,
) {
    private val input = DataInputStream(socket.getInputStream())
    private val output = DataOutputStream(socket.getOutputStream())

    init {
        socket.soTimeout = 5_000
        val connect = read(0x10)
        assertEquals("MQTT", connect.readUTF())
        assertEquals(4, connect.readUnsignedByte())
        assertEquals(0x2e, connect.readUnsignedByte()) // clean session, retained QoS 1 will
        connect.readUnsignedShort()
        assertEquals("panel", connect.readUTF())
        assertEquals("lwt", connect.readUTF())
        assertEquals("offline", connect.readUTF())
        reply(0x20) { writeShort(0) }
    }

    fun read(header: Int): DataInputStream {
        assertEquals(header, input.read())
        val bytes = ByteArray(input.readUnsignedByte())
        input.readFully(bytes)
        return DataInputStream(ByteArrayInputStream(bytes))
    }

    fun reply(
        header: Int,
        body: DataOutputStream.() -> Unit,
    ) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).body()
        output.writeByte(header)
        output.writeByte(bytes.size())
        bytes.writeTo(output)
        output.flush()
    }

    fun subscribe(expected: Set<String>) {
        val packet = read(0x82)
        val id = packet.readUnsignedShort()
        val topics = mutableSetOf<String>()
        while (packet.available() != 0) {
            assertTrue(topics.add(packet.readUTF()))
            assertEquals(1, packet.readUnsignedByte())
        }
        assertEquals(expected, topics)
        reply(0x90) {
            writeShort(id)
            repeat(topics.size) { writeByte(1) }
        }
    }

    fun unsubscribe(topic: String) {
        val packet = read(0xa2)
        val id = packet.readUnsignedShort()
        assertEquals(topic, packet.readUTF())
        assertEquals(0, packet.available())
        reply(0xb0) { writeShort(id) }
    }

    fun send(
        topic: String,
        payload: String,
    ) = reply(0x30) {
        writeUTF(topic)
        write(payload.toByteArray())
    }
}

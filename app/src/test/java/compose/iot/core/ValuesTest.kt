package compose.iot.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class ValuesTest {
    private val point = Point(deviceId = "dev", name = "温度", topic = "room/state")

    @Test
    fun onePacketSupportsLiteralKeysPathsAndPlainText() {
        val packet = Packet("""{"a.b":7,"a":{"b":[{"value":100},{"value":-15}]}}""")
        assertEquals("7", packet.value(point.copy(path = "a.b")))
        assertEquals("7", packet.value(point.copy(path = "$['a.b']")))
        assertEquals("-1.50", packet.value(point.copy(path = "$.a.b[1].value", scale = 0.1, precision = 2)))
        assertEquals("on", readValue(point, "on"))
        assertThrows(IllegalArgumentException::class.java) { packet.value(point.copy(path = "$.a.b[*].value")) }
        assertThrows(IllegalArgumentException::class.java) { packet.value(point.copy(path = "missing")) }
        assertThrows(IllegalArgumentException::class.java) { readValue(point.copy(path = "state"), "{\"state\":null}") }
        assertThrows(IllegalArgumentException::class.java) { readValue(point.copy(scale = 2.0), "unavailable") }
    }

    @Test
    fun commandMappingInvertsSensorUnitsAndPreservesLiteralStringValues() {
        val converted = point.copy(path = "raw", commandField = "command", offset = 1.0, scale = 0.1, precision = 1)
        val wire = converted.wireValue("1.7")
        assertEquals("7", wire)
        val numeric = converted.copy(commandType = JsonValueType.NUMBER)
        val number =
            Json
                .parseToJsonElement(numeric.payload(wire))
                .jsonObject
                .getValue("command")
                .jsonPrimitive
        assertFalse(number.isString)
        assertEquals(7.0, number.content.toDouble(), 0.0)
        assertTrue(sameValue("1.70", readValue(converted, """{"raw":7}""")))
        assertEquals("""{"command":"001"}""", converted.payload("001"))
        assertEquals("""{"command":true}""", converted.copy(commandType = JsonValueType.BOOLEAN).payload("true"))
        assertThrows(IllegalArgumentException::class.java) { numeric.payload("stop") }
        assertEquals("up", point.payload("up"))
    }

    @Test
    fun deviceDeletionCascadesButTileDeletionNeverDropsSharedPoints() {
        val source = Source(name = "实验室", url = "ssl://example.org:8883", protocol = Protocol.MQTT)
        val device = Device(id = point.deviceId, sourceId = source.id, name = "温度计")
        val rule = Rule(pointId = point.id, type = RuleType.HIGH, threshold = 25.0)
        val board = Board(name = "实验室", tiles = listOf(Tile(pointId = point.id)))
        val config = Workspace(listOf(source), listOf(device), listOf(point), listOf(board), listOf(rule))
        val onlyRule = config.copy(boards = emptyList()).cleanReferences()
        assertTrue(point in onlyRule.points)
        assertTrue(rule in onlyRule.rules)
        val removed = onlyRule.copy(sources = emptyList()).cleanReferences()
        assertTrue(removed.rules.isEmpty())
        assertTrue(removed.devices.isEmpty())
        assertTrue(removed.points.isEmpty())
        assertTrue(
            removed.boards
                .single()
                .tiles
                .isEmpty(),
        )
    }

    @Test
    fun identicalTopicsAreRoutedBySourceAndDisabledDevicesAreExcluded() {
        val first = Source(name = "A", url = "ssl://a.example.org:8883", protocol = Protocol.MQTT, enabled = true)
        val second = first.copy(id = newId(), name = "B", url = "ssl://b.example.org:8883")
        val a = Device(id = point.deviceId, sourceId = first.id, name = "传感器")
        val b = a.copy(id = newId(), sourceId = second.id)
        val other = point.copy(id = newId(), deviceId = b.id)
        val config = Workspace(sources = listOf(first, second), devices = listOf(a, b), points = listOf(point, other))
        val routes = Routes(config)
        assertEquals(listOf(point), routes.bySource.getValue(first.id)[point.topic])
        assertEquals(listOf(other), routes.bySource.getValue(second.id)[point.topic])
        val disabled = Routes(config.copy(devices = listOf(a, b.copy(enabled = false))))
        assertNull(disabled.bySource[second.id])
        assertEquals(first, disabled.enabledSource(point))
    }

    @Test
    fun credentialsAndOldCachesDoNotMasqueradeAsLiveReadings() {
        val auth = Credentials("login", "secret-text")
        assertFalse(redact("value=secret-text", auth).contains(auth.password))
        assertFalse(redact("{\"access_token\":\"other-secret\"}", auth).contains("other-secret"))
        assertFalse(redact("HTTPS://login:key@host", auth).contains("key"))
        assertTrue(readingStatus(Reading("1", 0, true), point, 1000).contains("未知"))
        assertTrue(readingStatus(Reading("1", 1000), point, 301000).contains("过期"))
        assertNotNull(validateSource(Source(name = "bad", protocol = Protocol.HA, url = "https://user:pw@host")))
        assertFalse(validTopic("dev/+/set"))
        assertTrue(validFilter("dev/+/#"))
        assertFalse(validFilter("dev/#/value"))
    }
}

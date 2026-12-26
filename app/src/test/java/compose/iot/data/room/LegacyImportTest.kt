package compose.iot.data.room

import compose.iot.core.Control
import compose.iot.core.Credentials
import compose.iot.core.Protocol
import compose.iot.core.Style
import compose.iot.core.readValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyImportTest {
    private fun migrate(
        cards: List<LegacyCard> = emptyList(),
        history: List<LegacyHistory> = emptyList(),
        json: String? = null,
        mqtt: Map<String, Any> = emptyMap(),
        ha: Map<String, Any> = emptyMap(),
        switches: Map<String, Boolean> = emptyMap(),
        sliders: Map<String, Float> = emptyMap(),
    ) = importLegacy(cards, history, json, mqtt, ha, switches, sliders)

    @Test
    fun haOnlyMergesAliasesWithoutSendingAnythingToTheDefaultBroker() {
        val result =
            migrate(
                cards = listOf(LegacyCard("switch.desk", "书桌灯", "state", deviceType = "ACTUATOR", serverType = "HomeAssistant", isButtonStyle = true)),
                json = """[
                    {"topic":"homeassistant/switch.desk/state","jsonParam":"state","displayName":"旧灯名","serverType":"HomeAssistant"},
                    {"topic":"homeassistant/sensor.room/state","displayName":"室温","unitSuffix":"°C"},
                    {"topic":"homeassistant/sensor.room/state","displayName":"室温","unitSuffix":"°C"}
                ]""",
                ha = mapOf("server_url" to "ha.local:8123/", "access_token" to "dummy-token"),
                switches = mapOf("homeassistant/switch.desk/state:state" to false),
            )
        val source = result.workspace.sources.single()
        assertEquals(Protocol.HA, source.protocol)
        assertEquals("http://ha.local:8123", source.url)
        assertTrue(source.enabled)
        assertEquals(Credentials(password = "dummy-token"), result.credentials[source.id])
        assertEquals(listOf("书桌灯", "室温"), result.workspace.points.map { it.name })
        assertEquals(
            listOf(Control.SWITCH, Control.VALUE),
            result.workspace.boards
                .single()
                .tiles
                .map { it.control },
        )
        val lamp = result.workspace.points.first()
        assertEquals("switch.desk", lamp.topic)
        assertEquals("state", lamp.path)
        assertEquals("off", result.points.single { it.pointId == lamp.id }.value)
        assertTrue(result.notices.any { "冲突" in it })
        assertFalse(result.workspace.toString().contains("dummy-token"))
    }

    @Test
    fun explicitProtocolOutranksTopicPrefixAndOnlyTheRoomCardOwnsAmbiguousHistory() {
        val topic = "homeassistant/sensor.room/state"
        val result =
            migrate(
                cards = listOf(LegacyCard(topic, "MQTT", "state", serverType = "EMQX")),
                history = listOf(LegacyHistory(1, "$topic:state", "41", 10, "")),
                json = """[{"topic":"$topic","displayName":"HA","jsonParam":"state","serverType":"HomeAssistant"}]""",
            )
        val mqtt = result.workspace.points.single { it.name == "MQTT" }
        val ha = result.workspace.points.single { it.name == "HA" }
        assertEquals(topic, mqtt.topic)
        assertEquals("sensor.room", ha.topic)
        assertEquals(Protocol.MQTT, result.workspace.sourceFor(mqtt)?.protocol)
        assertEquals(Protocol.HA, result.workspace.sourceFor(ha)?.protocol)
        assertEquals(mqtt.id, result.samples.single().pointId)
        assertNull(result.points.single { it.pointId == ha.id }.value)
    }

    @Test
    fun badPreferenceItemsDoNotDiscardWorkingCardsOrInventState() {
        val result =
            migrate(
                json = """[
                    {"topic":"ctrl","displayName":"阀门","jsonParam":"open","deviceType":"ACTUATOR",
                     "isButtonStyle":true,"switchOnValue":"yes","switchOffValue":"no","cardStyle":"HIGHLIGHT"},
                    null, {}, {"topic":""},
                    {"topic":"ctrl","jsonParam":"position","deviceType":"ACTUATOR","isSliderStyle":true,
                     "sliderMin":-10,"sliderMax":10,"sliderStep":0.5},
                    {"topic":"ctrl","jsonParam":"fire","deviceType":"ACTUATOR","isPushButtonStyle":true,"buttonValue":"go"},
                    {"topic":"ctrl","jsonParam":"text","deviceType":"ACTUATOR"}
                ]""",
                sliders = mapOf("ctrl:position" to 0f),
            )
        val source = result.workspace.sources.single()
        assertEquals("tcp://mqtt.aslant.top:1883", source.url)
        assertEquals("ComposeApplication", source.clientId)
        assertFalse(source.enabled)
        assertTrue(result.credentials.isEmpty())
        assertEquals(1, result.workspace.devices.size)
        val (switch, slider, button) = result.workspace.points
        val tiles =
            result.workspace.boards
                .single()
                .tiles
        assertEquals(listOf(Control.SWITCH, Control.SLIDER, Control.BUTTON, Control.INPUT), tiles.map { it.control })
        assertEquals(Style.HIGHLIGHT, tiles.first().style)
        assertEquals("open", switch.commandField)
        assertEquals("yes", switch.onValue)
        assertEquals("no", switch.offValue)
        assertEquals("go", button.buttonValue)
        assertEquals(0.5f, slider.step, 0f)
        assertNull(result.points.single { it.pointId == switch.id }.value)
        assertEquals("0.0", result.points.single { it.pointId == slider.id }.value)
        assertTrue(result.samples.isEmpty())
        assertTrue(result.notices.any { "无法识别" in it })
    }

    @Test
    fun literalDollarFieldsAndDuplicateTimestampsKeepOriginalMeaning() {
        val field = "\$status"
        val result =
            migrate(
                cards = listOf(LegacyCard("dev:x", "状态", field)),
                history =
                    listOf(
                        LegacyHistory(1, "dev:x:$field", "old", 80, ""),
                        LegacyHistory(2, "dev:x:$field", "new", 80, ""),
                        LegacyHistory(3, "dev:x:$field", "late", 20, ""),
                        LegacyHistory(4, "deleted:point", "unrelated", 100, ""),
                    ),
                json = "[broken",
            )
        assertEquals("ok", readValue(result.workspace.points.single(), """{"$field":"ok"}"""))
        assertEquals("new", result.points.single().value)
        assertEquals(3, result.points.single().sampleCount)
        assertEquals(listOf("old", "new", "late"), result.samples.map { it.value })
    }

    @Test
    fun embeddedSecretsNeverBecomeShareableSourceUrls() {
        val result =
            migrate(
                mqtt = mapOf("server_ip" to "user:dummy@broker.local", "auto_connect" to true),
                ha = mapOf("server_url" to "https://ha.local/path?token=dummy", "access_token" to "dummy"),
            )
        assertTrue(result.workspace.sources.all { !it.enabled && it.url.isEmpty() })
        assertFalse("dummy" in result.workspace.toString())
        assertTrue(result.notices.none { "dummy" in it })
    }
}

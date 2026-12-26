package compose.iot.core.alerts

import compose.iot.core.Point
import compose.iot.core.Reading
import compose.iot.core.Rule
import compose.iot.core.RuleType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertStateTest {
    private val point = Point(id = "p", deviceId = "d", name = "电量", topic = "battery", staleSeconds = 60)
    private val high = Rule(id = "r", pointId = point.id, type = RuleType.HIGH, threshold = 20.0, cooldownSeconds = 10)
    private val offline = high.copy(type = RuleType.OFFLINE, threshold = 5.0)

    private fun restart(state: AlertState) = Json.decodeFromString<AlertState>(Json.encodeToString(state))

    @Test
    fun lowBatteryIsInclusiveButNumericLimitsAreStrict() {
        val low = high.copy(type = RuleType.LOW)
        val battery = high.copy(type = RuleType.BATTERY)
        val equal = Reading("20.00", 1000)
        assertEquals(false, high.abnormal(point, equal, 1000))
        assertEquals(false, low.abnormal(point, equal, 1000))
        assertEquals(true, battery.abnormal(point, equal, 1000))
        assertEquals(true, low.abnormal(point, Reading("-1", 1000), 1000))
        assertEquals(false, battery.abnormal(point, Reading("20.01", 1000), 1000))
    }

    @Test
    fun unknownDataNeitherRaisesNorClearsAnIncident() {
        val idle = AlertState(high, 1000)
        val open = idle.advance(high, point, Reading("21", 1000), 1000)
        assertTrue(open.active)
        for (sample in listOf(
            null,
            Reading("21", 1000),
            Reading("19", 1000),
            Reading("21", 61000, true),
            Reading("19", 61000, true),
            Reading("NaN", 61000),
            Reading("Infinity", 61000),
            Reading("offline", 61000),
        )) {
            assertNull(high.abnormal(point, sample, 61000))
            assertEquals(idle, idle.advance(high, point, sample, 61000))
            assertEquals(open, open.advance(high, point, sample, 61000))
        }
    }

    @Test
    fun ongoingIncidentDoesNotRearmAfterCooldownOrRestart() {
        val first = AlertState(high, 1000).advance(high, point, Reading("21", 1000), 1000)
        val restored = restart(first)
        assertEquals(first, restored.advance(high, point, Reading("40", 30000), 30000))
        val recovered = restored.advance(high, point, Reading("20", 31000), 31000)
        assertFalse(recovered.active)
        assertEquals(recovered, recovered.advance(high, point, Reading("19", 32000), 32000))
        assertTrue(recovered.advance(high, point, Reading("21", 33000), 33000).active)
    }

    @Test
    fun flappingDuringCooldownHasNoUnpairedRecoveryAndRechecksAtExpiry() {
        val open = AlertState(high, 1000).advance(high, point, Reading("21", 1000), 1000)
        val recovered = restart(open.advance(high, point, Reading("15", 2000), 2000))
        assertEquals(recovered, recovered.advance(high, point, Reading("22", 5000), 5000))
        assertEquals(recovered, recovered.advance(high, point, Reading("10", 6000), 6000))
        val sample = Reading("23", 9000)
        assertEquals(recovered, recovered.advance(high, point, sample, 10999))
        val again = recovered.advance(high, point, sample, 11000)
        assertTrue(again.active)
        assertEquals(11000L, requireNotNull(again.lastAlert))
    }

    @Test
    fun offlineTimerStartsAtFirstObservationWhenNoTimestampExists() {
        val idle = restart(AlertState(offline, 10000))
        val legacy = Reading("18", 0, cached = true)
        assertEquals(idle, idle.advance(offline, point, legacy, 14999))
        assertTrue(idle.advance(offline, point, null, 15000).active)
        assertTrue(idle.advance(offline, point, legacy, 15000).active)
    }

    @Test
    fun cachedTimestampCanProveSilenceButOnlyAnActualReportRestores() {
        val sample = Reading("18", 10000, cached = true)
        val idle = AlertState(offline, 14000)
        assertFalse(idle.advance(offline, point, sample, 14999).active)
        val open = restart(idle.advance(offline, point, sample, 15000))
        assertTrue(open.active)
        assertEquals(open, open.advance(offline, point, sample, 50000))
        assertEquals(open, open.advance(offline, point, sample.copy(time = 50000), 50000))
        assertFalse(open.advance(offline, point, Reading("19", 50000), 50000).active)
    }

    @Test
    fun notificationPreferenceEditsDoNotReopenAnIncident() {
        val open = AlertState(high, 1000).advance(high, point, Reading("21", 1000), 1000)
        assertTrue(open.matches(high.copy(recovery = false, cooldownSeconds = 0)))
        assertFalse(open.matches(high.copy(pointId = "another")))
        assertFalse(open.matches(high.copy(threshold = 30.0)))
        assertFalse(open.matches(offline))
    }
}

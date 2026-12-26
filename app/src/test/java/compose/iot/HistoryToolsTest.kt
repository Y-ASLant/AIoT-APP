package compose.iot

import compose.iot.core.LogEntry
import compose.iot.core.Point
import compose.iot.core.Reading
import compose.iot.ui.v2.HistorySeries
import compose.iot.ui.v2.formatMessage
import compose.iot.ui.v2.historyWindow
import compose.iot.ui.v2.matchesTopic
import compose.iot.ui.v2.receivedTopics
import compose.iot.ui.v2.writeHistoryCsv
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryToolsTest {
    @Test
    fun exportIncludesBothWindowEdgesAndTiedTimestampsWithoutEvaluatingCells() {
        val point = Point(id = "p", deviceId = "d", name = " =2+3", topic = "test", unit = "a,\"b")
        val samples =
            listOf(
                Reading("future", 21),
                Reading("-2.5", 20),
                Reading("\t@SUM(1,2)", 20),
                Reading("a\r\nb", 10),
                Reading("+1+2", 10),
                Reading("past", 9),
            )
        val rows = historyWindow(samples, 10, 20)
        val csv = buildString { writeHistoryCsv(point, rows) }
        assertEquals(
            "20,1970-01-01T00:00:00.020Z,\"' =2+3\",\"-2.5\",\"a,\"\"b\"\r\n" +
                "20,1970-01-01T00:00:00.020Z,\"' =2+3\",\"'\t@SUM(1,2)\",\"a,\"\"b\"\r\n" +
                "10,1970-01-01T00:00:00.010Z,\"' =2+3\",\"a\r\nb\",\"a,\"\"b\"\r\n" +
                "10,1970-01-01T00:00:00.010Z,\"' =2+3\",\"'+1+2\",\"a,\"\"b\"\r\n",
            csv.substringAfter("\r\n"),
        )
        assertTrue(historyWindow(samples, 11, 19).isEmpty())
    }

    @Test
    fun nonNumericSamplesBreakLinesAndDoNotSkewStatistics() {
        val series = HistorySeries(listOf("5", "offline", "NaN", "Infinity", "9").mapIndexed { i, text -> Reading(text, 10L - i) })
        assertEquals(2, series.count)
        assertEquals(5.0, series.minimum, 0.0)
        assertEquals(9.0, series.maximum, 0.0)
        assertEquals(7.0, series.mean, 0.0)
        assertTrue((1..3).all { series.values[it].isNaN() })
        val extremes = HistorySeries(listOf(Reading("1.7E308", 2), Reading("-1.7E308", 1)))
        assertEquals(0.0, extremes.mean, 0.0)
    }

    @Test
    fun mqttWildcardsRespectLevelBoundariesAndSystemTopics() {
        assertTrue(matchesTopic("home/#", "home"))
        assertFalse(matchesTopic("home/#", "home2/temperature"))
        assertTrue(matchesTopic("home/+/value", "home//value"))
        assertFalse(matchesTopic("home/+", "home"))
        assertTrue(matchesTopic("home/+", "home/"))
        assertFalse(matchesTopic("#", "\$SYS/load"))
        assertTrue(matchesTopic("\$SYS/+", "\$SYS/load"))
    }

    @Test
    fun topicTreeKeepsEmptyLevelsAndOnlyCountsInboundMessages() {
        val entries =
            listOf(
                LogEntry(4, "s", "a", "", "收到"),
                LogEntry(3, "s", "a//b", "", "收到"),
                LogEntry(2, "s", "a/b", "", "发送"),
                LogEntry(1, "s", "ab", "", "诊断"),
            )
        val root = receivedTopics(entries, null).single()
        assertEquals(2, root.received)
        assertEquals(1, root.exact)
        assertEquals("a/", receivedTopics(entries, "a").single().path)
        assertEquals("a//b", receivedTopics(entries, "a/").single().path)
    }

    @Test
    fun jsonFormattingPreservesLargeNumbersAndBoundsUntrustedNesting() {
        val text = """{"id":123456789012345678901234,"text":"${"[".repeat(80)}"}"""
        val pretty = requireNotNull(formatMessage(text))
        assertTrue('\n' in pretty)
        assertEquals(Json.parseToJsonElement(text), Json.parseToJsonElement(pretty))
        assertNull(formatMessage("[".repeat(1000) + "]".repeat(1000)))
        assertNull(formatMessage("{\"partial\":"))
    }
}

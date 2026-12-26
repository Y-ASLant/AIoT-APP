package compose.iot.ui.v2

import compose.iot.core.Point
import compose.iot.core.Reading
import java.time.Instant

/** Both endpoints are inclusive; duplicate timestamps must stay together. Newest first. */
internal fun historyWindow(
    samples: List<Reading>,
    start: Long,
    end: Long,
): List<Reading> {
    fun firstAtOrBefore(time: Long): Int {
        var low = 0
        var high = samples.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (samples[mid].time > time) low = mid + 1 else high = mid
        }
        return low
    }
    val from = firstAtOrBefore(end)
    val until = if (start == Long.MIN_VALUE) samples.size else firstAtOrBefore(start - 1)
    return when {
        from >= until -> emptyList()
        from == 0 && until == samples.size -> samples
        else -> samples.subList(from, until)
    }
}

internal class HistorySeries(
    val samples: List<Reading>,
) {
    var count = 0
        private set
    var minimum = Double.POSITIVE_INFINITY
        private set
    var maximum = Double.NEGATIVE_INFINITY
        private set
    var mean = 0.0
        private set

    // Keep non-numeric samples as breaks in the polyline, not zeroes.
    val values =
        DoubleArray(samples.size) { index ->
            val n = samples[index].value.toDoubleOrNull()
            if (n == null || !n.isFinite()) {
                Double.NaN
            } else {
                minimum = minOf(minimum, n)
                maximum = maxOf(maximum, n)
                count++
                // Subtraction of two valid, opposite-signed measurements can overflow.
                val delta = n - mean
                mean = if (delta.isFinite()) mean + delta / count else mean - mean / count + n / count
                n
            }
        }
}

private val signedNumber = Regex("[+-](?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")

private fun Appendable.csvCell(value: String) {
    append('"')
    val first = value.firstOrNull { !it.isWhitespace() && !it.isISOControl() && it.category != CharCategory.FORMAT }
    // Spreadsheet applications can evaluate formulas even inside quoted CSV cells.
    if (first != null && first in "=+-@＝＋－＠" && !signedNumber.matches(value)) append('\'')
    append(value.replace("\"", "\"\""))
    append('"')
}

internal fun Appendable.writeHistoryCsv(
    point: Point,
    samples: List<Reading>,
) {
    append("\uFEFF时间戳(ms),时间(UTC),数据点,值,单位\r\n")
    val name = buildString { csvCell(point.name) }
    val unit = buildString { csvCell(point.unit) }
    for (reading in samples) {
        if (reading.time > 0) {
            append(reading.time.toString()).append(',')
            append(Instant.ofEpochMilli(reading.time).toString()).append(',')
        } else {
            append(",,")
        }
        append(name).append(',')
        csvCell(reading.value)
        append(',').append(unit).append("\r\n")
    }
}

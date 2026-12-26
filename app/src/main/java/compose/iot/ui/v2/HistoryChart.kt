package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import compose.iot.core.Reading
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun TrendChart(
    samples: List<Reading>,
    modifier: Modifier = Modifier,
    staleSeconds: Int = 300,
) {
    val series = remember(samples) { HistorySeries(samples) }
    HistoryChart(series, staleSeconds, modifier)
}

@Composable
internal fun HistoryChart(
    series: HistorySeries,
    staleSeconds: Int,
    modifier: Modifier = Modifier,
) {
    val samples = series.samples
    val values = series.values
    val first = samples.indexOfFirst { it.time > 0 }
    val last = samples.indexOfLast { it.time > 0 }
    val color = MiuixTheme.colorScheme.primary
    val grid = MiuixTheme.colorScheme.dividerLine
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val style = MiuixTheme.textStyles.footnote2
    if (first < 0 || series.count == 0 || (first..last).none { values[it].isFinite() }) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("暂无带时间的数值记录", style = MiuixTheme.textStyles.body2, color = labelColor)
        }
        return
    }
    val start = samples[last].time
    val end = samples[first].time
    val (startLabel, endLabel) =
        remember(start, end) {
            val zone = ZoneId.systemDefault()
            val from = Instant.ofEpochMilli(start).atZone(zone)
            val to = Instant.ofEpochMilli(end).atZone(zone)
            val pattern =
                when {
                    from.year != to.year -> "yyyy-MM-dd"
                    from.dayOfYear != to.dayOfYear -> "MM-dd HH:mm"
                    end - start < 1000 -> "HH:mm:ss.SSS"
                    else -> "HH:mm:ss"
                }
            val formatter = DateTimeFormatter.ofPattern(pattern)
            formatter.format(from) to formatter.format(to)
        }
    Column(modifier.fillMaxWidth().height(128.dp)) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .semantics {
                    contentDescription = "趋势图，最小值 ${series.minimum}，最大值 ${series.maximum}"
                }.padding(4.dp)
                .drawWithCache {
                    val line = Path()
                    val markers = Path()
                    val radius = 2.5.dp.toPx()
                    val stroke = Stroke(2.dp.toPx())
                    val range = series.maximum - series.minimum
                    var previous = -1
                    var previousPoint = Offset.Zero
                    var isolated = false

                    fun mark() {
                        markers.addOval(Rect(previousPoint, radius))
                    }
                    for (i in last downTo first) {
                        val value = values[i]
                        if (!value.isFinite()) continue
                        val time = samples[i].time
                        val x = if (end == start) 0.5 else (time - start).toDouble() / (end - start)
                        val y =
                            when {
                                range == 0.0 -> 0.5
                                range.isFinite() -> (series.maximum - value) / range
                                else -> (series.maximum / 2 - value / 2) / (series.maximum / 2 - series.minimum / 2)
                            }
                        val point = Offset(size.width * x.toFloat(), size.height * y.toFloat())
                        if (previous == i + 1 && time - samples[previous].time <= staleSeconds * 1000L) {
                            line.lineTo(point.x, point.y)
                            isolated = isolated && previousPoint == point
                        } else {
                            if (isolated) mark()
                            line.moveTo(point.x, point.y)
                            isolated = true
                        }
                        previous = i
                        previousPoint = point
                    }
                    mark()
                    onDrawBehind {
                        for (i in 0..2) {
                            val y = size.height * i / 2
                            drawLine(grid, Offset(0f, y), Offset(size.width, y))
                        }
                        drawPath(line, color, style = stroke)
                        drawPath(markers, color)
                    }
                },
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(startLabel, style = style, color = labelColor)
            if (end != start) Text(endLabel, style = style, color = labelColor)
        }
    }
}

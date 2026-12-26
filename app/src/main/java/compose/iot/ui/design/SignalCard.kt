package compose.iot.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SignalCard(content: @Composable ColumnScope.(Color) -> Unit) {
    val primary = MiuixTheme.colorScheme.primary
    val base = Color(0xFF0C2832)
    val tint = lerp(primary, Color.White, .65f)
    val brush = remember(primary) { Brush.linearGradient(listOf(base, lerp(base, primary, .46f))) }
    AppCard(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = base, contentColor = Color.White)) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(brush).padding(horizontal = 18.dp, vertical = 14.dp)) {
            val showDiagram = maxWidth > 266.dp * LocalDensity.current.fontScale
            if (showDiagram) SignalDiagram(tint, Modifier.align(Alignment.CenterEnd).width(122.dp))
            Column(
                Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(end = if (showDiagram) 132.dp else 0.dp),
                verticalArrangement = Arrangement.Center,
            ) { content(tint) }
        }
    }
}

/** An abstract radio and three routed traces, never a simulated live reading. */
@Composable
private fun SignalDiagram(
    tint: Color,
    modifier: Modifier,
) {
    Canvas(modifier.aspectRatio(1.35f)) {
        scale(size.width / 135f, pivot = Offset.Zero) {
            val center = Offset(70f, 49f)
            val trace = tint.copy(.54f)
            for (x in 5..135 step 10) {
                for (y in 4..100 step 10) drawCircle(tint.copy(.22f), .8f, Offset(x.toFloat(), y.toFloat()))
            }

            fun route(
                a: Offset,
                b: Offset,
                end: Offset,
            ) {
                drawLine(trace, center, a, 1.5f, StrokeCap.Round)
                drawLine(trace, a, b, 1.5f, StrokeCap.Round)
                drawLine(trace, b, end, 1.5f, StrokeCap.Round)
                drawCircle(tint.copy(.14f), 9f, end)
                drawCircle(tint, 4f, end, style = Stroke(1.8f))
            }
            route(Offset(46f, 49f), Offset(26f, 29f), Offset(13f, 29f))
            route(Offset(89f, 49f), Offset(115f, 75f), Offset(126f, 75f))
            route(Offset(70f, 65f), Offset(46f, 89f), Offset(24f, 89f))
            drawCircle(tint.copy(.14f), 23f, center)
            drawCircle(tint.copy(.18f), 16f, center)
            drawCircle(tint, 11f, center)
            drawCircle(Color(0xFF13484C), 5f, center)
            val wave = Stroke(2.5f, cap = StrokeCap.Round)
            repeat(2) { index ->
                val r = 30f + 9f * index
                drawArc(tint, -126f, 72f, false, center - Offset(r, r), Size(r * 2, r * 2), style = wave)
            }
        }
    }
}

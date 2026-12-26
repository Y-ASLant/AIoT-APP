package compose.iot.ui.components

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import compose.iot.core.Point
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.math.RoundingMode
import kotlin.math.roundToInt

// Align to the configured minimum, including fractional steps and a short final interval.
internal class SliderScale(
    min: Float,
    max: Float,
    step: Float,
) {
    private val lower = min.toBigDecimal()
    private val upper = max.toBigDecimal()
    private val increment = step.toBigDecimal()
    val interiorSteps = (upper - lower).divide(increment, 0, RoundingMode.CEILING).toInt() - 1

    fun nearest(raw: Float): String {
        val value = raw.toBigDecimal()
        val steps = (value - lower).divideToIntegralValue(increment)
        val left = lower + steps * increment
        val right = (left + increment).min(upper)
        val nearest = if (value - left < right - value) left else right
        return nearest.stripTrailingZeros().toPlainString()
    }
}

@Composable
fun SliderCardContent(
    point: Point,
    externalValue: Float?,
    enabled: Boolean,
    continuousMode: Boolean,
    onToggleContinuousMode: (Boolean) -> Unit,
    onSend: (String) -> Unit,
) {
    val min = point.min
    val max = point.max
    val scale = remember(min, max, point.step) { SliderScale(min, max, point.step) }
    val reported = externalValue?.coerceIn(min, max) ?: min
    val range = remember(min, max) { min..max }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = enabled && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && LocalWindowInfo.current.isWindowFocused
    var draft by remember(scale, active) { mutableStateOf<String?>(null) }
    var sent by remember(scale, active) { mutableStateOf<String?>(null) }
    var lastSend by remember(scale, active) { mutableLongStateOf(0L) }
    var released by remember(scale, active) { mutableStateOf(false) }
    val current = draft?.toFloat() ?: reported

    Slider(
        value = current,
        valueRange = range,
        enabled = active,
        modifier =
            Modifier
                .padding(vertical = 10.dp)
                // Miuix also ends a drag on cancellation. Only a real pointer up commits a draft.
                .pointerInput(scale, active) {
                    if (!active) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        released = false
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                            if (change.id != down.id) break
                            if (!change.pressed) {
                                released = change.changedToUp()
                                break
                            }
                        }
                    }
                }
                // Miuix's SetProgress does not call onValueChangeFinished.
                .clearAndSetSemantics {
                    contentDescription = point.name
                    progressBarRangeInfo = ProgressBarRangeInfo(current, range, scale.interiorSteps)
                    if (!active) {
                        disabled()
                    } else {
                        setProgress { target ->
                            if (draft != null || !target.isFinite()) return@setProgress false
                            val value = scale.nearest(target.coerceIn(min, max))
                            if (value.toFloat() == externalValue) return@setProgress false
                            onSend(value)
                            true
                        }
                    }
                },
        onValueChange = { raw ->
            if (active) {
                val value = scale.nearest(raw.coerceIn(min, max))
                draft = value
                if (continuousMode && value != sent) {
                    val now = SystemClock.elapsedRealtime()
                    if (sent == null || now - lastSend >= 80) {
                        onSend(value)
                        sent = value
                        lastSend = now
                    }
                }
            }
        },
        onValueChangeFinished = {
            draft?.let { if (active && released && sent != it) onSend(it) }
            released = false
            sent = null
            draft = null
        },
    )
    val summary = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val caption = MiuixTheme.textStyles.footnote1
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(min.toString().removeSuffix(".0"), Modifier.weight(1f), style = caption, color = summary)
            Text(max.toString().removeSuffix(".0"), Modifier.weight(1f), textAlign = TextAlign.End, style = caption, color = summary)
        }
        SwitchCardContent(
            isOn = continuousMode,
            isLoading = draft != null,
            label = "实时发送",
            onToggle = onToggleContinuousMode,
        )
        val target = draft
        Text(
            when {
                target != null -> "目标 $target ${point.unit}"
                continuousMode -> "所有滑块实时发送"
                else -> "所有滑块松手发送"
            },
            style = caption,
            color = if (target == null) summary else MiuixTheme.colorScheme.primary,
        )
    }
}

@Composable
internal fun ColorChannelSlider(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(value.toString(), style = MiuixTheme.textStyles.subtitle)
        }
        Slider(
            value = value.toFloat(),
            valueRange = 0f..255f,
            modifier =
                Modifier.padding(vertical = 10.dp).semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..255f, 254)
                },
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
        )
    }
}

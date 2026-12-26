package compose.iot.ui.v2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import compose.iot.ui.components.*
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.design.StatusDot
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun PointControls(
    control: Control,
    point: Point,
    protocol: Protocol?,
    reading: Reading?,
    hub: Hub,
    enabled: Boolean,
    command: Command?,
    continuous: Boolean,
    onContinuous: (Boolean) -> Unit,
) {
    val value = reading?.value
    val busy = command == Command.SENDING

    fun send(payload: String) = hub.send(point.id, payload)
    if (!control.actuator && control != Control.LOG && value != null) SensorCardContent(value, point.unit)
    when (control) {
        Control.VALUE, Control.VIDEO -> {}

        Control.GAUGE, Control.BATTERY, Control.PROGRESS -> {
            val numeric = value?.toDoubleOrNull()?.takeIf { it.isFinite() }
            if (numeric != null) {
                val fraction = ((numeric - point.min) / (point.max.toDouble() - point.min)).coerceIn(0.0, 1.0)
                Meter(control, fraction.toFloat(), showPercent = point.unit != "%")
            } else if (value != null && value != "unknown") {
                Text("上报值不是数字", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }

        Control.INDICATOR -> {
            val state = switchState(point, value)
            val color =
                when (state) {
                    true -> MiuixTheme.colorScheme.primary
                    false -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    null -> MiuixTheme.colorScheme.outline
                }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(color)
                Text(
                    when (state) {
                        true -> "开启"
                        false -> "关闭"
                        null -> "状态未知"
                    },
                )
            }
        }

        Control.LOG, Control.CHART -> {
            HistoryPreview(hub, point, control, reading)
        }

        Control.SWITCH -> {
            val on = point.onValue
            val off = point.offValue
            val state = switchState(point, value)
            if (state == null) {
                // Never imply an unknown state is off, or require turning a device on to turn it off.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextButton(
                        text = "关闭",
                        onClick = { send(off) },
                        enabled = enabled && !busy,
                        modifier = Modifier.weight(1f),
                        minHeight = 48.dp,
                        insideMargin = PaddingValues(4.dp),
                    )
                    AppTextButton(
                        text = "开启",
                        onClick = { send(on) },
                        enabled = enabled && !busy,
                        modifier = Modifier.weight(1f),
                        minHeight = 48.dp,
                        insideMargin = PaddingValues(4.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            } else {
                SwitchCardContent(isOn = state, isLoading = !enabled || busy) { send(if (it) on else off) }
            }
        }

        Control.SLIDER -> {
            SliderCardContent(
                point = point,
                externalValue = value?.toFloatOrNull()?.takeIf { it.isFinite() },
                enabled = enabled,
                continuousMode = continuous,
                onToggleContinuousMode = onContinuous,
                onSend = ::send,
            )
        }

        Control.BUTTON -> {
            PushButtonCardContent(enabled, busy) { send(if (protocol == Protocol.HA) "press" else point.buttonValue) }
        }

        Control.INPUT -> {
            InputCardContent(enabled, command, ::send)
        }

        Control.RGB -> {
            ColorPicker(value, enabled && !busy, ::send)
        }

        Control.SELECT -> {
            val label = if (point.unit.isBlank()) "选择并发送" else "选择并发送（${point.unit}）"
            if (point.options.isEmpty()) {
                Text("请在设备页配置选项。")
            } else if (!enabled || busy) {
                BasicComponent(
                    title = label,
                    summary = value,
                    enabled = false,
                    modifier = Modifier.semantics { disabled() },
                    insideMargin = PaddingValues(0.dp),
                )
            } else {
                OptionPicker(
                    label = label,
                    value = value.orEmpty(),
                    choices = point.options,
                    framed = false,
                ) { index -> send(point.options[index]) }
            }
        }

        Control.DIRECTION, Control.JOYSTICK -> {
            MotionPad(control, enabled) { hub.send(point.id, it, motion = true) }
        }
    }
    // A fresh report must not move a slider or motion pad under the user's finger.
    if (value != null && control.actuator && (control != Control.SELECT || point.options.isEmpty())) {
        Text(
            if (point.unit.isBlank()) "上报值  $value" else "上报值  $value ${point.unit}",
            style = MiuixTheme.textStyles.body2,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun switchState(
    point: Point,
    value: String?,
): Boolean? =
    when {
        value == null -> {
            null
        }

        sameValue(point.onValue, value) -> {
            true
        }

        sameValue(point.offValue, value) -> {
            false
        }

        else -> {
            when (value.lowercase()) {
                "on", "true", "1" -> true
                "off", "false", "0" -> false
                else -> null
            }
        }
    }

@Composable
private fun Meter(
    control: Control,
    fraction: Float,
    showPercent: Boolean,
) {
    val track = MiuixTheme.colorScheme.outline
    val active = if (control == Control.BATTERY && fraction < 0.2f) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary
    val label = "${(fraction * 100).roundToInt()}%"
    when (control) {
        Control.PROGRESS -> {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinearProgressIndicator(progress = fraction, modifier = Modifier.weight(1f))
                if (showPercent) Text(label, style = MiuixTheme.textStyles.subtitle)
            }
        }

        Control.GAUGE -> {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                Canvas(
                    Modifier
                        .widthIn(max = 160.dp)
                        .fillMaxWidth()
                        .aspectRatio(1.85f)
                        .progressSemantics(fraction),
                ) {
                    val radius = size.width * 0.45f
                    val corner = Offset(size.width / 2 - radius, size.height - radius - size.width * 0.04f)
                    val arc = Size(radius * 2, radius * 2)
                    val stroke = Stroke(size.width * 0.08f, cap = StrokeCap.Round)
                    drawArc(track, 180f, 180f, false, corner, arc, style = stroke)
                    if (fraction > 0f) drawArc(active, 180f, fraction * 180f, false, corner, arc, style = stroke)
                }
                if (showPercent) Text(label, style = MiuixTheme.textStyles.headline2)
            }
        }

        Control.BATTERY -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Canvas(Modifier.size(72.dp, 36.dp).progressSemantics(fraction)) {
                    val inset = 5.dp.toPx()
                    val width = size.width - inset
                    val rounding = CornerRadius(inset)
                    drawRoundRect(active, size = Size(width, size.height), cornerRadius = rounding, style = Stroke(2.dp.toPx()))
                    drawRect(active, Offset(width, size.height / 3), Size(inset, size.height / 3))
                    drawRoundRect(active, Offset(inset, inset), Size((width - 2 * inset) * fraction, size.height - 2 * inset), rounding)
                }
                if (showPercent) Text(label, style = MiuixTheme.textStyles.headline2)
            }
        }

        else -> {}
    }
}

@Composable
private fun HistoryPreview(
    hub: Hub,
    point: Point,
    control: Control,
    reading: Reading?,
) {
    val samples by remember(hub, point.id, control) {
        val count = if (control == Control.LOG) 5 else 120
        hub.history(point.id, count)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    if (control == Control.CHART) {
        TrendChart(samples, Modifier.fillMaxWidth(), staleSeconds = point.staleSeconds)
    } else {
        val clock = remember { DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault()) }
        if (samples.isEmpty() && reading != null) SensorCardContent(reading.value, point.unit)
        samples.forEach { sample ->
            val time = if (sample.time > 0) clock.format(Instant.ofEpochMilli(sample.time)) else "时间未知"
            Text("$time  ${sample.value}", maxLines = 3, overflow = TextOverflow.Ellipsis, style = MiuixTheme.textStyles.footnote1)
        }
    }
}

@Composable
private fun ColorPicker(
    value: String?,
    enabled: Boolean,
    onSend: (String) -> Unit,
) {
    val reported =
        remember(value) {
            value
                ?.removePrefix("#")
                ?.takeIf { it.length == 6 }
                ?.toIntOrNull(16)
                ?.takeIf { it in 0..0xffffff } ?: 0
        }
    var draft by rememberSaveable { mutableStateOf<Int?>(null) }
    val rgb = draft ?: reported
    val hex = "#" + rgb.toString(16).padStart(6, '0').uppercase()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(28.dp)
                .background(Color(rgb or 0xff000000.toInt()), CircleShape)
                .border(1.dp, MiuixTheme.colorScheme.outline, CircleShape)
                .semantics { contentDescription = "预览色" },
        )
        Text(hex, style = MiuixTheme.textStyles.headline2)
    }
    ColorChannelSlider("红", rgb shr 16) { draft = (rgb and 0x00ffff) or (it shl 16) }
    ColorChannelSlider("绿", (rgb shr 8) and 255) { draft = (rgb and 0xff00ff) or (it shl 8) }
    ColorChannelSlider("蓝", rgb and 255) { draft = (rgb and 0xffff00) or it }
    AppButton(
        onClick = {
            onSend(hex)
            draft = null
        },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        minHeight = 48.dp,
        colors = ButtonDefaults.buttonColorsPrimary(),
    ) { Text("发送颜色", style = MiuixTheme.textStyles.button) }
}

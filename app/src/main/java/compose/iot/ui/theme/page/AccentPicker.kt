// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Accent.kt) — GPL-3.0
package compose.iot.ui.theme.page

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import compose.iot.ui.components.ColorAdjustment
import compose.iot.ui.components.LinkButton
import compose.iot.ui.theme.LocalSystemAccent
import compose.iot.ui.theme.accentColor
import top.yukonga.miuix.kmp.basic.HsvHueSlider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.RadioButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val accents =
    listOf(
        -1 to "系统取色",
        214 to "海蓝",
        260 to "紫罗兰",
        332 to "玫红",
        18 to "橘红",
        151 to "松绿",
        184 to "青碧",
    )

internal fun accentName(hue: Int) = accents.firstOrNull { it.first == hue }?.second ?: "自定义 $hue°"

@Composable
internal fun AccentPicker(
    hue: Int,
    onSelect: (Int) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val system = LocalSystemAccent.current
    var custom by rememberSaveable { mutableStateOf(accents.none { it.first == hue }) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "强调色 · ${accentName(hue)}",
                Modifier.weight(1f),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            LinkButton(if (custom) "收起" else "自定义", onClick = { custom = !custom })
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            accents.forEach { (value, name) ->
                val active = hue == value
                val swatch = remember(value, dark, system) { if (value < 0) system else accentColor(value, dark) }
                val ink = if (swatch.luminance() > .18f) Color.Black else Color.White
                Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                    RadioButton(
                        selected = active,
                        onClick = {
                            custom = false
                            onSelect(value)
                        },
                        colors = RadioButtonDefaults.radioButtonColors(selectedColor = ink),
                        modifier = Modifier.size(30.dp).background(swatch, CircleShape).semantics { contentDescription = name },
                    )
                    if (value < 0 && !active) {
                        Icon(MiuixIcons.Settings, contentDescription = null, modifier = Modifier.size(18.dp), tint = ink)
                    }
                }
            }
        }
        if (custom) HueSlider(hue, system, dark, onSelect)
    }
}

@Composable
private fun HueSlider(
    hue: Int,
    system: Color,
    dark: Boolean,
    onSelect: (Int) -> Unit,
) {
    val initial =
        remember(hue, system) {
            if (hue >= 0) {
                hue
            } else {
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(system.toArgb(), hsv)
                hsv[0].roundToInt() % 360
            }
        }
    var pending by remember(initial) { mutableStateOf<Int?>(null) }
    val select by rememberUpdatedState(onSelect)
    val draft = pending ?: initial
    val preview = remember(draft, dark) { accentColor(draft, dark) }
    // Keep the track stationary as the degree readout changes from one to three digits.
    val readoutWidth =
        with(LocalDensity.current) {
            MiuixTheme.textStyles.body2.fontSize
                .toDp() * 3
        }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ColorAdjustment(
            label = "自定义色相",
            value = draft.toFloat(),
            maximum = 359,
            unit = "°",
            onSet = { select(it.roundToInt()) },
            modifier =
                Modifier.weight(1f).pointerInput(initial) {
                    // HsvHueSlider has no finish callback. Save only after the drag.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        while (awaitPointerEvent(PointerEventPass.Final).changes.any { it.pressed }) {
                            // Observe without consuming the slider's drag or the page's scroll.
                        }
                        pending?.let(select)
                        pending = null
                    }
                },
        ) {
            HsvHueSlider(
                currentHue = draft.toFloat(),
                onHueChanged = { pending = (it * 360f).roundToInt().coerceAtMost(359) },
            )
        }
        Box(Modifier.size(24.dp).background(preview, CircleShape))
        Text(
            "$draft°",
            Modifier.widthIn(min = readoutWidth),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

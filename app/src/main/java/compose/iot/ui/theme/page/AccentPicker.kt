// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Accent.kt) — GPL-3.0
package compose.iot.ui.theme.page

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import compose.iot.ui.components.LinkButton
import compose.iot.ui.theme.LocalSystemAccent
import compose.iot.ui.theme.accentColor
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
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
                val interaction = remember { MutableInteractionSource() }
                val swatch = remember(value, dark, system) { if (value < 0) system else accentColor(value, dark) }
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .selectable(
                            selected = active,
                            role = Role.RadioButton,
                            interactionSource = interaction,
                            indication = null,
                            onClick = {
                                custom = false
                                onSelect(value)
                            },
                        ).semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .widthIn(max = 36.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .indication(interaction, LocalIndication.current)
                            .then(if (active) Modifier.border(2.dp, swatch, CircleShape) else Modifier)
                            .padding(4.dp)
                            .background(swatch, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active || value < 0) {
                            Icon(
                                if (active) MiuixIcons.Basic.Check else MiuixIcons.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (swatch.luminance() > .18f) Color.Black else Color.White,
                            )
                        }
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
    var draft by remember(hue, system) {
        val initial =
            if (hue >= 0) {
                hue
            } else {
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(system.toArgb(), hsv)
                hsv[0].roundToInt() % 360
            }
        mutableIntStateOf(initial)
    }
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
        Slider(
            value = draft.toFloat(),
            valueRange = 0f..359f,
            onValueChange = { draft = it.roundToInt() },
            onValueChangeFinished = { onSelect(draft) },
            colors =
                SliderDefaults.sliderColors(
                    foregroundColor = Color.Transparent,
                    backgroundColor = Color.Transparent,
                    thumbColor = Color.White,
                ),
            modifier =
                Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "自定义色相"
                        stateDescription = "$draft°"
                        setProgress {
                            draft = it.roundToInt().coerceIn(0, 359)
                            onSelect(draft)
                            true
                        }
                    }.drawWithCache {
                        val radius = size.height / 2f
                        val tones = (0..12).map { Color.hsl(it * 30f, .74f, .48f) }
                        val rainbow =
                            Brush.horizontalGradient(
                                colors = if (layoutDirection == LayoutDirection.Rtl) tones.asReversed() else tones,
                                startX = radius,
                                endX = size.width - radius,
                            )
                        onDrawBehind { drawRoundRect(rainbow, cornerRadius = CornerRadius(radius)) }
                    },
        )
        Box(Modifier.size(24.dp).background(preview, CircleShape))
        Text(
            "$draft°",
            Modifier.widthIn(min = readoutWidth),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Accent.kt) — GPL-3.0
package compose.iot.ui.theme.page

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import compose.iot.ui.components.LinkButton
import compose.iot.ui.theme.LocalSystemAccent
import compose.iot.ui.theme.accentColor
import kotlin.math.roundToInt

private val accents =
    listOf(
        -1 to "跟随系统",
        214 to "海蓝",
        260 to "紫罗兰",
        332 to "玫红",
        18 to "橘红",
        151 to "松绿",
        184 to "青碧",
    )

internal fun accentName(hue: Int) = accents.firstOrNull { it.first == hue }?.second ?: "自定义 · $hue°"

@Composable
internal fun AccentPicker(
    hue: Int,
    onSelect: (Int) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val c = MaterialTheme.colorScheme
    val system = LocalSystemAccent.current
    var custom by rememberSaveable {
        mutableStateOf(accents.none { it.first == hue })
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "强调色",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = c.onSurface,
            )
            LinkButton(if (custom) "收起" else "自定义", onClick = { custom = !custom })
        }
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accents.forEach { (value, name) ->
                val active = hue == value
                val swatch = remember(value, dark, system) { if (value < 0) system else accentColor(value, dark) }
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .selectable(active, role = Role.RadioButton) {
                            custom = false
                            onSelect(value)
                        }.semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .widthIn(max = 34.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .then(if (active) Modifier.border(2.dp, swatch, CircleShape) else Modifier)
                            .padding(4.dp)
                            .background(swatch, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active || value < 0) {
                            Icon(
                                if (active) Icons.Default.Check else Icons.Default.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (swatch.luminance() > .18f) Color.Black else Color.White,
                            )
                        }
                    }
                }
            }
        }
        if (custom) {
            val slider = remember(hue) { SliderState(if (hue < 0) 214f else hue.toFloat(), 0, 0f..359f) }
            val draft = slider.value.roundToInt()
            val preview = remember(draft, dark) { accentColor(draft, dark) }
            val direction = LocalLayoutDirection.current
            val rainbow =
                remember(direction) {
                    val tones = (0..12).map { Color.hsl(it * 30f, .74f, .55f) }
                    Brush.horizontalGradient(if (direction == LayoutDirection.Rtl) tones.asReversed() else tones)
                }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    modifier =
                        Modifier.weight(1f).semantics {
                            contentDescription = "自定义色相"
                            stateDescription = "$draft°"
                        },
                    onValueChangeFinished = { onSelect(slider.value.roundToInt()) },
                    colors = SliderDefaults.colors(thumbColor = preview),
                    track = { Spacer(Modifier.fillMaxWidth().height(9.dp).background(rainbow, CircleShape)) },
                )
                Box(Modifier.size(26.dp).background(preview, CircleShape))
            }
        }
    }
}

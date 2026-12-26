package compose.iot.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import compose.iot.core.Control
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.clipRowFeedback
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val Control.actuator: Boolean
    get() =
        when (this) {
            Control.SWITCH, Control.BUTTON, Control.INPUT, Control.SLIDER, Control.RGB,
            Control.SELECT, Control.JOYSTICK, Control.DIRECTION,
            -> true

            else -> false
        }

@Composable
internal fun ControlPicker(
    controls: List<Control>,
    value: Control,
    select: (Control) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var actuators by rememberSaveable { mutableStateOf(value.actuator) }
    val focus = LocalFocusManager.current
    BasicComponent(
        title = "控件类型",
        modifier = Modifier.clipRowFeedback().semantics { stateDescription = if (expanded) "已展开" else "已收起" },
        role = Role.Button,
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        onClick = {
            focus.clearFocus()
            actuators = value.actuator
            expanded = !expanded
        },
        endActions = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(value.label, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.primary)
                Icon(MiuixIcons.ChevronForward, null, Modifier.size(18.dp).rotate(if (expanded) -90f else 90f))
            }
        },
    )
    if (!expanded) return
    val (writable, display) = remember(controls) { controls.partition { it.actuator } }
    if (writable.isNotEmpty() && display.isNotEmpty()) {
        AppTabs(
            tabs = listOf("展示", "控制"),
            selectedTabIndex = if (actuators) 1 else 0,
            onTabSelected = { actuators = it == 1 },
        )
    }
    val options = if (display.isEmpty() || (actuators && writable.isNotEmpty())) writable else display
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth >= 336.dp * LocalDensity.current.fontScale) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { option ->
                        val active = option == value
                        AppButton(
                            onClick = {
                                select(option)
                                expanded = false
                            },
                            modifier = Modifier.weight(1f).semantics { selected = active },
                            colors = if (active) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                            minHeight = 48.dp,
                            cornerRadius = 14.dp,
                        ) {
                            Text(option.label, style = MiuixTheme.textStyles.body2, textAlign = TextAlign.Center)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

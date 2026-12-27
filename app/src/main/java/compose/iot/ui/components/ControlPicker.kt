package compose.iot.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import compose.iot.core.Control
import compose.iot.ui.design.clipRowFeedback
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowCascadingListPopup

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
    val focus = LocalFocusManager.current
    var expanded by remember { mutableStateOf(false) }
    val onSelect by rememberUpdatedState(select)
    val entries =
        remember(controls, value) {
            fun items(options: List<Control>) =
                options.map { option ->
                    DropdownItem(text = option.label, selected = option == value, onClick = { onSelect(option) })
                }

            val (command, display) = controls.partition { it.actuator }
            val menu =
                if (command.isEmpty() || display.isEmpty()) {
                    items(controls)
                } else {
                    listOf(
                        DropdownItem(text = "展示", children = items(display)),
                        DropdownItem(text = "控制", children = items(command)),
                    )
                }
            listOf(DropdownEntry(menu))
        }
    Box {
        BasicComponent(
            title = "控件类型",
            modifier = Modifier.clipRowFeedback(),
            role = Role.Button,
            insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
            onClick = {
                focus.clearFocus()
                expanded = true
            },
            endActions = {
                Text(value.label, Modifier.padding(end = 8.dp), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.primary)
                DropdownArrowEndAction(MiuixTheme.colorScheme.onSurfaceVariantActions)
            },
        )
        WindowCascadingListPopup(
            show = expanded,
            entries = entries,
            onDismissRequest = { expanded = false },
        )
    }
}

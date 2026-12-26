// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Components.kt, ThemePage.kt, PageScale.kt) — GPL-3.0
package compose.iot.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import androidx.compose.material3.Slider as MaterialSlider
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.TextField as MaterialTextField
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiContentColor

@Composable
internal fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (LocalAppearance.current.miuix) {
        Slider(value, onValueChange, modifier, enabled, valueRange, onValueChangeFinished = onValueChangeFinished)
    } else {
        val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
        state.value = value
        MaterialSlider(state, onValueChange, modifier, enabled, onValueChangeFinished)
    }
}

@Composable
internal fun AppRadioOption(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    summary: String? = null,
) {
    val padding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
    if (LocalAppearance.current.miuix) {
        RadioButtonPreference(
            title = title,
            selected = selected,
            onClick = onClick,
            summary = summary,
            radioButtonLocation = RadioButtonLocation.End,
            insideMargin = padding,
        )
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected, onClick = null)
        }
    }
}

// Read the slot's color after Material has applied its focused or disabled state.
@Composable
private fun materialSlot(content: (@Composable () -> Unit)?): (@Composable () -> Unit)? {
    if (content == null) return null
    return { CompositionLocalProvider(MiContentColor provides LocalContentColor.current, content = content) }
}

@Composable
internal fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) {
    if (LocalAppearance.current.miuix) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            cornerRadius = 16.dp,
            modifier = modifier,
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            keyboardOptions = keyboardOptions,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
        )
    } else {
        val hint: (@Composable () -> Unit)? =
            if (label.isEmpty()) {
                null
            } else {
                { Text(label, maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis) }
            }
        MaterialTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            label = if (useLabelAsPlaceholder) null else hint,
            placeholder = if (useLabelAsPlaceholder) hint else null,
            enabled = enabled,
            keyboardOptions = keyboardOptions,
            leadingIcon = materialSlot(leadingIcon),
            trailingIcon = materialSlot(trailingIcon),
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
        )
    }
}

@Composable
internal fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalAppearance.current.miuix) {
        Switch(checked, onCheckedChange, modifier.minimumInteractiveComponentSize())
    } else {
        MaterialSwitch(checked, onCheckedChange, modifier)
    }
}

private val miRowPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
private val materialRowPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)

@Composable
internal fun AppSwitchPreference(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    insideMargin: PaddingValues? = null,
    enabled: Boolean = true,
) {
    if (LocalAppearance.current.miuix) {
        // Keep the native draggable thumb, but expose a single labelled switch to TalkBack.
        SwitchPreference(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = title,
            summary = summary,
            enabled = enabled,
            insideMargin = insideMargin ?: miRowPadding,
            modifier =
                modifier.clearAndSetSemantics {
                    role = Role.Switch
                    toggleableState = ToggleableState(checked)
                    text = AnnotatedString(if (summary.isNullOrBlank()) title else "$title，$summary")
                    if (enabled) {
                        onClick {
                            onCheckedChange(!checked)
                            true
                        }
                    } else {
                        disabled()
                    }
                },
        )
    } else {
        ListItem(
            modifier =
                modifier.fillMaxWidth().toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ),
            enabled = enabled,
            contentPadding = insideMargin ?: materialRowPadding,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
            supportingContent = summary?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
            trailingContent = { MaterialSwitch(checked, null, enabled = enabled) },
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun AppEntry(
    title: String,
    description: String,
    icon: Int,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    AppArrowPreference(
        title = title,
        summary = description,
        startAction = {
            AppCard(
                modifier = Modifier.padding(end = 4.dp),
                cornerRadius = 14.dp,
                colors = CardDefaults.defaultColors(color = primary.copy(alpha = 0.1f)),
            ) {
                Icon(painterResource(icon), null, Modifier.padding(8.dp).size(24.dp), tint = primary)
            }
        },
        onClick = onClick,
    )
}

@Composable
internal fun AppArrowPreference(
    title: String,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    insideMargin: PaddingValues? = null,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    if (LocalAppearance.current.miuix) {
        ArrowPreference(
            title = title,
            summary = summary,
            startAction = startAction,
            insideMargin = insideMargin ?: miRowPadding,
            enabled = enabled,
            onClick = onClick,
            modifier =
                Modifier.semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (!enabled) disabled()
                },
        )
    } else {
        ListItem(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
            contentPadding = insideMargin ?: materialRowPadding,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
            leadingContent = materialSlot(startAction),
            supportingContent = summary?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

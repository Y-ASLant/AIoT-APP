package compose.iot.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val rowInset = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

@Composable
internal fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Badge(modifier = modifier.size(8.dp), containerColor = color)
}

@Composable
internal fun AppIconAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    iconModifier: Modifier = Modifier.size(22.dp),
    enabled: Boolean = true,
    primary: Boolean = false,
    tint: Color = if (primary) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
) {
    TooltipBox(text = label, enabled = enabled) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(48.dp).semantics { if (!enabled) disabled() },
            backgroundColor = if (primary) MiuixTheme.colorScheme.primary else Color.Unspecified,
            cornerRadius = if (primary) actionRadius else IconButtonDefaults.CornerRadius,
        ) {
            Icon(icon, label, iconModifier, tint = if (enabled) tint else MiuixTheme.colorScheme.disabledOnSurface)
        }
    }
}

@Composable
internal fun EntryIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier.size(36.dp).squircleSurface(colors.tertiaryContainer, 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.onTertiaryContainer)
    }
}

@Composable
internal fun AppEntry(
    title: String,
    icon: ImageVector,
    value: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    AppArrowPreference(
        title = title,
        startAction = { EntryIcon(icon, Modifier.padding(end = 4.dp)) },
        endActions = {
            if (value != null) {
                Text(
                    value,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
internal fun AppRadioOption(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    summary: String? = null,
    enabled: Boolean = true,
) {
    RadioButtonPreference(
        title = title,
        modifier = Modifier.clipRowFeedback(),
        enabled = enabled,
        selected = selected,
        onClick = onClick,
        summary = summary,
        radioButtonLocation = RadioButtonLocation.End,
        insideMargin = rowInset,
    )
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
    TextField(
        value = value,
        onValueChange = onValueChange,
        cornerRadius = actionRadius,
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
}

@Composable
internal fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
        Switch(checked, onCheckedChange)
    }
}

@Composable
internal fun AppSwitchPreference(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    insideMargin: PaddingValues = rowInset,
    enabled: Boolean = true,
) {
    SwitchPreference(
        checked = checked,
        onCheckedChange = onCheckedChange,
        title = title,
        summary = summary,
        enabled = enabled,
        insideMargin = insideMargin,
        modifier =
            modifier.clipRowFeedback().clearAndSetSemantics {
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
}

@Composable
internal fun AppArrowPreference(
    title: String,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
    insideMargin: PaddingValues = rowInset,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    ArrowPreference(
        title = title,
        summary = summary,
        startAction = startAction,
        endActions = endActions,
        insideMargin = insideMargin,
        enabled = enabled,
        onClick = onClick,
        modifier =
            Modifier.clipRowFeedback().semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
            },
    )
}

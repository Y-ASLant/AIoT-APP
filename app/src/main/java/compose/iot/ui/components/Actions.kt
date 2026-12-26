package compose.iot.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppDialog
import compose.iot.ui.design.AppRadioOption
import compose.iot.ui.design.AppSheet
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.design.AppTextField
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    AppTextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minHeight = 44.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        colors =
            ButtonDefaults.textButtonColors(
                color = Color.Transparent,
                disabledColor = Color.Transparent,
                textColor = if (destructive) colors.error else colors.primary,
            ),
        textStyle = MiuixTheme.textStyles.body1,
    )
}

@Composable
internal fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AppTextButton(
        text = label,
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected },
        enabled = enabled,
        cornerRadius = 24.dp,
        minHeight = 40.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
        colors = if (selected) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
        textStyle = MiuixTheme.textStyles.body2,
    )
}

@Composable
internal fun DialogActions(
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelText: String? = "取消",
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (cancelText != null) {
            AppTextButton(text = cancelText, onClick = onDismiss, modifier = Modifier.weight(1f))
        }
        AppTextButton(
            text = confirmText,
            onClick = onConfirm,
            enabled = confirmEnabled,
            modifier = Modifier.weight(1f),
            colors =
                if (destructive) {
                    ButtonDefaults.textButtonColorsPrimary(color = colors.error, textColor = colors.onError)
                } else {
                    ButtonDefaults.textButtonColorsPrimary()
                },
        )
    }
}

@Composable
internal fun ActionDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String = "确定",
    onConfirm: () -> Unit = onDismiss,
    cancelText: String? = null,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppDialog(title, onDismiss) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
            DialogActions(confirmText, onConfirm, onDismiss, cancelText, confirmEnabled, destructive)
        }
    }
}

@Composable
internal fun OptionPicker(
    label: String,
    value: String,
    choices: List<String>,
    framed: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val field: @Composable () -> Unit = {
        AppArrowPreference(
            title = label,
            summary = value.takeIf { it.isNotBlank() },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            enabled = choices.isNotEmpty(),
            onClick = {
                focus.clearFocus()
                expanded = true
            },
        )
    }
    if (framed) {
        AppCard(Modifier.fillMaxWidth()) { field() }
    } else {
        field()
    }
    if (expanded) {
        ChoiceSheet(
            title = label,
            choices = choices,
            selectedIndex = choices.indexOf(value),
            onDismiss = { expanded = false },
            onSelect = {
                expanded = false
                onSelect(it)
            },
        )
    }
}

/** Keep the original indices when searching: two devices may have the same display name. */
@Composable
internal fun ChoiceSheet(
    title: String,
    choices: List<String>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
    summary: ((Int) -> String)? = null,
    footer: @Composable () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val indices =
        remember(choices, query, summary) {
            val term = query.trim()
            choices.indices.filter { term.isEmpty() || choices[it].contains(term, true) || summary?.invoke(it)?.contains(term, true) == true }
        }
    AppSheet(
        title = title,
        onDismissRequest = onDismiss,
        insideMargin = DpSize(16.dp, 0.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.68f)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (choices.size > 8) {
                AppTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            LazyColumn(Modifier.weight(1f, fill = false).selectableGroup()) {
                if (indices.isEmpty()) item { Text("无匹配项", Modifier.padding(16.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
                items(indices, key = { it }) { index ->
                    AppRadioOption(
                        title = choices[index],
                        summary = summary?.invoke(index),
                        selected = selectedIndex == index,
                        onClick = { onSelect(index) },
                    )
                }
                item { footer() }
            }
            AppTextButton(text = "取消", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

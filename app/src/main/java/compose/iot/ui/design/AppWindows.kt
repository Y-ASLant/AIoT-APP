// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Hyper.kt, Components.kt) — GPL-3.0
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package compose.iot.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
internal fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    defaultWindowInsetsPadding: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val navigation: @Composable () -> Unit = {
        if (onBack != null) IconButton(onClick = onBack) { Icon(MiuixIcons.Back, contentDescription = "返回") }
    }
    if (LocalAppearance.current.miuix) {
        SmallTopAppBar(title, navigationIcon = navigation, actions = actions, defaultWindowInsetsPadding = defaultWindowInsetsPadding)
    } else {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = navigation,
            actions = actions,
            windowInsets = if (defaultWindowInsetsPadding) TopAppBarDefaults.windowInsets else WindowInsets(0),
        )
    }
}

@Composable
internal fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (LocalAppearance.current.miuix) {
        WindowDialog(show = true, title = title, onDismissRequest = onDismiss, content = content)
    } else {
        BasicAlertDialog(onDismissRequest = onDismiss) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    content()
                }
            }
        }
    }
}

@Composable
internal fun AppSheet(
    title: String,
    onDismissRequest: () -> Unit,
    insideMargin: DpSize,
    backgroundColor: Color = MiuixTheme.colorScheme.background,
    allowDismiss: Boolean = true,
    endAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (LocalAppearance.current.miuix) {
        WindowBottomSheet(
            show = true,
            title = title,
            onDismissRequest = onDismissRequest,
            insideMargin = insideMargin,
            backgroundColor = backgroundColor,
            allowDismiss = allowDismiss,
            endAction = endAction,
            content = content,
        )
    } else {
        val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = state,
            containerColor = backgroundColor,
            sheetGesturesEnabled = allowDismiss,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = allowDismiss, shouldDismissOnClickOutside = allowDismiss),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = insideMargin.width, vertical = insideMargin.height)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    endAction?.invoke()
                }
                content()
            }
        }
    }
}

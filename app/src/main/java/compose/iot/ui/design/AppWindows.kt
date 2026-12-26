package compose.iot.ui.design

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
internal fun PageHeader(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxHeight < 480.dp || maxWidth < 340.dp
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp).heightIn(min = if (compact) 56.dp else 72.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f).semantics { heading() },
                style = if (compact) MiuixTheme.textStyles.title2 else MiuixTheme.textStyles.title1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    }
}

@Composable
internal fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    defaultWindowInsetsPadding: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    SmallTopAppBar(
        title,
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(MiuixIcons.Back, "返回") }
        },
        actions = actions,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
    )
}

@Composable
internal fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    WindowDialog(show = true, title = title, onDismissRequest = onDismiss, cornerRadius = 22.dp, content = content)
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
    WindowBottomSheet(
        show = true,
        title = title,
        onDismissRequest = onDismissRequest,
        cornerRadius = 22.dp,
        insideMargin = insideMargin,
        backgroundColor = backgroundColor,
        allowDismiss = allowDismiss,
        endAction = endAction,
        content = content,
    )
}

package compose.iot.ui.v2

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.design.AppTopBar
import compose.iot.ui.design.SectionHeading
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorPage(
    title: String,
    close: () -> Unit,
    secure: Boolean = false,
    body: @Composable ColumnScope.(compact: Boolean) -> Unit,
) {
    if (secure) {
        val window = requireNotNull(LocalActivity.current).window
        DisposableEffect(window) {
            val flag = WindowManager.LayoutParams.FLAG_SECURE
            val alreadySecure = window.attributes.flags and flag != 0
            if (!alreadySecure) window.addFlags(flag)
            onDispose { if (!alreadySecure) window.clearFlags(flag) }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            // A landscape keyboard can leave less than two normal toolbar heights for the form.
            val compact = WindowInsets.isImeVisible && maxHeight < 220.dp
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!compact) AppTopBar(title, onBack = close, defaultWindowInsetsPadding = false)
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().weight(1f)) { body(compact) }
            }
        }
    }
}

@Composable
internal fun FormSection(
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) SectionHeading(title)
        AppCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
internal fun EditorActions(
    action: String,
    enabled: Boolean,
    onAction: () -> Unit,
    compact: Boolean,
    error: String? = null,
    secondary: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 2.dp else 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (error != null && !compact) {
            Text(
                error,
                modifier = Modifier.heightIn(max = 52.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite },
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            secondary?.invoke()
            AppTextButton(
                text = action,
                onClick = onAction,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                minHeight = if (compact) 40.dp else 50.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = if (compact) 4.dp else 10.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
internal fun EditorForm(
    title: String,
    close: () -> Unit,
    error: String?,
    save: () -> Unit,
    action: String = "保存",
    secure: Boolean = false,
    body: @Composable ColumnScope.() -> Unit,
) {
    EditorPage(title, close, secure) { compact ->
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = body,
        )
        EditorActions(action, enabled = error == null, onAction = save, compact = compact, error = error)
    }
}

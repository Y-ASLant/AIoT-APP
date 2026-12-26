package compose.iot.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import compose.iot.ui.design.AppButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PushButtonCardContent(
    enabled: Boolean,
    busy: Boolean,
    onPress: () -> Unit,
) {
    AppButton(
        onClick = onPress,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled && !busy,
        minHeight = 48.dp,
        colors = ButtonDefaults.buttonColorsPrimary(),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.semantics { contentDescription = "执行中" },
                size = 20.dp,
            )
        } else {
            Text("执行", style = MiuixTheme.textStyles.button)
        }
    }
}

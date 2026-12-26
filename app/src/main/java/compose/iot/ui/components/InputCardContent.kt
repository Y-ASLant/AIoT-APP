package compose.iot.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import compose.iot.core.Command
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppTextField
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun InputCardContent(
    enabled: Boolean,
    command: Command?,
    onSend: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(command) {
        if (command == Command.SENT || command == Command.CONFIRMED) {
            if (submitted == text) text = ""
            submitted = null
        } else if (command == Command.FAILED || command == Command.TIMEOUT) {
            submitted = null
        }
    }
    AppTextField(
        value = text,
        onValueChange = { text = it },
        label = "发送内容",
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    AppButton(
        onClick = {
            submitted = text
            onSend(text)
        },
        enabled = enabled && text.isNotBlank() && command != Command.SENDING,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColorsPrimary(),
    ) { Text("发送", style = MiuixTheme.textStyles.button) }
}

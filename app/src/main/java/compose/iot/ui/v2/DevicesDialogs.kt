package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import compose.iot.core.*
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.ConnectionSwitchCard
import compose.iot.ui.components.CredentialField
import compose.iot.ui.components.OptionPicker
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTextField
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val cleartextWarning = "明文连接可能泄露凭据和设备数据，也可能被篡改。建议使用 TLS 或 HTTPS。"
internal val Source.isCleartext: Boolean
    get() = url.startsWith("tcp://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

@Composable
internal fun DeviceHint(
    text: String,
    error: Boolean = false,
) {
    Text(
        text,
        style = MiuixTheme.textStyles.body2,
        color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
internal fun DeviceField(
    label: String,
    value: String,
    change: (String) -> Unit,
    type: KeyboardType = KeyboardType.Text,
    multiline: Boolean = false,
    placeholder: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MiuixTheme.textStyles.body2)
        AppTextField(
            value = value,
            onValueChange = change,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            label = placeholder.orEmpty(),
            useLabelAsPlaceholder = true,
            singleLine = !multiline,
            minLines = if (multiline) 2 else 1,
            maxLines = if (multiline) 6 else 1,
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        )
    }
}

@Composable
internal fun DeviceChoice(
    label: String,
    value: String,
    choices: List<String>,
    select: (Int) -> Unit,
) {
    OptionPicker(label, value, choices, framed = false, onSelect = select)
}

@Composable
internal fun DeviceConfirmation(
    title: String,
    text: String,
    action: String,
    dismiss: () -> Unit,
    confirm: () -> Unit,
) {
    ActionDialog(
        title = title,
        onDismiss = dismiss,
        confirmText = action,
        onConfirm = confirm,
        cancelText = "取消",
        destructive = true,
    ) { Text(text) }
}

@Composable
internal fun DevicesWindow(
    close: () -> Unit,
    secure: Boolean = false,
    body: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = close,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
            ),
    ) {
        AppCard(
            modifier =
                Modifier
                    .systemBarsPadding()
                    .imePadding()
                    .padding(12.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
            content = body,
        )
    }
}

@Composable
internal fun DeviceActions(
    action: String,
    enabled: Boolean,
    onAction: () -> Unit,
    onCancel: () -> Unit,
    cancelText: String = "取消",
    cancelEnabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppButton(onClick = onCancel, modifier = Modifier.weight(1f), enabled = cancelEnabled) {
            Text(cancelText, textAlign = TextAlign.Center, style = MiuixTheme.textStyles.button)
        }
        AppButton(
            onClick = onAction,
            modifier = Modifier.weight(1.5f),
            enabled = enabled,
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(action, textAlign = TextAlign.Center, style = MiuixTheme.textStyles.button)
        }
    }
}

@Composable
internal fun DevicesForm(
    title: String,
    close: () -> Unit,
    error: String?,
    save: () -> Unit,
    action: String = "保存",
    secure: Boolean = false,
    body: @Composable ColumnScope.() -> Unit,
) {
    DevicesWindow(close, secure) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, style = MiuixTheme.textStyles.title3)
            body()
            if (error != null) DeviceHint(error, error = true)
        }
        DeviceActions(action, enabled = error == null, onAction = save, onCancel = close)
    }
}

@Composable
private fun GroupField(
    value: String,
    change: (String) -> Unit,
    groups: List<String>,
) {
    DeviceField("分组（可选）", value, change)
    if (groups.isNotEmpty()) {
        DeviceChoice("已有分组", value.ifBlank { "选择分组" }, groups) { change(groups[it]) }
    }
}

@Composable
internal fun ServerForm(
    hub: Hub,
    workspace: Workspace,
    initial: Source,
    close: () -> Unit,
) {
    val editing = workspace.sources.any { it.id == initial.id }
    val mqtt = initial.protocol == Protocol.MQTT
    val credentials = remember(initial.id) { if (editing) hub.credentials(initial.id) else Credentials() }
    val password = remember { TextFieldState(credentials.password) }
    var username by remember { mutableStateOf(credentials.username) }
    var draft by remember { mutableStateOf(initial) }
    var interval by remember { mutableStateOf(initial.pollSeconds.toString()) }
    var confirm by remember { mutableStateOf(false) }
    val source =
        draft.copy(
            name = draft.name.trim(),
            group = draft.group.trim(),
            url = draft.url.trim(),
            pollSeconds = interval.toIntOrNull() ?: 0,
        )
    val warning =
        when {
            source.isCleartext && source.enabled -> {
                cleartextWarning
            }

            editing && source.url != initial.url && (username.isNotEmpty() || password.text.isNotEmpty()) -> {
                "地址已更改。启用时将向新地址发送当前凭据，请确认地址可信。"
            }

            else -> {
                null
            }
        }
    val error =
        validateSource(source) ?: when {
            !mqtt && password.text.isBlank() && source.enabled -> "请填写 Home Assistant 长期访问令牌。"
            mqtt && username.isBlank() && password.text.isNotEmpty() -> "使用 MQTT 密码时需要填写用户名。"
            mqtt && source.willTopic.isEmpty() && source.willPayload.isNotEmpty() -> "请填写遗嘱主题或清空遗嘱消息。"
            else -> null
        }

    fun save() {
        hub.saveSource(source, Credentials(if (mqtt) username else "", password.text.toString()))
        close()
    }
    if (confirm && warning != null) {
        DeviceConfirmation("确认保存连接？", warning, "仍然保存", { confirm = false }, ::save)
    }
    val protocol = if (mqtt) "MQTT" else "Home Assistant"
    DevicesForm(
        title = if (editing) "编辑 $protocol" else "添加 $protocol",
        close = close,
        error = error,
        save = { if (warning != null) confirm = true else save() },
        action = if (source.enabled) "保存并连接" else "保存",
        secure = true,
    ) {
        DeviceField("数据源名称", draft.name, { draft = draft.copy(name = it) }, placeholder = "例如：温室服务器")
        val groups =
            remember(workspace.sources) {
                workspace.sources
                    .map { it.group }
                    .filter { it.isNotBlank() }
                    .distinct()
            }
        GroupField(draft.group, { draft = draft.copy(group = it) }, groups)
        DeviceField("服务器地址", draft.url, { draft = draft.copy(url = it) }, KeyboardType.Uri)
        DeviceHint(if (mqtt) "TLS：ssl://broker.example.org:8883\n明文：tcp://192.168.1.10:1883" else "例如 https://ha.example.org 或 http://192.168.1.10:8123，无需 /api。")
        if (source.isCleartext) DeviceHint(cleartextWarning, error = true)
        if (mqtt) {
            DeviceField("客户端 ID", draft.clientId, { draft = draft.copy(clientId = it) })
            DeviceField("用户名（可选）", username, { username = it })
        }
        CredentialField(password, if (mqtt) "密码（可选）" else "长期访问令牌")
        DeviceHint("凭据只保存在本机，不会写入备份。请勿将凭据写入地址或消息。")
        if (mqtt) {
            val levels = remember { listOf("0 · 最多一次", "1 · 至少一次", "2 · 恰好一次") }
            DeviceChoice("QoS", levels.getOrNull(draft.qos) ?: draft.qos.toString(), levels) {
                draft = draft.copy(qos = it)
            }
            ConnectionSwitchCard("保留消息（Retain）", "服务器将向新订阅者重发最后一条保留消息，请谨慎用于指令。", draft.retain) {
                draft = draft.copy(retain = it)
            }
            DeviceField("遗嘱主题（可选）", draft.willTopic, { draft = draft.copy(willTopic = it) })
            DeviceField("异常断开时发布的遗嘱消息", draft.willPayload, { draft = draft.copy(willPayload = it) }, multiline = true)
        } else {
            DeviceField("轮询间隔（秒，1–86400）", interval, { interval = it }, KeyboardType.Number)
        }
        ConnectionSwitchCard("启用自动连接", "启用后立即连接，断开时自动重试。关闭后停止连接。", draft.enabled) {
            draft = draft.copy(enabled = it)
        }
    }
}

@Composable
internal fun DeviceForm(
    hub: Hub,
    workspace: Workspace,
    initial: Device,
    close: () -> Unit,
) {
    val editing = workspace.devices.any { it.id == initial.id }
    var draft by remember { mutableStateOf(initial) }
    val parent = workspace.sources.first { it.id == initial.sourceId }
    DevicesForm(
        title = if (editing) "编辑设备" else "添加设备",
        close = close,
        error = if (draft.name.isBlank()) "请输入设备名称。" else null,
        save = {
            val device = draft.copy(name = draft.name.trim(), group = draft.group.trim())
            hub.edit { old ->
                old.copy(devices = if (editing) old.devices.map { if (it.id == device.id) device else it } else old.devices + device)
            }
            close()
        },
    ) {
        DeviceHint("数据源：${parent.name}")
        DeviceField("设备名称", draft.name, { draft = draft.copy(name = it) }, placeholder = "例如：温室 ESP32")
        val groups =
            remember(workspace.devices) {
                workspace.devices
                    .map { it.group }
                    .filter { it.isNotBlank() }
                    .distinct()
            }
        GroupField(draft.group, { draft = draft.copy(group = it) }, groups)
        ConnectionSwitchCard("启用设备", "停用后暂停该设备下的所有数据点。", draft.enabled) { draft = draft.copy(enabled = it) }
    }
}

package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import compose.iot.core.*
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.CredentialField
import compose.iot.ui.components.LinkButton
import compose.iot.ui.components.OptionPicker
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.AppTextField
import compose.iot.ui.design.clipRowFeedback
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.preference.WindowSpinnerPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val cleartextWarning = "明文连接可能泄露凭据或被篡改。建议使用 TLS 或 HTTPS。"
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
internal fun DeviceOptions(
    title: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    BasicComponent(
        modifier = Modifier.clipRowFeedback().semantics { stateDescription = if (expanded) "已展开" else "已收起" },
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        title = title,
        role = Role.Button,
        onClickLabel = if (expanded) "收起$title" else "展开$title",
        onClick = { expanded = !expanded },
        endActions = {
            Icon(
                MiuixIcons.ChevronForward,
                null,
                Modifier.size(18.dp).rotate(if (expanded) 90f else 0f),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        },
    )
    if (expanded) content()
}

@Composable
internal fun DeviceToggle(
    title: String,
    checked: Boolean,
    change: (Boolean) -> Unit,
) {
    AppSwitchPreference(
        checked = checked,
        onCheckedChange = change,
        title = title,
        insideMargin = PaddingValues(vertical = 6.dp),
    )
}

@Composable
internal fun DeleteDeviceItem(
    type: String,
    name: String,
    impact: String,
    onDelete: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    LinkButton(
        text = "删除$type",
        onClick = { confirming = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        destructive = true,
    )
    if (confirming) {
        DeviceConfirmation(
            title = "删除$type？",
            text = "将删除「$name」$impact。此操作无法撤销。",
            action = "删除",
            dismiss = { confirming = false },
        ) {
            confirming = false
            onDelete()
        }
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

// Navigation-scoped memory survives rotation without writing credentials to saved state.
private class ConnectionDraft(
    source: Source,
    credentials: Credentials,
) : ViewModel() {
    val password = TextFieldState(credentials.password)
    val username = mutableStateOf(credentials.username)
    val draft = mutableStateOf(source)
    val interval = mutableStateOf(source.pollSeconds.toString())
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
    val state = viewModel { ConnectionDraft(initial, if (editing) hub.credentials(initial.id) else Credentials()) }
    val password = state.password
    var username by state.username
    var draft by state.draft
    var interval by state.interval
    var confirm by remember { mutableStateOf(false) }
    val source =
        draft.copy(
            name = draft.name.trim(),
            group = draft.group.trim(),
            url = draft.url.trim(),
            pollSeconds = interval.toIntOrNull() ?: 0,
        )
    val addressChanged = editing && source.url != initial.url && (username.isNotEmpty() || password.text.isNotEmpty())
    val addressWarning = "地址已更改。启用时将向新地址发送当前凭据，请确认地址可信。"
    val warning =
        when {
            source.isCleartext && source.enabled && addressChanged -> "$addressWarning\n$cleartextWarning"
            source.isCleartext && source.enabled -> cleartextWarning
            addressChanged -> addressWarning
            else -> null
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
        hub.notify(if (source.enabled) "数据源已保存" else "已保存，未连接")
        close()
    }
    if (confirm && warning != null) {
        DeviceConfirmation("确认保存连接？", warning, "仍然保存", { confirm = false }, ::save)
    }
    val protocol = if (mqtt) "MQTT" else "Home Assistant"
    EditorForm(
        title = if (editing) "编辑 $protocol" else "添加 $protocol",
        close = close,
        error = error,
        save = { if (warning != null) confirm = true else save() },
        action = if (source.enabled) "保存并连接" else "保存",
        secure = true,
    ) {
        FormSection("连接信息") {
            AppTextField(draft.name, { draft = draft.copy(name = it) }, label = "数据源名称", singleLine = true)
            AppTextField(
                draft.url,
                { draft = draft.copy(url = it) },
                label = "服务器地址",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
            if (source.isCleartext) DeviceHint(cleartextWarning, error = true)
        }
        FormSection(if (mqtt) "身份验证（可选）" else "身份验证") {
            if (mqtt) AppTextField(username, { username = it }, label = "用户名", singleLine = true)
            CredentialField(password, if (mqtt) "密码" else "长期访问令牌")
        }
        FormSection("连接选项") {
            DeviceToggle("自动连接", draft.enabled) { draft = draft.copy(enabled = it) }
            if (!mqtt) {
                DeviceField("轮询间隔（秒，1–86400）", interval, { interval = it }, KeyboardType.Number)
            }
            HorizontalDivider()
            DeviceOptions("高级设置", initiallyExpanded = initial.group.isNotBlank() || initial.retain || initial.willTopic.isNotEmpty()) {
                val groups =
                    remember(workspace.sources) {
                        workspace.sources
                            .map { it.group }
                            .filter { it.isNotBlank() }
                            .distinct()
                    }
                GroupField(draft.group, { draft = draft.copy(group = it) }, groups)
                if (mqtt) {
                    DeviceField("客户端 ID", draft.clientId, { draft = draft.copy(clientId = it) })
                    val focus = LocalFocusManager.current
                    WindowSpinnerPreference(
                        title = "QoS",
                        items =
                            remember {
                                listOf(
                                    DropdownItem(text = "0", summary = "最多一次"),
                                    DropdownItem(text = "1", summary = "至少一次"),
                                    DropdownItem(text = "2", summary = "恰好一次"),
                                )
                            },
                        selectedIndex = draft.qos,
                        modifier = Modifier.clipRowFeedback(),
                        insideMargin = PaddingValues(vertical = 12.dp),
                        onExpandedChange = { if (it) focus.clearFocus() },
                        onSelectedIndexChange = { draft = draft.copy(qos = it) },
                    )
                    DeviceToggle("保留消息（Retain）", draft.retain) { draft = draft.copy(retain = it) }
                    if (draft.retain) DeviceHint("新订阅者会收到最后一条指令。", error = true)
                    DeviceField("遗嘱主题（可选）", draft.willTopic, { draft = draft.copy(willTopic = it) })
                    DeviceField("异常断开时发布的遗嘱消息", draft.willPayload, { draft = draft.copy(willPayload = it) }, multiline = true)
                }
            }
        }
        if (editing) {
            DeleteDeviceItem("数据源", initial.name, "及其凭据、下属设备、数据点、历史、关联控件和告警") {
                hub.edit { old -> old.copy(sources = old.sources.filterNot { it.id == initial.id }) }
                hub.notify("已删除数据源")
                close()
            }
        }
    }
}

private class DeviceDraft(
    initial: Device,
) : ViewModel() {
    val device = mutableStateOf(initial)
}

@Composable
internal fun DeviceForm(
    hub: Hub,
    workspace: Workspace,
    initial: Device,
    close: () -> Unit,
) {
    val editing = workspace.devices.any { it.id == initial.id }
    var draft by viewModel { DeviceDraft(initial) }.device
    val parent = workspace.sources.first { it.id == initial.sourceId }
    EditorForm(
        title = if (editing) "编辑设备" else "添加设备",
        close = close,
        error = if (draft.name.isBlank()) "请输入设备名称。" else null,
        save = {
            val device = draft.copy(name = draft.name.trim(), group = draft.group.trim())
            hub.edit { old ->
                old.copy(devices = if (editing) old.devices.map { if (it.id == device.id) device else it } else old.devices + device)
            }
            hub.notify(if (editing) "设备已更新" else "设备已添加")
            close()
        },
    ) {
        FormSection("数据源 · ${parent.name}") {
            DeviceField("设备名称", draft.name, { draft = draft.copy(name = it) }, placeholder = "例如：温室 ESP32")
            val groups =
                remember(workspace.devices) {
                    workspace.devices
                        .map { it.group }
                        .filter { it.isNotBlank() }
                        .distinct()
                }
            GroupField(draft.group, { draft = draft.copy(group = it) }, groups)
        }
        FormSection {
            DeviceToggle("启用设备", draft.enabled) { draft = draft.copy(enabled = it) }
        }
        if (editing) {
            DeleteDeviceItem("设备", initial.name, "及其数据点、历史、关联控件和告警") {
                hub.edit { old -> old.copy(devices = old.devices.filterNot { it.id == initial.id }) }
                hub.notify("已删除设备")
                close()
            }
        }
    }
}

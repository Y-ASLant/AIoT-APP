package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import compose.iot.core.Control
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Workspace
import compose.iot.core.transfer.*
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.LinkButton
import compose.iot.ui.components.OptionPicker
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppSheet
import compose.iot.ui.design.AppTextButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun TransferReview(
    file: TransferFile,
    config: Workspace,
    bindings: Map<String, Binding>,
    change: (String, Binding) -> Unit,
    plan: ImportPlan?,
    busy: Boolean,
    error: String?,
    dismissError: () -> Unit,
    cancel: () -> Unit,
    preview: () -> Unit,
    confirm: (ImportPlan) -> Unit,
) {
    val bindingScroll = rememberLazyListState()
    val title =
        when {
            plan != null -> "确认导入"
            file.template -> "导入面板模板"
            else -> "恢复配置备份"
        }
    // The sheet animates off-screen before reporting a back gesture. Give each step its own sheet.
    key(plan != null) {
        AppSheet(
            title = title,
            insideMargin = DpSize(16.dp, 0.dp),
            backgroundColor = MiuixTheme.colorScheme.surface,
            allowDismiss = !busy,
            onDismissRequest = { if (!busy) cancel() },
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().displayCutoutPadding()) {
                if (plan == null) {
                    val available = remember(config.sources) { config.sources.groupBy { it.protocol } }
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        state = bindingScroll,
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            DeviceHint("格式 v${file.version} · ${file.boards.size} 个面板 · ${file.devices.size} 台设备 · ${file.points.size} 个数据点 · ${file.rules.size} 条告警")
                        }
                        items(file.boards, key = { "board:${it.id}" }) { board ->
                            Text("${board.name} · ${board.tiles.size} 个控件", style = MiuixTheme.textStyles.headline2)
                        }
                        if (file.sources.isNotEmpty()) {
                            item {
                                DeviceHint("为每个来源选择本机同协议的数据源，或新建停用源。请核实服务器地址，手动补全 HA 路径；凭据在导入后填写。")
                            }
                        }
                        items(file.sources, key = { "source:${it.id}" }) { source ->
                            val binding = bindings[source.id] ?: Binding(address = source.url)
                            BindingCard(source, available[source.protocol].orEmpty(), binding) { if (!busy) change(source.id, it) }
                        }
                    }
                } else {
                    PreviewDetails(file, plan)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppTextButton(
                        text = if (plan == null) "取消" else "修改绑定",
                        onClick = cancel,
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                    )
                    AppTextButton(
                        text = if (plan == null) "检查冲突" else "确认导入",
                        onClick = { if (plan == null) preview() else confirm(plan) },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            if (error != null) {
                ActionDialog(title = "无法导入", onDismiss = dismissError, confirmText = "知道了") { Text(error) }
            }
        }
    }
}

@Composable
private fun BindingCard(
    spec: SourceSpec,
    available: List<Source>,
    binding: Binding,
    change: (Binding) -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${spec.name} · ${spec.protocol}", style = MiuixTheme.textStyles.headline2)
            val choices =
                remember(available) {
                    buildList {
                        add("新建停用源")
                        available.forEachIndexed { index, source ->
                            val address = origin(source.url)?.let { " · $it" }.orEmpty()
                            add("${index + 1}. ${source.name}$address")
                        }
                    }
                }
            val index = available.indexOfFirst { it.id == binding.existingId }
            val label = if (index < 0 && binding.existingId != null) "选择本机数据源" else choices[index + 1]
            OptionPicker("绑定", label, choices, framed = false) { choice ->
                change(binding.copy(existingId = available.getOrNull(choice - 1)?.id))
            }
            if (binding.existingId == null) {
                DeviceField(
                    label = "服务器地址（不含凭据）",
                    value = binding.address,
                    change = { if (it.length <= 1024) change(binding.copy(address = it)) },
                    type = KeyboardType.Uri,
                    placeholder = if (spec.protocol == Protocol.MQTT) "ssl://主机:端口" else "https://主机:端口",
                )
                if (binding.address.trim().let { it.startsWith("tcp://") || it.startsWith("http://") }) {
                    DeviceHint(cleartextWarning, error = true)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PreviewDetails(
    file: TransferFile,
    plan: ImportPlan,
) {
    val newSources = plan.after.sources.size - plan.before.sources.size
    val writable = remember(file) { file.points.filter { it.writable } }
    val containsVideo = remember(file) { file.boards.any { board -> board.tiles.any { it.control == Control.VIDEO } } }
    var showWrites by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        Modifier.weight(1f, fill = false),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("新增 $newSources 个停用源、${file.devices.size} 台设备、${file.points.size} 个数据点、${file.boards.size} 个面板和 ${file.rules.size} 条告警。")
        }
        item {
            DeviceHint("不覆盖已有连接、设备或历史。新增项目均使用新标识；新建源使用新客户端 ID，不恢复遗嘱。绑定已有源时，新增设备及其告警默认停用。不会自动连接或发送指令。")
        }
        if (plan.replaceEmptyHome) item { DeviceHint("用导入的面板替换空白首页。") }
        if (plan.restorePolicy) item { DeviceHint("恢复历史保留策略：${plan.after.historyDays} 天、每点 ${plan.after.historyLimit} 条。") }
        if (containsVideo) {
            item { DeviceHint("视频控件仅使用本机的视频流设置。") }
        }
        if (writable.isNotEmpty()) {
            item {
                DeviceHint("含 ${writable.size} 个可写数据点。请仅导入可信配置，启用前核对控制目标和指令。", error = true)
                LinkButton(if (showWrites) "收起控制目标" else "查看控制目标", onClick = { showWrites = !showWrites })
            }
            if (showWrites) {
                items(writable, key = { it.id }) { point ->
                    Text("${point.name} → ${point.commandTopic.ifBlank { point.topic }} ${point.commandField}", style = MiuixTheme.textStyles.body2)
                }
            }
        }
        item {
            HorizontalDivider()
            Text(
                if (plan.conflicts.isEmpty()) "未发现冲突" else "冲突与复用 · ${plan.conflicts.size} 项",
                style = MiuixTheme.textStyles.headline2,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        items(plan.conflicts) { Text(it, style = MiuixTheme.textStyles.body2) }
    }
}

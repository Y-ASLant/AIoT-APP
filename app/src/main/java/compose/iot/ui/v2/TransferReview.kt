package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import compose.iot.core.Control
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Workspace
import compose.iot.core.transfer.*
import compose.iot.ui.components.ChoiceSheet
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.SectionHeading
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ColumnScope.TransferReview(
    review: TransferStep.Review,
    config: Workspace,
    busy: Boolean,
    compact: Boolean,
    change: (String, Binding) -> Unit,
    advance: () -> Unit,
) {
    val file = review.file
    val plan = review.plan
    if (plan != null) {
        PreviewDetails(file, plan)
        EditorActions("确认导入", !busy, advance, compact)
        return
    }
    val available = remember(config.sources) { config.sources.groupBy { it.protocol } }
    val issues =
        remember(file, review.bindings, available) {
            buildMap {
                for (source in file.sources) {
                    val binding = review.bindings.getValue(source.id)
                    source.bindingIssue(binding, available[source.protocol].orEmpty())?.let { put(source.id, it) }
                }
            }
        }
    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ImportSummary(file) }
        items(file.sources, key = { it.id }) { source ->
            BindingCard(
                spec = source,
                available = available[source.protocol].orEmpty(),
                binding = review.bindings.getValue(source.id),
                issue = issues[source.id],
                enabled = !busy,
                change = { change(source.id, it) },
            )
        }
    }
    EditorActions(
        action = "预览导入",
        enabled = !busy && issues.isEmpty(),
        onAction = advance,
        compact = compact,
        error = if (file.sources.size > 1 && issues.isNotEmpty()) "还有 ${issues.size} 个数据源待配置" else null,
    )
}

@Composable
private fun ImportSummary(file: TransferFile) {
    val title = if (file.template) "面板模板 · ${file.boards.single().name}" else "完整备份"
    FormSection(title) {
        Text(
            "${file.boards.size} 个面板 · ${file.devices.size} 台设备 · ${file.points.size} 个数据点 · ${file.rules.size} 条告警",
            style = MiuixTheme.textStyles.body2,
        )
    }
}

@Composable
private fun BindingCard(
    spec: SourceSpec,
    available: List<Source>,
    binding: Binding,
    issue: String?,
    enabled: Boolean,
    change: (Binding) -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val selected = available.indexOfFirst { it.id == binding.existingId }
    val protocol = if (spec.protocol == Protocol.MQTT) "MQTT" else "Home Assistant"
    val title =
        when {
            binding.existingId == null -> {
                "新建停用源"
            }

            selected < 0 -> {
                "重新选择数据源"
            }

            else -> {
                val source = available[selected]
                val address = origin(source.url)
                if (address == null) source.name else "${source.name} · $address"
            }
        }
    FormSection("${spec.name} · $protocol") {
        if (available.isNotEmpty() || binding.existingId != null) {
            AppArrowPreference(
                title = "绑定到",
                summary = title,
                enabled = enabled,
                insideMargin = PaddingValues(vertical = 4.dp),
                onClick = { choosing = true },
            )
        } else {
            Text("新建停用源", style = MiuixTheme.textStyles.headline2)
        }
        if (binding.existingId == null) {
            DeviceField(
                label = "服务器地址",
                value = binding.address,
                change = { if (enabled) change(binding.copy(address = it)) },
                type = KeyboardType.Uri,
                placeholder = if (spec.protocol == Protocol.MQTT) "ssl://主机:端口" else "https://主机:端口",
            )
            if (binding.address.trim().let { it.startsWith("tcp://") || it.startsWith("http://") }) {
                DeviceHint(cleartextWarning, error = true)
            }
        }
        if (issue != null) DeviceHint(issue, error = binding.address.isNotBlank() || binding.existingId != null)
    }
    if (choosing) {
        ChoiceSheet(
            title = "绑定 $protocol 数据源",
            choices = remember(available) { listOf("新建停用源") + available.map { it.name } },
            selectedIndex = if (selected < 0 && binding.existingId != null) -1 else selected + 1,
            summary = { index -> available.getOrNull(index - 1)?.let { origin(it.url) }.orEmpty() },
            onDismiss = { choosing = false },
            onSelect = { index ->
                choosing = false
                change(binding.copy(existingId = available.getOrNull(index - 1)?.id))
            },
        )
    }
}

@Composable
private fun ColumnScope.PreviewDetails(
    file: TransferFile,
    plan: ImportPlan,
) {
    val newSources = plan.after.sources.size - plan.before.sources.size
    val boards = plan.after.boards
    val addedBoards = remember(plan) { boards.subList(boards.size - file.boards.size, boards.size) }
    val writable = remember(file) { file.points.filter { it.writable } }
    val containsVideo = remember(file) { file.boards.any { board -> board.tiles.any { it.control == Control.VIDEO } } }
    var showWrites by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ImportSummary(file) }
        item { SectionHeading(if (plan.replaceEmptyHome) "替换空白首页" else "新增面板") }
        items(addedBoards, key = { "board:${it.id}" }) { board ->
            AppCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Text("${board.name} · ${board.tiles.size} 个控件", style = MiuixTheme.textStyles.headline2)
            }
        }
        if (containsVideo) item { DeviceHint("视频沿用本机配置") }
        if (file.sources.isNotEmpty()) {
            item {
                FormSection("数据源") {
                    Text("新建 $newSources 个 · 复用 ${file.sources.size - newSources} 个")
                    DeviceHint(
                        when (newSources) {
                            0 -> "复用本机连接，新增设备默认停用。"
                            file.sources.size -> "新建数据源默认停用。"
                            else -> "新建源、复用源下的新增设备默认停用。"
                        },
                    )
                }
            }
        }
        if (plan.restorePolicy) {
            item { DeviceHint("历史保留 ${plan.after.historyDays} 天，每点 ${plan.after.historyLimit} 条") }
        }
        if (writable.isNotEmpty()) {
            item {
                DeviceHint("${writable.size} 个可写数据点，启用前请核对控制目标和指令。", error = true)
                LinkButton(if (showWrites) "收起控制目标" else "查看控制目标", { showWrites = !showWrites })
            }
            if (showWrites) {
                items(writable, key = { "point:${it.id}" }) { point ->
                    Text("${point.name} → ${point.commandTopic.ifBlank { point.topic }} ${point.commandField}", style = MiuixTheme.textStyles.body2)
                }
            }
        }
        if (plan.conflicts.isNotEmpty()) {
            item { SectionHeading("冲突与复用 · ${plan.conflicts.size}") }
            items(plan.conflicts) { conflict ->
                AppCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Text(conflict, style = MiuixTheme.textStyles.body2)
                }
            }
        }
    }
}

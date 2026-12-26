package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.R
import compose.iot.core.*
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.AppSwitch
import compose.iot.ui.design.AppTextField
import compose.iot.ui.theme.page.SettingsHeading
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

private sealed interface DevicesEditor {
    data class Server(
        val source: Source,
    ) : DevicesEditor

    data class UnitDetails(
        val device: Device,
    ) : DevicesEditor

    data class Mapping(
        val point: Point,
        val protocol: Protocol,
    ) : DevicesEditor

    data class Discover(
        val source: Source,
    ) : DevicesEditor

    data class Sample(
        val device: Device,
    ) : DevicesEditor

    data class AddTile(
        val point: Point,
    ) : DevicesEditor
}

private data class DeviceBranch(
    val device: Device,
    val points: List<Point>,
)

private data class SourceBranch(
    val source: Source,
    val devices: List<DeviceBranch>,
)

private fun Workspace.branches(query: String): List<SourceBranch> {
    val byDevice = points.groupBy { it.deviceId }
    val bySource = devices.groupBy { it.sourceId }

    fun String.matchesQuery() = contains(query, ignoreCase = true)
    return sources
        .mapNotNull { source ->
            val showAll = source.name.matchesQuery() || source.group.matchesQuery() || source.url.matchesQuery()
            val children =
                bySource[source.id]
                    .orEmpty()
                    .mapNotNull { device ->
                        val all = byDevice[device.id].orEmpty()
                        val showDevice = showAll || device.name.matchesQuery() || device.group.matchesQuery()
                        val matches =
                            if (showDevice) {
                                all
                            } else {
                                all.filter {
                                    it.name.matchesQuery() || it.topic.matchesQuery() || it.path.matchesQuery() || it.commandTopic.matchesQuery()
                                }
                            }
                        if (showDevice || matches.isNotEmpty()) DeviceBranch(device, matches) else null
                    }.sortedBy { it.device.group }
            if (showAll || children.isNotEmpty()) SourceBranch(source, children) else null
        }.sortedBy { it.source.group }
}

@Composable
fun DevicesPage(
    hub: Hub,
    bottomSpace: Dp,
    onTransfer: () -> Unit,
) {
    val workspace by hub.config.collectAsStateWithLifecycle()
    val links by hub.links.collectAsStateWithLifecycle()
    val readings by hub.readings.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf<DevicesEditor?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val collapsed = remember(query) { mutableStateMapOf<String, Boolean>() }
    val branches = remember(workspace, query) { workspace.branches(query.trim()) }
    val open: (DevicesEditor) -> Unit = { editor = it }

    fun newSource(protocol: Protocol) {
        open(DevicesEditor.Server(Source(name = "", protocol = protocol, url = if (protocol == Protocol.HA) "https://" else "ssl://", enabled = true)))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomSpace + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (workspace.sources.isEmpty()) {
            item(key = "connect") {
                SourcePicker(onCreate = ::newSource, onTransfer = onTransfer)
            }
        } else {
            item(key = "overview") {
                AppCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeviceHint("${workspace.sources.size} 个数据源 · ${workspace.devices.size} 台设备 · ${workspace.points.size} 个数据点")
                        AppTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = "搜索分组、设备、数据点或主题",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Search, null, Modifier.padding(start = 12.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清空搜索") }
                                }
                            },
                        )
                        if (branches.isEmpty()) DeviceHint("没有匹配项，请更换关键词。")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(onClick = { newSource(Protocol.MQTT) }) {
                                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("添加 MQTT", style = MiuixTheme.textStyles.button)
                            }
                            AppButton(onClick = { newSource(Protocol.HA) }) {
                                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("添加 HA", style = MiuixTheme.textStyles.button)
                            }
                        }
                    }
                }
            }
        }
        branches.forEachIndexed { index, (source, devices) ->
            val link = links[source.id] ?: Link.DISABLED
            if (index == 0 || branches[index - 1].source.group != source.group) {
                item(key = "group:${source.group}") { GroupHeading(source.group.ifBlank { "未分组" }) }
            }
            val sourceKey = "server:${source.id}"
            item(key = sourceKey) {
                SourceSummary(hub, source, link, collapsed[sourceKey] == true, { collapsed[sourceKey] = it }, open)
            }
            if (collapsed[sourceKey] != true) {
                devices.forEachIndexed { deviceIndex, (device, points) ->
                    if (device.group.isNotBlank() && (deviceIndex == 0 || devices[deviceIndex - 1].device.group != device.group)) {
                        item(key = "device-group:${source.id}:${device.group}") { GroupHeading(device.group) }
                    }
                    val deviceKey = "device:${device.id}"
                    item(key = deviceKey) {
                        DeviceSummary(hub, device, source.protocol, collapsed[deviceKey] == true, { collapsed[deviceKey] = it }, open)
                    }
                    if (collapsed[deviceKey] != true) {
                        items(points, key = { "point:${it.id}" }) { point ->
                            PointSummary(hub, point, source, device.enabled, link, readings[point.id], open)
                        }
                    }
                }
            }
        }
    }
    val close = { editor = null }
    when (val action = editor) {
        is DevicesEditor.Server -> ServerForm(hub, workspace, action.source, close)
        is DevicesEditor.UnitDetails -> DeviceForm(hub, workspace, action.device, close)
        is DevicesEditor.Mapping -> PointForm(hub, workspace, action.point, action.protocol, close)
        is DevicesEditor.Sample -> SampleForm(hub, workspace, action.device, close)
        is DevicesEditor.Discover -> EntityBrowser(hub, workspace, action.source, close)
        is DevicesEditor.AddTile -> PointTileForm(hub, workspace, action.point, close)
        null -> Unit
    }
}

@Composable
private fun SourcePicker(
    onCreate: (Protocol) -> Unit,
    onTransfer: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsHeading("选择接入方式")
        AppCard(modifier = Modifier.fillMaxWidth()) {
            AppEntry(
                title = "MQTT",
                description = "连接服务器，收发消息和控制设备",
                icon = R.drawable.fluentiot24regular,
                onClick = { onCreate(Protocol.MQTT) },
            )
            HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
            AppEntry(
                title = "Home Assistant",
                description = "连接实例，发现并导入实体",
                icon = R.drawable.homeassistant,
                onClick = { onCreate(Protocol.HA) },
            )
        }
        SettingsHeading("已有配置")
        AppCard(modifier = Modifier.fillMaxWidth()) {
            AppEntry(
                title = "导入配置",
                description = "扫描二维码或从文件恢复",
                icon = R.drawable.download,
                onClick = onTransfer,
            )
        }
    }
}

@Composable
private fun GroupHeading(text: String) {
    Text(
        text,
        Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
        style = MiuixTheme.textStyles.subtitle,
        color = MiuixTheme.colorScheme.primary,
    )
}

@Composable
private fun ManageCard(
    name: String,
    summary: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    collapsed: Boolean? = null,
    onCollapse: ((Boolean) -> Unit)? = null,
    details: (@Composable ColumnScope.() -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    var deleting by remember { mutableStateOf(false) }
    AppCard(modifier = modifier.fillMaxWidth()) {
        BasicComponent(
            insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            onClick = if (collapsed != null && onCollapse != null) ({ onCollapse(!collapsed) }) else onEdit,
            onClickLabel =
                when (collapsed) {
                    true -> "展开$name"
                    false -> "收起$name"
                    null -> "编辑$name"
                },
            endActions = { AppSwitch(enabled, onToggle, Modifier.semantics { contentDescription = "启用$name" }) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f, fill = false), style = MiuixTheme.textStyles.headline1, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (collapsed != null) {
                    Icon(
                        if (collapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                        null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            DeviceHint(summary)
        }
        if (details != null) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = details,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (collapsed != true) actions()
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "编辑$name", tint = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "删除$name", tint = MiuixTheme.colorScheme.error) }
        }
    }
    if (deleting) {
        DeviceConfirmation("删除「$name」？", "下属设备、数据点及关联的控件和告警也会删除。此操作无法撤销。", "删除", { deleting = false }) {
            deleting = false
            onDelete()
        }
    }
}

@Composable
private fun SourceSummary(
    hub: Hub,
    source: Source,
    link: Link,
    collapsed: Boolean,
    onCollapse: (Boolean) -> Unit,
    open: (DevicesEditor) -> Unit,
) {
    val ha = source.protocol == Protocol.HA
    var confirm by remember { mutableStateOf(false) }

    fun toggle(value: Boolean) {
        hub.edit { old -> old.copy(sources = old.sources.map { if (it.id == source.id) it.copy(enabled = value) else it }) }
    }
    if (confirm) {
        DeviceConfirmation("启用明文连接？", cleartextWarning, "仍然连接", { confirm = false }) {
            confirm = false
            toggle(true)
        }
    }
    val status =
        when {
            !source.enabled -> "已停用"
            link == Link.CONNECTED -> "服务已连接"
            link == Link.CONNECTING -> "正在连接服务"
            link == Link.RETRYING -> "连接失败，正在重试"
            else -> "服务未连接"
        }
    ManageCard(
        name = source.name,
        summary = "${if (ha) "Home Assistant" else "MQTT"} · $status",
        enabled = source.enabled,
        onToggle = { enabled ->
            when {
                !enabled -> toggle(false)
                validateSource(source) != null || (ha && hub.credentials(source.id).password.isBlank()) -> open(DevicesEditor.Server(source))
                source.isCleartext -> confirm = true
                else -> toggle(true)
            }
        },
        onEdit = { open(DevicesEditor.Server(source)) },
        onDelete = { hub.edit { old -> old.copy(sources = old.sources.filterNot { it.id == source.id }) } },
        collapsed = collapsed,
        onCollapse = onCollapse,
        details = {
            DeviceHint(source.url)
            if (source.isCleartext) DeviceHint("明文连接，凭据和数据可能被截获。", error = true)
            if (source.enabled && link == Link.RETRYING) {
                val logs by hub.logs.collectAsStateWithLifecycle()
                val reason = logs.firstOrNull { it.sourceId == source.id && it.kind == "诊断" }?.text
                DeviceHint(reason ?: "请核对地址、网络及凭据，详情见工具页诊断。", error = true)
            }
            if (!collapsed && ha && !source.enabled) DeviceHint("启用数据源后可发现实体。")
        },
    ) {
        LinkButton("添加设备", { open(DevicesEditor.UnitDetails(Device(sourceId = source.id, name = ""))) })
        if (ha) LinkButton("发现实体", { open(DevicesEditor.Discover(source)) }, enabled = source.enabled)
    }
}

@Composable
private fun DeviceSummary(
    hub: Hub,
    device: Device,
    protocol: Protocol,
    collapsed: Boolean,
    onCollapse: (Boolean) -> Unit,
    open: (DevicesEditor) -> Unit,
) {
    ManageCard(
        name = device.name,
        summary = if (device.enabled) "设备在线状态未知，以数据点回报为准" else "设备已停用",
        enabled = device.enabled,
        onToggle = { value -> hub.edit { old -> old.copy(devices = old.devices.map { if (it.id == device.id) it.copy(enabled = value) else it }) } },
        onEdit = { open(DevicesEditor.UnitDetails(device)) },
        onDelete = { hub.edit { old -> old.copy(devices = old.devices.filterNot { it.id == device.id }) } },
        modifier = Modifier.padding(start = 8.dp),
        collapsed = collapsed,
        onCollapse = onCollapse,
    ) {
        LinkButton(
            text = "添加数据点",
            onClick = {
                val point = Point(deviceId = device.id, name = "", topic = "", path = if (protocol == Protocol.HA) "state" else "")
                open(DevicesEditor.Mapping(point, protocol))
            },
        )
        if (protocol == Protocol.MQTT) LinkButton("从样本批量添加", { open(DevicesEditor.Sample(device)) })
    }
}

@Composable
private fun PointSummary(
    hub: Hub,
    point: Point,
    source: Source,
    deviceEnabled: Boolean,
    link: Link,
    reading: Reading?,
    open: (DevicesEditor) -> Unit,
) {
    val status =
        when {
            !point.enabled -> "数据点已停用"
            !deviceEnabled -> "设备已停用"
            !source.enabled -> "数据源已停用"
            link != Link.CONNECTED -> "服务未连接"
            else -> null
        }
    ManageCard(
        name = point.name,
        summary = "${point.topic} · ${point.path.ifEmpty { "纯文本" }}${if (point.writable) " · 可控制" else ""}",
        enabled = point.enabled,
        onToggle = { value -> hub.edit { old -> old.copy(points = old.points.map { if (it.id == point.id) it.copy(enabled = value) else it }) } },
        onEdit = { open(DevicesEditor.Mapping(point, source.protocol)) },
        onDelete = { hub.edit { old -> old.copy(points = old.points.filterNot { it.id == point.id }) } },
        modifier = Modifier.padding(start = 16.dp),
        details = {
            if (reading != null) {
                val now by hub.now.collectAsStateWithLifecycle()
                Text(
                    "${reading.value} ${point.unit}",
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.title3,
                    color = if (status == null) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                val detail = readingStatus(reading, point, now)
                DeviceHint(if (status == null) detail else "$status · $detail")
            } else {
                DeviceHint(status ?: "状态未知 · 尚未收到有效数据")
            }
            if (point.writable) {
                val commands by hub.commands.collectAsStateWithLifecycle()
                commands[point.id]?.let { command ->
                    DeviceHint("指令：${commandLabel(command)}", error = command == Command.FAILED || command == Command.TIMEOUT)
                }
            }
        },
    ) {
        LinkButton("添加到仪表盘", { open(DevicesEditor.AddTile(point)) })
    }
}

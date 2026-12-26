package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.AppSheet
import compose.iot.ui.design.AppSwitch
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.AppTextField
import compose.iot.ui.design.SectionHeading
import compose.iot.ui.design.StatusDot
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Import
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.extended.Link as LinkIcon

private sealed interface DevicesEditor {
    data object Picker : DevicesEditor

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

private enum class SourceFilter(
    val label: String,
) {
    ALL("全部"),
    ONLINE("在线"),
    DISCONNECTED("未连接"),
    DISABLED("已停用"),
}

private fun Source.status(link: Link?): SourceFilter =
    when {
        !enabled -> SourceFilter.DISABLED
        link == Link.CONNECTED -> SourceFilter.ONLINE
        else -> SourceFilter.DISCONNECTED
    }

private data class DeviceBranch(
    val device: Device,
    val points: List<Point>,
    val visible: List<Point>,
)

private data class SourceBranch(
    val source: Source,
    val deviceCount: Int,
    val devices: List<DeviceBranch>,
)

private fun Workspace.branches(): List<SourceBranch> {
    val byDevice = points.groupBy { it.deviceId }
    val bySource = devices.groupBy { it.sourceId }
    return sources
        .map { source ->
            val children =
                bySource[source.id]
                    .orEmpty()
                    .map { device ->
                        val points = byDevice[device.id].orEmpty()
                        DeviceBranch(device, points, points)
                    }.sortedBy { it.device.group }
            SourceBranch(source, children.size, children)
        }.sortedBy { it.source.group }
}

private fun List<SourceBranch>.matching(query: String): List<SourceBranch> {
    if (query.isEmpty()) return this

    fun String.matchesQuery() = contains(query, ignoreCase = true)
    return mapNotNull { branch ->
        val source = branch.source
        if (source.name.matchesQuery() || source.group.matchesQuery() || source.url.matchesQuery()) return@mapNotNull branch
        val children =
            branch.devices.mapNotNull { child ->
                if (child.device.name.matchesQuery() || child.device.group.matchesQuery()) {
                    child
                } else {
                    val matches =
                        child.points.filter {
                            it.name.matchesQuery() || it.topic.matchesQuery() || it.path.matchesQuery() || it.commandTopic.matchesQuery()
                        }
                    if (matches.isEmpty()) null else child.copy(visible = matches)
                }
            }
        if (children.isEmpty()) null else branch.copy(devices = children)
    }
}

private val foldSaver =
    listSaver<SnapshotStateMap<String, Boolean>, String>(
        save = { folds -> folds.keys.toList() },
        restore = { saved -> mutableStateMapOf<String, Boolean>().apply { saved.forEach { put(it, true) } } },
    )

@Composable
fun DevicesPage(
    hub: Hub,
    bottomSpace: Dp,
    onTransfer: () -> Unit,
    requestedProtocol: Protocol?,
    onRequestHandled: () -> Unit,
) {
    val workspace by hub.config.collectAsStateWithLifecycle()
    val links by hub.links.collectAsStateWithLifecycle()
    val readings = hub.readings.collectAsStateWithLifecycle()
    val now = hub.now.collectAsStateWithLifecycle()
    var editor by remember { mutableStateOf<DevicesEditor?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(SourceFilter.ALL) }
    val search = query.trim()
    val folds = rememberSaveable(saver = foldSaver) { mutableStateMapOf<String, Boolean>() }
    // Reveal matches without losing the user's previous tree position.
    val collapsed = if (search.isEmpty()) folds else remember(search) { mutableStateMapOf<String, Boolean>() }
    val tree = remember(workspace.sources, workspace.devices, workspace.points) { workspace.branches() }
    val matches = remember(tree, search) { tree.matching(search) }
    val branches =
        remember(matches, links, filter) {
            if (filter == SourceFilter.ALL) matches else matches.filter { it.source.status(links[it.source.id]) == filter }
        }
    val focus = LocalFocusManager.current
    val open: (DevicesEditor) -> Unit = {
        focus.clearFocus()
        editor = it
    }

    fun setFolded(
        key: String,
        folded: Boolean,
    ) {
        if (folded) collapsed[key] = true else collapsed.remove(key)
    }

    fun resetFilters() {
        query = ""
        filter = SourceFilter.ALL
    }

    fun newSource(protocol: Protocol) {
        open(DevicesEditor.Server(Source(name = "", protocol = protocol, url = if (protocol == Protocol.HA) "https://" else "ssl://", enabled = true)))
    }

    LaunchedEffect(requestedProtocol) {
        requestedProtocol?.let {
            newSource(it)
            onRequestHandled()
        }
    }
    LaunchedEffect(workspace.sources.isEmpty()) {
        if (workspace.sources.isEmpty()) {
            resetFilters()
            folds.clear()
        }
    }
    val hasDevices = workspace.devices.isNotEmpty()
    val grouped = remember(workspace.sources) { workspace.sources.any { it.group.isNotBlank() } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomSpace + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (workspace.sources.isNotEmpty()) {
            item(key = "overview") {
                val online = workspace.sources.count { it.status(links[it.id]) == SourceFilter.ONLINE }
                AppCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusDot(if (online > 0) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Text("$online / ${workspace.sources.size} 数据源在线", style = MiuixTheme.textStyles.headline1)
                                }
                                DeviceHint("${workspace.devices.size} 台设备 · ${workspace.points.size} 个数据点")
                            }
                            if (hasDevices) {
                                AppButton(
                                    onClick = { open(DevicesEditor.Picker) },
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    minHeight = 48.dp,
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Icon(MiuixIcons.Add, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("新增", style = MiuixTheme.textStyles.button)
                                }
                            }
                        }
                        DeviceSearch(query, { query = it }, "搜索分组、设备、数据点或主题", "搜索设备、数据点或主题")
                        AppTabs(
                            tabs = remember { SourceFilter.entries.map { it.label } },
                            selectedTabIndex = filter.ordinal,
                            onTabSelected = { filter = SourceFilter.entries[it] },
                        )
                        if (branches.isEmpty()) {
                            DeviceHint(if (search.isEmpty()) "没有符合当前状态的数据源" else "没有匹配的设备或数据源")
                            LinkButton("清除筛选", ::resetFilters)
                        }
                    }
                }
            }
        }
        branches.forEachIndexed { index, (source, deviceCount, devices) ->
            val link = links[source.id] ?: Link.DISABLED
            if (grouped && (index == 0 || branches[index - 1].source.group != source.group)) {
                item(key = "group:${source.group}") { SectionHeading(source.group.ifBlank { "未分组" }) }
            }
            val sourceKey = "server:${source.id}"
            val sourceFolded = collapsed[sourceKey] == true
            item(key = sourceKey) {
                SourceSummary(hub, source, deviceCount, link, sourceFolded, { setFolded(sourceKey, it) }, open)
            }
            if (!sourceFolded) {
                devices.forEachIndexed { deviceIndex, (device, points, visible) ->
                    if (device.group.isNotBlank() && (deviceIndex == 0 || devices[deviceIndex - 1].device.group != device.group)) {
                        item(key = "device-group:${source.id}:${device.group}") { SectionHeading(device.group, Modifier.padding(start = 8.dp)) }
                    }
                    val deviceKey = "device:${device.id}"
                    val deviceFolded = collapsed[deviceKey] == true
                    item(key = deviceKey) {
                        val status by remember(device, source, link, points, readings, now) {
                            derivedStateOf { deviceStatus(source, device, link, points, readings.value, now.value) }
                        }
                        val summary = if (points.isEmpty()) status else "${points.size} 个数据点 · $status"
                        DeviceSummary(hub, device, source.protocol, summary, deviceFolded, { setFolded(deviceKey, it) }, open)
                    }
                    if (!deviceFolded) {
                        items(visible, key = { "point:${it.id}" }) { point ->
                            var folded by rememberSaveable(search) { mutableStateOf(search.isEmpty()) }
                            PointSummary(hub, point, source, device.enabled, link, readings.value[point.id], now, folded, { folded = it }, open)
                        }
                    }
                }
            }
        }
        if (!hasDevices) {
            item(key = "connect") {
                SectionHeading("接入方式")
                Spacer(Modifier.height(12.dp))
                SourcePicker(onCreate = ::newSource, onTransfer = onTransfer)
            }
        }
    }
    val close = {
        val next = hub.config.value
        if (next.sources.size > workspace.sources.size || next.devices.size > workspace.devices.size || next.points.size > workspace.points.size) {
            resetFilters()
        }
        editor = null
        focus.clearFocus()
    }
    when (val action = editor) {
        DevicesEditor.Picker -> {
            AppSheet(
                title = "新增数据源",
                onDismissRequest = close,
                insideMargin = DpSize(16.dp, 0.dp),
            ) {
                Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    SourcePicker(onCreate = ::newSource, onTransfer = {
                        close()
                        onTransfer()
                    })
                }
            }
        }

        is DevicesEditor.Server -> {
            ServerForm(hub, workspace, action.source, close)
        }

        is DevicesEditor.UnitDetails -> {
            DeviceForm(hub, workspace, action.device, close)
        }

        is DevicesEditor.Mapping -> {
            PointForm(hub, workspace, action.point, action.protocol, close)
        }

        is DevicesEditor.Sample -> {
            SampleForm(hub, workspace, action.device, close)
        }

        is DevicesEditor.Discover -> {
            EntityBrowser(hub, workspace, action.source, close)
        }

        is DevicesEditor.AddTile -> {
            PointTileForm(hub, workspace, action.point, close)
        }

        null -> {}
    }
}

@Composable
private fun SourcePicker(
    onCreate: (Protocol) -> Unit,
    onTransfer: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        AppEntry("MQTT", "连接服务器，订阅主题或发送指令", MiuixIcons.LinkIcon) { onCreate(Protocol.MQTT) }
        HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
        AppEntry("Home Assistant", "连接实例，发现并导入实体", MiuixIcons.Home) { onCreate(Protocol.HA) }
        HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
        AppEntry("导入配置", "扫描二维码或选择配置文件", MiuixIcons.Import, onTransfer)
    }
}

@Composable
internal fun DeviceSearch(
    query: String,
    change: (String) -> Unit,
    label: String,
    placeholder: String = label,
) {
    AppTextField(
        value = query,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        label = placeholder,
        useLabelAsPlaceholder = true,
        singleLine = true,
        leadingIcon = {
            Icon(MiuixIcons.Search, null, Modifier.padding(start = 12.dp).size(22.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { change("") }, modifier = Modifier.size(48.dp)) {
                    Icon(MiuixIcons.Close, "清空搜索", Modifier.size(20.dp))
                }
            }
        },
    )
}

@Composable
private fun ManageCard(
    name: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    collapsed: Boolean,
    onCollapse: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: @Composable ColumnScope.() -> Unit,
    details: (@Composable ColumnScope.() -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        BasicComponent(
            modifier = Modifier.semantics { stateDescription = if (collapsed) "已收起" else "已展开" },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            onClick = { onCollapse(!collapsed) },
            onClickLabel = if (collapsed) "展开$name" else "收起$name",
            role = Role.Button,
            endActions = { AppSwitch(enabled, onToggle, Modifier.semantics { contentDescription = "启用$name" }) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, Modifier.weight(1f, fill = false), style = MiuixTheme.textStyles.headline1)
                Icon(
                    MiuixIcons.ChevronForward,
                    null,
                    Modifier.size(16.dp).rotate(if (collapsed) 0f else 90f),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(4.dp))
            summary()
        }
        if (!collapsed) {
            if (details != null) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = details,
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                actions()
                LinkButton("编辑", onEdit, Modifier.semantics { contentDescription = "编辑$name" })
            }
        }
    }
}

@Composable
private fun SourceSummary(
    hub: Hub,
    source: Source,
    deviceCount: Int,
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
            link == Link.CONNECTED -> "在线"
            link == Link.CONNECTING -> "连接中"
            link == Link.RETRYING -> "连接失败，重试中"
            else -> "未连接"
        }
    ManageCard(
        name = source.name,
        summary = {
            val color =
                when {
                    !source.enabled -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    link == Link.CONNECTED -> MiuixTheme.colorScheme.primary
                    link == Link.RETRYING -> MiuixTheme.colorScheme.error
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusDot(color)
                DeviceHint("$status · ${if (ha) "Home Assistant" else "MQTT"} · $deviceCount 台设备")
            }
        },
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
            if (ha && !source.enabled) DeviceHint("启用数据源后可发现实体。")
        },
    ) {
        LinkButton("添加设备", { open(DevicesEditor.UnitDetails(Device(sourceId = source.id, name = ""))) })
        if (ha) LinkButton("发现实体", { open(DevicesEditor.Discover(source)) }, enabled = source.enabled)
    }
}

private fun deviceStatus(
    source: Source,
    device: Device,
    link: Link,
    points: List<Point>,
    readings: Map<String, Reading>,
    now: Long,
): String {
    if (!device.enabled) return "设备已停用"
    if (!source.enabled) return "数据源已停用"
    if (link != Link.CONNECTED) return "数据源未连接"
    if (points.isEmpty()) return "尚未添加数据点"
    var enabled = false
    var cached = false
    var expired = false
    for (point in points) {
        if (!point.enabled) continue
        enabled = true
        val reading = readings[point.id] ?: continue
        if (reading.cached || reading.time <= 0) {
            cached = true
        } else if (now - reading.time >= point.staleSeconds * 1000L) {
            expired = true
        } else {
            return "有数据上报"
        }
    }
    return when {
        !enabled -> "数据点已停用"
        expired -> "上报已过期"
        cached -> "仅有缓存"
        else -> "等待上报"
    }
}

@Composable
private fun DeviceSummary(
    hub: Hub,
    device: Device,
    protocol: Protocol,
    status: String,
    collapsed: Boolean,
    onCollapse: (Boolean) -> Unit,
    open: (DevicesEditor) -> Unit,
) {
    ManageCard(
        name = device.name,
        summary = { DeviceHint(status) },
        enabled = device.enabled,
        onToggle = { value -> hub.edit { old -> old.copy(devices = old.devices.map { if (it.id == device.id) it.copy(enabled = value) else it }) } },
        onEdit = { open(DevicesEditor.UnitDetails(device)) },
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
        if (protocol == Protocol.MQTT) LinkButton("样本导入", { open(DevicesEditor.Sample(device)) })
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
    now: State<Long>,
    collapsed: Boolean,
    onCollapse: (Boolean) -> Unit,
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
        enabled = point.enabled,
        onToggle = { value -> hub.edit { old -> old.copy(points = old.points.map { if (it.id == point.id) it.copy(enabled = value) else it }) } },
        onEdit = { open(DevicesEditor.Mapping(point, source.protocol)) },
        collapsed = collapsed,
        onCollapse = onCollapse,
        modifier = Modifier.padding(start = 16.dp),
        summary = {
            if (reading != null) {
                val current by remember(reading, point.staleSeconds, now) {
                    derivedStateOf { !reading.cached && reading.time > 0 && now.value - reading.time < point.staleSeconds * 1000L }
                }
                Text(
                    "${reading.value} ${point.unit}",
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.title3,
                    color = if (status == null && current) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                val detail = remember(reading, point.staleSeconds, current) { readingStatus(reading, point, now.value) }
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
        details = {
            DeviceHint("${point.topic} · ${point.path.ifEmpty { "纯文本" }} · ${if (point.writable) "可控制" else "只读"}")
        },
    ) {
        LinkButton("添加到仪表盘", { open(DevicesEditor.AddTile(point)) })
    }
}

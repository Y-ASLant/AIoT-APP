package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import compose.iot.core.*
import compose.iot.ui.components.LinkButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.design.clipRowFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.IOException

internal fun Workspace.addEntity(
    source: Source,
    entity: Entity,
    target: Device?,
    boardId: String?,
): Workspace {
    if (points.any { it.topic == entity.id && (it.path == "state" || it.path == "$.state") && sourceFor(it)?.id == source.id }) return this
    val device = target ?: Device(sourceId = source.id, name = entity.name)
    val point = Point(deviceId = device.id, name = entity.name, topic = entity.id, path = "state", unit = entity.unit).withHaDefaults()
    val next = copy(devices = if (target == null) devices + device else devices, points = points + point)
    if (boardId == null) return next
    val control = if (entity.id.startsWith("binary_sensor.")) Control.INDICATOR else point.controls(Protocol.HA).first()
    return next.addDeviceTiles(boardId, listOf(Tile(pointId = point.id, control = control)))
}

private val entityRefreshLabels = listOf("下拉刷新", "松开刷新", "正在刷新", "刷新结束")

@Composable
internal fun EntityBrowser(
    hub: Hub,
    workspace: Workspace,
    source: Source,
    close: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var showNewOnly by remember { mutableStateOf(false) }
    var refreshing by remember(source.id) { mutableStateOf(true) }
    var entities by remember(source.id) { mutableStateOf(emptyList<Entity>()) }
    var error by remember(source.id) { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<Device?>(null) }
    var boardId by remember { mutableStateOf<String?>(workspace.boards.first().id) }
    val devices = remember(workspace.devices, source.id) { workspace.devices.filter { it.sourceId == source.id } }
    val deviceLabels = remember(devices) { listOf("为实体新建设备") + devices.map { it.name } }
    val added =
        remember(devices, workspace.points) {
            val ids = devices.mapTo(hashSetOf()) { it.id }
            workspace.points
                .asSequence()
                .filter { it.deviceId in ids && (it.path == "state" || it.path == "$.state") }
                .map { it.topic }
                .toSet()
        }
    val initialCount = remember(source.id) { added.size }
    val addedCount = added.size - initialCount
    LaunchedEffect(source.id, refreshing) {
        if (!refreshing) return@LaunchedEffect
        error = null
        try {
            entities = hub.entities(source.id)
        } catch (failure: IOException) {
            error = failure.message ?: "获取实体失败，请检查连接、令牌和访问权限。"
        }
        refreshing = false
    }
    val results =
        remember(entities, query, showNewOnly, if (showNewOnly) added else null) {
            val search = query.trim()
            if (search.isEmpty() && !showNewOnly) {
                entities
            } else {
                entities.filter {
                    (!showNewOnly || it.id !in added) && (search.isEmpty() || it.id.contains(search, true) || it.name.contains(search, true))
                }
            }
        }
    EditorPage("发现实体", close) { compact ->
        PullToRefresh(
            isRefreshing = refreshing,
            onRefresh = { refreshing = true },
            modifier = Modifier.fillMaxWidth().weight(1f),
            refreshTexts = entityRefreshLabels,
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    FormSection(source.name) {
                        DeviceChoice("添加到设备", target?.name ?: deviceLabels.first(), deviceLabels) {
                            target = devices.getOrNull(it - 1)
                        }
                        TargetBoard(workspace.boards, boardId) { boardId = it }
                    }
                }
                item { DeviceSearch(query, { query = it }, "搜索实体名称或 ID") }
                if (added.isNotEmpty()) {
                    item {
                        DeviceToggle("仅未添加", showNewOnly) { showNewOnly = it }
                    }
                }
                item {
                    when {
                        error != null -> DeviceHint("获取实体失败：$error", error = true)
                        refreshing && entities.isEmpty() -> Unit
                        entities.isEmpty() -> DeviceHint("此服务没有可用实体。")
                        results.isEmpty() && showNewOnly && query.isBlank() -> DeviceHint("此服务的实体均已添加。")
                        results.isEmpty() -> DeviceHint("没有匹配的实体。")
                        else -> DeviceHint("共 ${results.size} 个实体")
                    }
                }
                items(results, key = { it.id }) { entity ->
                    val known = entity.id in added
                    AppCard(Modifier.fillMaxWidth()) {
                        BasicComponent(
                            insideMargin = PaddingValues(16.dp),
                            endActions = {
                                AppTextButton(
                                    text = if (known) "已添加" else "添加",
                                    onClick = { hub.edit { it.addEntity(source, entity, target, boardId) } },
                                    modifier = Modifier.semantics { contentDescription = if (known) "${entity.name}已添加" else "添加${entity.name}" },
                                    minHeight = 48.dp,
                                    enabled = !known,
                                )
                            },
                        ) {
                            Text(entity.name, style = MiuixTheme.textStyles.headline2)
                            DeviceHint(entity.id)
                            val state =
                                when (entity.state) {
                                    "unknown" -> "未知"
                                    "unavailable" -> "不可用"
                                    else -> entity.state + entity.unit
                                }
                            Text(state, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        EditorActions(
            action = if (addedCount > 0) "完成 · 已添加 $addedCount" else "完成",
            compact = compact,
            enabled = true,
            onAction = close,
            secondary = {
                AppTextButton(
                    text = "刷新",
                    onClick = { refreshing = true },
                    enabled = !refreshing,
                )
            },
        )
    }
}

internal data class SampleField(
    val point: Point,
    val value: String,
    val control: Control,
)

internal data class SampleResult(
    val fields: List<SampleField>,
    val hint: String? = null,
)

private const val fieldLimit = 64

// Always verify the generated mapping against the same resolver used for live packets.
internal fun discoverFields(
    deviceId: String,
    topic: String,
    sample: String,
): SampleResult {
    val root =
        try {
            Json.parseToJsonElement(sample)
        } catch (_: IllegalArgumentException) {
            return SampleResult(emptyList(), "JSON 无效，请粘贴完整的上报消息。")
        }
    if (root !is JsonArray && root !is JsonObject) return SampleResult(emptyList(), "请输入 JSON 对象或数组。纯文本请使用单个数据点。")
    val packet = Packet(sample)
    val fields = mutableListOf<SampleField>()
    var skipped = false

    fun visit(
        value: JsonElement,
        path: String,
        depth: Int,
        direct: String? = null,
    ) {
        if (fields.size >= fieldLimit || depth > 16 || path.length > 512) {
            skipped = true
            return
        }
        when (value) {
            is JsonObject -> {
                value.forEach { (name, child) ->
                    val mapped = name.takeIf { depth == 0 && it.isNotBlank() && !it.startsWith('$') }
                    visit(child, "$path[${JsonPrimitive(name)}]", depth + 1, mapped)
                }
            }

            is JsonArray -> {
                value.forEachIndexed { index, child -> visit(child, "$path[$index]", depth + 1) }
            }

            is JsonPrimitive -> {
                val field = direct ?: path
                val point = Point(deviceId = deviceId, name = field, topic = topic, path = field)
                val preview =
                    try {
                        packet.value(point)
                    } catch (_: IllegalArgumentException) {
                        skipped = true
                        return
                    }
                val mapped =
                    when {
                        value.isString -> {
                            point
                        }

                        value.booleanOrNull != null -> {
                            point.copy(
                                onValue = "true",
                                offValue = "false",
                                buttonValue = "true",
                                commandType = JsonValueType.BOOLEAN,
                            )
                        }

                        else -> {
                            point.copy(commandType = JsonValueType.NUMBER)
                        }
                    }
                val control = if (mapped.commandType == JsonValueType.BOOLEAN) Control.INDICATOR else Control.VALUE
                fields += SampleField(mapped, preview, control)
            }
        }
    }
    visit(root, "$", 0)
    val hint =
        when {
            fields.isEmpty() -> "没有可解析的非空字段，请检查样本。"
            skipped -> "已略过空值或无法解析的路径，最多展示 $fieldLimit 个字段、16 层嵌套。"
            else -> null
        }
    return SampleResult(fields, hint)
}

@Composable
internal fun SampleForm(
    hub: Hub,
    workspace: Workspace,
    device: Device,
    close: () -> Unit,
) {
    var topic by remember { mutableStateOf("") }
    var sample by remember { mutableStateOf("") }
    var boardId by remember { mutableStateOf<String?>(workspace.boards.first().id) }
    var message by remember(topic, sample) { mutableStateOf<String?>(null) }
    var submitted by remember(topic, sample) { mutableStateOf(false) }
    var result by remember(topic, sample) { mutableStateOf<SampleResult?>(null) }
    val selected = remember(topic, sample) { mutableStateMapOf<String, Boolean>() }
    val names = remember(topic, sample) { mutableStateMapOf<String, String>() }
    val known =
        remember(workspace.points, topic) {
            workspace.points
                .asSequence()
                .filter { it.deviceId == device.id && it.topic == topic }
                .map { it.path }
                .toSet()
        }
    LaunchedEffect(submitted, topic, sample) {
        if (!submitted) return@LaunchedEffect
        val data = withContext(Dispatchers.Default) { discoverFields(device.id, topic, sample) }
        for ((point) in data.fields) {
            if (point.path !in known) selected[point.id] = true
        }
        result = data
    }
    val fields = result?.fields.orEmpty()
    val error =
        when {
            !validTopic(topic) -> "请输入具体的状态主题，不使用通配符。"
            sample.isBlank() -> "请先填写样本。"
            sample.length > sampleLimit -> "样本不能超过 $sampleLimit 个字符。"
            else -> null
        }
    val invalidName = selected.keys.any { names[it]?.isBlank() == true }
    val available = remember(fields, known) { fields.count { it.point.path !in known } }
    EditorPage("从样本添加", close) { compact ->
        val focus = LocalFocusManager.current
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                FormSection("设备 · ${device.name}") {
                    DeviceField("状态主题", topic, { topic = it }, placeholder = "greenhouse/state")
                    DeviceField("上报样本（不保存）", sample, { sample = it }, multiline = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinkButton(
                            text = "填入示例",
                            onClick = {
                                if (topic.isBlank()) topic = "greenhouse/state"
                                sample = """{"temperature":26.5,"humidity":65,"light":true}"""
                            },
                        )
                        LinkButton(
                            text = "最近收到",
                            onClick = {
                                val log = hub.logs.value.firstOrNull { it.sourceId == device.sourceId && it.topic == topic && it.kind == "收到" }
                                if (log == null) message = "该主题暂无消息" else sample = log.text
                            },
                            enabled = validTopic(topic),
                        )
                    }
                    if (error != null) DeviceHint(error)
                    message?.let { DeviceHint(it, error = true) }
                    if (submitted && result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    result?.hint?.let { DeviceHint(it, error = fields.isEmpty()) }
                }
            }
            if (fields.isNotEmpty()) {
                item {
                    FormSection("导入设置") {
                        TargetBoard(workspace.boards, boardId) { boardId = it }
                        if (available == 0) {
                            DeviceHint("样本中的字段均已添加。")
                        } else {
                            DeviceHint("可添加 $available 个只读数据点")
                            val allSelected = selected.size == available
                            LinkButton(if (allSelected) "取消全选" else "全选未添加字段", {
                                if (allSelected) {
                                    selected.clear()
                                } else {
                                    for ((point) in fields) {
                                        if (point.path !in known) selected[point.id] = true
                                    }
                                }
                            })
                        }
                        if (invalidName) DeviceHint("请填写已勾选的数据点名称。", error = true)
                    }
                }
                items(fields, key = { it.point.id }) { (point, value) ->
                    val knownField = point.path in known
                    val checked = point.id in selected
                    HorizontalDivider()
                    CheckboxPreference(
                        title = point.path + if (knownField) " · 已添加" else "",
                        checked = checked,
                        enabled = !knownField,
                        onCheckedChange = { if (it) selected[point.id] = true else selected.remove(point.id) },
                        modifier = Modifier.clipRowFeedback().semantics { toggleableState = ToggleableState(checked) },
                        insideMargin = PaddingValues(8.dp),
                        bottomAction = { Text(value, maxLines = 3, overflow = TextOverflow.Ellipsis) },
                    )
                    if (checked) DeviceField("数据点名称", names[point.id] ?: point.name, { names[point.id] = it })
                }
            }
        }
        if (fields.isEmpty()) {
            EditorActions(
                action = if (submitted && result == null) "解析中" else "解析样本",
                compact = compact,
                enabled = error == null && !submitted,
                onAction = {
                    focus.clearFocus()
                    submitted = true
                },
            )
        } else {
            EditorActions(
                action = "添加 ${selected.size} 个数据点",
                compact = compact,
                enabled = selected.isNotEmpty() && !invalidName,
                onAction = {
                    val chosen = fields.filter { it.point.id in selected }
                    val points = chosen.map { (point) -> point.copy(name = names[point.id]?.trim() ?: point.name) }
                    hub.edit { old ->
                        val updated = old.copy(points = old.points + points)
                        if (boardId == null) updated else updated.addDeviceTiles(boardId, chosen.map { Tile(pointId = it.point.id, control = it.control) })
                    }
                    hub.notify("已添加 ${points.size} 个数据点")
                    close()
                },
            )
        }
    }
}

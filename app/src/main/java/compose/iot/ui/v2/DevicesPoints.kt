package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import compose.iot.core.*
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.ControlPicker
import compose.iot.ui.design.AppArrowPreference
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val displayControls = listOf(Control.VALUE, Control.GAUGE, Control.BATTERY, Control.PROGRESS, Control.INDICATOR, Control.LOG, Control.CHART)
private val mqttControls = listOf(Control.SWITCH, Control.SLIDER, Control.BUTTON, Control.INPUT, Control.RGB, Control.SELECT, Control.JOYSTICK, Control.DIRECTION)

private val Point.commandDomain get() = commandTopic.ifEmpty { topic }.substringBefore('.')

private fun Point.haControls(): List<Control> =
    when (commandDomain) {
        "switch", "input_boolean", "automation", "script", "siren", "humidifier", "cover", "lock" -> listOf(Control.SWITCH)
        "light" -> if (path == "state" || path == "$.state") listOf(Control.SWITCH, Control.RGB) else listOf(Control.SLIDER, Control.INPUT)
        "fan" -> if (path == "state" || path == "$.state") listOf(Control.SWITCH) else listOf(Control.SLIDER, Control.INPUT)
        "number", "input_number" -> listOf(Control.SLIDER, Control.INPUT)
        "button", "input_button" -> listOf(Control.BUTTON)
        "text", "input_text" -> listOf(Control.INPUT)
        "select", "input_select" -> listOf(Control.SELECT, Control.INPUT)
        else -> emptyList()
    }

internal fun Point.withHaDefaults(): Point {
    val (on, off) =
        when (commandDomain) {
            "cover" -> "open" to "closed"
            "lock" -> "locked" to "unlocked"
            else -> "on" to "off"
        }
    return copy(onValue = on, offValue = off, buttonValue = "press", writable = haControls().isNotEmpty())
}

internal fun Point.controls(protocol: Protocol): List<Control> {
    if (!writable) return displayControls
    val controls =
        when (protocol) {
            Protocol.HA -> haControls()
            Protocol.MQTT -> mqttControls
        }
    return controls.filterNot { it == Control.SELECT && options.isEmpty() } + displayControls
}

internal fun Workspace.addDeviceTiles(
    boardId: String?,
    tiles: List<Tile>,
): Workspace = if (boardId == null) this else copy(boards = boards.map { if (it.id == boardId) it.copy(tiles = it.tiles + tiles) else it })

@Composable
internal fun TargetBoard(
    boards: List<Board>,
    boardId: String?,
    select: (String?) -> Unit,
) {
    val labels = remember(boards) { boards.map { it.name } + "仅创建数据点" }
    DeviceChoice("仪表盘", boards.find { it.id == boardId }?.name ?: labels.last(), labels) { select(boards.getOrNull(it)?.id) }
}

@Composable
internal fun PointTileForm(
    hub: Hub,
    workspace: Workspace,
    point: Point,
    close: () -> Unit,
) {
    val controls = remember(point) { point.controls(workspace.sourceFor(point)!!.protocol) }
    var control by remember { mutableStateOf(controls.first()) }
    var board by remember { mutableStateOf(workspace.boards.first()) }
    EditorForm(
        title = "添加到仪表盘",
        close = close,
        error = null,
        action = "添加",
        save = {
            val tile = Tile(pointId = point.id, control = control)
            hub.edit { it.addDeviceTiles(board.id, listOf(tile)) }
            hub.notify("已添加到「${board.name}」")
            close()
        },
    ) {
        FormSection(point.name) {
            val boards = remember(workspace.boards) { workspace.boards.map { it.name } }
            DeviceChoice("仪表盘", board.name, boards) { board = workspace.boards[it] }
            val existing = remember(board, point.id) { board.tiles.count { it.pointId == point.id } }
            if (existing > 0) DeviceHint("已有 $existing 个控件绑定此数据点")
            ControlPicker(controls, control) { control = it }
        }
    }
}

// Keep partial input (such as a minus sign) until it is a valid number. Never save a fallback value.
private data class PointNumbers(
    val scale: String,
    val offset: String,
    val precision: Int,
    val min: String,
    val max: String,
    val step: String,
    val stale: String,
) {
    constructor(point: Point) : this(
        point.scale.toString(),
        point.offset.toString(),
        point.precision,
        point.min.toString(),
        point.max.toString(),
        point.step.toString(),
        point.staleSeconds.toString(),
    )

    fun applyTo(point: Point): Point? {
        return point.copy(
            scale = scale.toDoubleOrNull() ?: return null,
            offset = offset.toDoubleOrNull() ?: return null,
            precision = precision,
            min = min.toFloatOrNull() ?: return null,
            max = max.toFloatOrNull() ?: return null,
            step = step.toFloatOrNull() ?: return null,
            staleSeconds = stale.toIntOrNull() ?: return null,
        )
    }
}

private fun precisionLabel(value: Int) = if (value == -1) "自动" else value.toString()

@Composable
private fun PrecisionPreference(
    precision: Int,
    onChange: (Int) -> Unit,
) {
    val focus = LocalFocusManager.current
    var draft by rememberSaveable(precision) { mutableStateOf<Int?>(null) }
    AppArrowPreference(
        title = "小数位数",
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        endActions = { Text(precisionLabel(precision), Modifier.padding(end = 8.dp), color = MiuixTheme.colorScheme.primary) },
        onClick = {
            focus.clearFocus()
            draft = precision
        },
    )
    val selected = draft ?: return
    ActionDialog(
        title = "小数位数",
        onDismiss = { draft = null },
        cancelText = "取消",
        onConfirm = {
            onChange(selected)
            draft = null
        },
    ) {
        NumberPicker(
            value = selected,
            onValueChange = { draft = it },
            range = -1..10,
            label = ::precisionLabel,
            textStyle = MiuixTheme.textStyles.title3,
            modifier =
                Modifier.clearAndSetSemantics {
                    contentDescription = "小数位数"
                    stateDescription = precisionLabel(selected)
                    progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), -1f..10f, 10)
                    setProgress { value ->
                        draft = value.roundToInt().coerceIn(-1, 10)
                        true
                    }
                },
        )
    }
}

@Composable
private fun NumberFields(
    values: PointNumbers,
    set: (PointNumbers) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DeviceField("倍率", values.scale, { set(values.copy(scale = it)) }, KeyboardType.Decimal, modifier = Modifier.weight(1f))
        DeviceField("偏移量", values.offset, { set(values.copy(offset = it)) }, KeyboardType.Decimal, modifier = Modifier.weight(1f))
    }
    PrecisionPreference(values.precision) { set(values.copy(precision = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DeviceField("最小值", values.min, { set(values.copy(min = it)) }, KeyboardType.Decimal, modifier = Modifier.weight(1f))
        DeviceField("最大值", values.max, { set(values.copy(max = it)) }, KeyboardType.Decimal, modifier = Modifier.weight(1f))
    }
    DeviceField("步长", values.step, { set(values.copy(step = it)) }, KeyboardType.Decimal)
    DeviceField("数据过期时间（秒）", values.stale, { set(values.copy(stale = it)) }, KeyboardType.Number)
}

@Composable
private fun CommandFields(
    point: Point,
    protocol: Protocol,
    update: (Point) -> Unit,
) {
    if (protocol == Protocol.MQTT) {
        DeviceField("指令主题（留空使用状态主题）", point.commandTopic, { update(point.copy(commandTopic = it)) }, placeholder = "greenhouse/set")
        DeviceField("指令 JSON 字段（留空发送纯文本）", point.commandField, { update(point.copy(commandField = it)) }, placeholder = "light")
        if (point.commandField.isNotEmpty()) {
            val types = remember { JsonValueType.entries.map { it.label } }
            DeviceChoice("JSON 值类型", point.commandType.label, types) { index ->
                val type = JsonValueType.entries[index]
                update(
                    if (type == JsonValueType.BOOLEAN) {
                        point.copy(commandType = type, onValue = "true", offValue = "false", buttonValue = "true")
                    } else {
                        point.copy(commandType = type)
                    },
                )
            }
        }
    } else {
        DeviceField("控制实体 ID（留空使用状态实体）", point.commandTopic, { command ->
            val updated = point.copy(commandTopic = command.trim())
            update(if (updated.commandDomain == point.commandDomain) updated else updated.withHaDefaults().copy(writable = true))
        })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DeviceField("开启值", point.onValue, { update(point.copy(onValue = it)) }, modifier = Modifier.weight(1f))
        DeviceField("关闭值", point.offValue, { update(point.copy(offValue = it)) }, modifier = Modifier.weight(1f))
    }
    DeviceField("点动按钮值", point.buttonValue, { update(point.copy(buttonValue = it)) }, multiline = true)
}

internal const val sampleLimit = 32768

private data class Preview(
    val result: String? = null,
    val error: String? = null,
)

private fun preview(
    point: Point?,
    sample: String,
): Preview =
    when {
        sample.isEmpty() -> {
            Preview()
        }

        sample.length > sampleLimit -> {
            Preview(error = "样本过长，请截取不超过 $sampleLimit 个字符。")
        }

        point == null -> {
            Preview(error = "请先填写有效的数值设置。")
        }

        else -> {
            try {
                Preview(result = readValue(point, sample) + point.unit)
            } catch (error: IllegalArgumentException) {
                Preview(error = error.message ?: "无法解析样本，请检查取值方式。")
            }
        }
    }

private class PointDraft(
    initial: Point,
) : ViewModel() {
    val point = mutableStateOf(initial)
    val numbers = mutableStateOf(PointNumbers(initial))
    val options = mutableStateOf(initial.options.joinToString("\n"))
    val sample = mutableStateOf("")
}

@Composable
internal fun PointForm(
    hub: Hub,
    workspace: Workspace,
    initial: Point,
    protocol: Protocol,
    close: () -> Unit,
) {
    val editing = workspace.points.any { it.id == initial.id }
    val ha = protocol == Protocol.HA
    val state = viewModel { PointDraft(initial) }
    var draft by state.point
    var numbers by state.numbers
    var options by state.options
    var sample by state.sample
    var boardId by rememberSaveable { mutableStateOf<String?>(workspace.boards.first().id) }
    val point =
        remember(draft, numbers, options) {
            numbers.applyTo(
                draft.copy(
                    name = draft.name.trim(),
                    topic = if (ha) draft.topic.trim() else draft.topic,
                    options =
                        options
                            .lineSequence()
                            .filter { it.isNotBlank() }
                            .distinct()
                            .toList(),
                ),
            )
        }
    val parsed = remember(point, sample) { preview(point, sample) }
    val error =
        when {
            point == null -> "请检查「数值与有效期」中的数字格式。"
            point.name.isBlank() -> "请填写数据点名称。"
            ha && !validEntityId(point.topic) -> "请输入小写的实体 ID，例如 sensor.temperature。"
            ha && point.writable && point.commandTopic.isNotEmpty() && !validEntityId(point.commandTopic) -> "请输入有效的控制实体 ID。"
            ha && point.writable && point.haControls().isEmpty() -> "此实体不支持控制，请指定控制实体或改为只读。"
            protocol == Protocol.MQTT && !validTopic(point.topic) -> "状态主题不能为空或包含通配符。"
            point.writable && point.onValue == point.offValue -> "开启值与关闭值不能相同。"
            else -> validatePoint(point) ?: parsed.error?.let { "样本预览失败：$it 请修正或清空样本。" }
        }
    val controls = remember(point, protocol) { (point ?: draft).controls(protocol) }
    var control by rememberSaveable(controls) { mutableStateOf(controls.first()) }
    EditorForm(
        title = if (editing) "编辑数据点" else "添加数据点",
        close = close,
        error = error,
        save = {
            if (point != null) {
                hub.edit { old ->
                    if (editing) {
                        old.copy(points = old.points.map { if (it.id == point.id) point else it })
                    } else {
                        val next = old.copy(points = old.points + point)
                        if (boardId == null) next else next.addDeviceTiles(boardId, listOf(Tile(pointId = point.id, control = control)))
                    }
                }
                val message =
                    when {
                        editing -> "数据点已更新"
                        boardId == null -> "已添加数据点"
                        else -> "已添加数据点和仪表盘控件"
                    }
                hub.notify(message)
                close()
            }
        },
    ) {
        val device = remember(workspace.devices, initial.deviceId) { workspace.devices.first { it.id == initial.deviceId } }
        FormSection("设备 · ${device.name}") {
            DeviceField("数据点名称", draft.name, { draft = draft.copy(name = it) }, placeholder = "例如：温度")
            DeviceField(
                if (ha) "HA 实体 ID" else "状态主题（订阅 Topic）",
                draft.topic,
                { topic ->
                    val updated = draft.copy(topic = topic)
                    draft =
                        if (ha && updated.commandDomain != draft.commandDomain) {
                            updated.withHaDefaults().copy(writable = draft.writable)
                        } else {
                            updated
                        }
                },
                placeholder = if (ha) "sensor.temperature" else "greenhouse/state",
            )
            DeviceField(
                "状态字段或 JSONPath",
                draft.path,
                { draft = draft.copy(path = it) },
                placeholder = if (ha) "state" else "留空读取纯文本",
            )
            DeviceField("单位（可选）", draft.unit, { draft = draft.copy(unit = it) }, placeholder = "°C")
        }
        FormSection("数据处理") {
            DeviceOptions("数值与有效期", initiallyExpanded = editing) {
                NumberFields(numbers) { numbers = it }
            }
            HorizontalDivider()
            DeviceOptions("样本预览") {
                DeviceField("上报样本（不保存）", sample, { sample = it }, multiline = true, placeholder = if (ha) "{\"state\":\"26.5\"}" else "{\"temperature\":26.5}")
                parsed.result?.let {
                    Text(
                        "预览：$it",
                        style = MiuixTheme.textStyles.headline2,
                        color = MiuixTheme.colorScheme.primary,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        FormSection("更新与控制") {
            DeviceToggle("启用数据点", draft.enabled) { draft = draft.copy(enabled = it) }
            DeviceToggle("允许控制", draft.writable) {
                draft = draft.copy(writable = it)
            }
            if (draft.writable) {
                CommandFields(draft, protocol) { draft = it }
                DeviceField("下拉选项（每行一个值）", options, { options = it }, multiline = true)
            }
        }
        if (editing) {
            DeleteDeviceItem("数据点", initial.name, "及其历史、关联控件和告警") {
                hub.edit { old -> old.copy(points = old.points.filterNot { it.id == initial.id }) }
                hub.notify("已删除数据点")
                close()
            }
        } else {
            FormSection("显示位置") {
                TargetBoard(workspace.boards, boardId) { boardId = it }
                if (boardId != null) ControlPicker(controls, control) { control = it }
            }
        }
    }
}

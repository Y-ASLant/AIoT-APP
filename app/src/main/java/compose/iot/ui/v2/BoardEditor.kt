package compose.iot.ui.v2

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import compose.iot.core.*
import compose.iot.ui.components.*
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppTabs
import compose.iot.ui.design.AppTextField
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BoardNameDialog(
    board: Board?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(board?.name.orEmpty()) }
    ActionDialog(
        title = if (board == null) "新建面板" else "重命名面板",
        onDismiss = onDismiss,
        confirmText = "保存",
        onConfirm = { onSave(name.trim()) },
        cancelText = "取消",
        confirmEnabled = name.isNotBlank(),
    ) {
        AppTextField(value = name, onValueChange = { name = it }, label = "面板名称", singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ConfirmRemoval(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ActionDialog(title, onDismiss, confirmText = "删除", onConfirm = onConfirm, cancelText = "取消", destructive = true) {
        Text(message, style = MiuixTheme.textStyles.body1)
    }
}

@Serializable
internal data class TileRoute(
    val boardId: String,
    val tileId: String?,
)

@Composable
internal fun TileEditor(
    hub: Hub,
    route: TileRoute,
    close: () -> Unit,
    onDevices: () -> Unit,
) {
    val workspace = remember(hub) { hub.config.value }
    val board = workspace.boards.find { it.id == route.boardId }
    val existing = board?.tiles?.find { it.id == route.tileId }
    if (board == null || (route.tileId != null && existing == null)) {
        LaunchedEffect(route) { close() }
        return
    }

    fun updateTiles(change: (List<Tile>) -> List<Tile>) {
        hub.edit { old ->
            old.copy(boards = old.boards.map { if (it.id == board.id) it.copy(tiles = change(it.tiles)) else it })
        }
        close()
    }
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var control by rememberSaveable {
        mutableStateOf(existing?.control ?: if (workspace.points.isEmpty()) Control.VIDEO else Control.VALUE)
    }
    var pointId by rememberSaveable {
        mutableStateOf(existing?.pointId?.takeIf { it.isNotEmpty() } ?: workspace.points.firstOrNull()?.id)
    }
    var style by rememberSaveable { mutableStateOf(existing?.style ?: Style.FILLED) }
    var width by rememberSaveable { mutableIntStateOf(existing?.width ?: if (control == Control.VIDEO) 2 else 1) }
    val point = workspace.points.find { it.id == pointId }
    val videoOnly = workspace.points.isEmpty() && control == Control.VIDEO
    val supported =
        remember(point, workspace.devices, workspace.sources) {
            point?.let { workspace.sourceFor(it)?.protocol }?.let { point.controls(it) }
        }
    val issue =
        when {
            control == Control.VIDEO -> null
            point == null -> "请先添加并选择数据点。"
            control.actuator && !point.writable -> "此数据点只读，请改用可写点或在设备页开启控制。"
            control == Control.SELECT && point.options.isEmpty() -> "请先在设备页为此数据点设置选项。"
            supported == null -> "数据源不可用，请重新选择数据点。"
            control !in supported -> "该数据点不支持此控件，请更换控件或数据点。"
            else -> null
        }
    EditorForm(
        title =
            when {
                existing != null -> "编辑控件"
                videoOnly -> "添加视频控件"
                else -> "添加控件"
            },
        close = close,
        error = issue,
        save = {
            val saved =
                Tile(
                    id = existing?.id ?: newId(),
                    pointId = if (control == Control.VIDEO) "" else requireNotNull(pointId),
                    control = control,
                    style = style,
                    width = width,
                    title = title.trim(),
                )
            updateTiles { tiles -> if (existing == null) tiles + saved else tiles.map { if (it.id == saved.id) saved else it } }
        },
    ) {
        FormSection("面板 · ${board.name}") {
            if (!videoOnly) ControlPicker(Control.entries, control) { control = it }
            if (control != Control.VIDEO && workspace.points.isNotEmpty()) {
                PointPicker(workspace, point) { pointId = it.id }
            }
            if (issue != null) LinkButton("管理数据点", onClick = onDevices)
            ControlHint(control, point)
            AppTextField(
                value = title,
                onValueChange = { title = it },
                label = "标题（可选）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FormSection("显示方式") {
            Text("样式", style = MiuixTheme.textStyles.subtitle)
            AppTabs(
                tabs = listOf("填充", "简约", "高亮"),
                selectedTabIndex = style.ordinal,
                onTabSelected = { style = Style.entries[it] },
            )
            Text("宽度 · 窄屏自动单列", style = MiuixTheme.textStyles.subtitle)
            AppTabs(tabs = listOf("1 列", "2 列"), selectedTabIndex = width - 1, onTabSelected = { width = it + 1 })
        }
        if (existing != null) {
            var deleting by rememberSaveable { mutableStateOf(false) }
            LinkButton("删除控件", onClick = { deleting = true }, modifier = Modifier.fillMaxWidth(), destructive = true)
            if (deleting) {
                ConfirmRemoval("删除这个控件？", "仅从当前面板移除，不会删除数据点、历史、告警或其他面板中的控件。", { deleting = false }) {
                    deleting = false
                    updateTiles { tiles -> tiles.filterNot { it.id == existing.id } }
                }
            }
        }
    }
}

@Composable
private fun PointPicker(
    workspace: Workspace,
    point: Point?,
    select: (Point) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val labels =
        remember(workspace.sources, workspace.devices, workspace.points) {
            val devices = workspace.devices.associateBy { it.id }
            val sources = workspace.sources.associateBy { it.id }
            workspace.points.map { entry ->
                val device = devices[entry.deviceId]
                val source = device?.let { sources[it.sourceId] }
                "${source?.name.orEmpty()} / ${device?.name.orEmpty()} / ${entry.name}"
            }
        }
    val index = workspace.points.indexOf(point)
    AppArrowPreference(
        title = "数据点",
        summary = labels.getOrNull(index) ?: "选择数据点",
        insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        onClick = {
            focus.clearFocus()
            expanded = true
        },
    )
    if (expanded) {
        ChoiceSheet(
            title = "选择数据点",
            choices = labels,
            selectedIndex = index,
            onDismiss = { expanded = false },
            onSelect = {
                select(workspace.points[it])
                expanded = false
            },
            summary = { i ->
                val entry = workspace.points[i]
                "${if (entry.writable) "可写" else "只读"} · ${entry.topic} ${entry.path}"
            },
        )
    }
}

@Composable
private fun ControlHint(
    control: Control,
    point: Point?,
) {
    val hint =
        when (control) {
            Control.VIDEO -> "使用「工具 → 视频流」中的本机配置。"
            Control.JOYSTICK -> "发送 x,y（右、上为正，范围 −100 至 100）。松手发送 0,0。"
            Control.DIRECTION -> "发送 up、down、left 或 right。松手发送 stop。"
            Control.RGB -> "发送十六进制颜色 #RRGGBB。"
            Control.SLIDER, Control.GAUGE, Control.BATTERY, Control.PROGRESS -> point?.let { "量程 ${it.min} – ${it.max} ${it.unit} · 在设备页修改" }
            else -> null
        }
    if (hint != null) Text(hint, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    if (control == Control.JOYSTICK || control == Control.DIRECTION) {
        Text("断网时停止命令可能无法到达，请在设备端设置安全超时。", color = MiuixTheme.colorScheme.error, style = MiuixTheme.textStyles.body2)
    }
}

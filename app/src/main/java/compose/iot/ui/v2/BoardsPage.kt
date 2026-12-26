package compose.iot.ui.v2

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import compose.iot.ui.components.ChoiceSheet
import compose.iot.ui.design.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class BoardAction { MANAGE, CREATE, RENAME, DELETE, ADD, TILE, REMOVE_TILE }

@Composable
fun BoardsPage(
    hub: Hub,
    bottomSpace: Dp,
    onDevices: () -> Unit,
    onConnect: (Protocol) -> Unit,
    onTransfer: () -> Unit,
    onVideo: () -> Unit,
    onHistory: (String) -> Unit,
    onAlerts: (String) -> Unit,
) {
    val workspace by hub.config.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings = remember(context) { context.getSharedPreferences("app_settings", Context.MODE_PRIVATE) }
    var selected by rememberSaveable { mutableStateOf(settings.getString("selected_board_id", null)) }
    val board = workspace.boards.find { it.id == selected } ?: workspace.boards.first()
    LaunchedEffect(board.id) {
        if (settings.getString("selected_board_id", null) != board.id) {
            settings.edit { putString("selected_board_id", board.id) }
        }
    }
    var editing by rememberSaveable(board.id) { mutableStateOf(false) }
    var action by rememberSaveable(board.id) { mutableStateOf<BoardAction?>(null) }
    var tileId by rememberSaveable(board.id) { mutableStateOf<String?>(null) }
    var continuous by remember(settings) { mutableStateOf(settings.getBoolean("slider_continuous_update", false)) }
    val links = hub.links.collectAsStateWithLifecycle()
    val empty = board.tiles.isEmpty()
    val grid = key(board.id, empty) { rememberLazyGridState() }
    val pastOverview by remember(grid) { derivedStateOf { grid.firstVisibleItemIndex > 0 } }

    fun changeTiles(change: (List<Tile>) -> List<Tile>) {
        hub.edit { old ->
            old.copy(boards = old.boards.map { if (it.id == board.id) it.copy(tiles = change(it.tiles)) else it })
        }
    }

    fun editTile(id: String?) {
        tileId = id
        action = BoardAction.TILE
    }

    val manage = { action = BoardAction.MANAGE }
    val dismiss = { action = null }
    BackHandler(enabled = editing && action == null) { editing = false }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = if (empty) 760.dp else Dp.Infinity).fillMaxSize()) {
            PageHeader(if (editing) "编辑布局" else "仪表盘") {
                if (pastOverview) {
                    IconButton(onClick = manage, modifier = Modifier.size(48.dp)) {
                        Icon(MiuixIcons.Layers, "切换或管理面板", Modifier.size(22.dp))
                    }
                }
                if (editing) {
                    AppTextButton(text = "完成", onClick = { editing = false }, colors = ButtonDefaults.textButtonColorsPrimary())
                } else {
                    if (!empty) {
                        IconButton(onClick = { editing = true }, modifier = Modifier.size(48.dp)) {
                            Icon(MiuixIcons.Sort, "编辑布局", Modifier.size(23.dp))
                        }
                    }
                    IconButton(
                        onClick = { if (workspace.points.isEmpty()) action = BoardAction.ADD else editTile(null) },
                        modifier = Modifier.size(48.dp),
                        backgroundColor = MiuixTheme.colorScheme.primary,
                        cornerRadius = actionRadius,
                    ) {
                        Icon(MiuixIcons.Add, "添加控件", Modifier.size(25.dp), tint = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
            val overview: @Composable () -> Unit = {
                BoardOverview(board, workspace, links.value, editing, manage, onDevices)
            }
            val padding = PaddingValues(top = 8.dp, bottom = bottomSpace + 16.dp)
            val body = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
            if (empty) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(1),
                    state = grid,
                    modifier = body,
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "overview") { overview() }
                    item(key = "setup") { EmptyBoard(workspace, onDevices, onConnect, { editTile(null) }, onTransfer) }
                }
            } else {
                BoardGrid(
                    modifier = body,
                    grid = grid,
                    overview = overview,
                    links = links,
                    board = board,
                    workspace = workspace,
                    hub = hub,
                    contentPadding = padding,
                    editing = editing,
                    continuous = continuous,
                    onContinuous = {
                        continuous = it
                        settings.edit { putBoolean("slider_continuous_update", it) }
                    },
                    onEdit = ::editTile,
                    onMove = { from, to ->
                        changeTiles { tiles -> tiles.toMutableList().apply { add(to, removeAt(from)) } }
                    },
                    onResize = { target ->
                        changeTiles { tiles -> tiles.map { if (it.id == target.id) it.copy(width = 3 - it.width) else it } }
                    },
                    onHistory = onHistory,
                    onAlerts = onAlerts,
                    onVideo = onVideo,
                )
            }
        }
    }

    val tile = tileId?.let { id -> board.tiles.find { it.id == id } }
    when (action) {
        BoardAction.ADD -> {
            AppSheet(title = "添加到${board.name}", onDismissRequest = dismiss, insideMargin = DpSize(16.dp, 0.dp)) {
                Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    AppEntry("数据控件", "先在设备页接入数据源并添加数据点", MiuixIcons.SearchDevice) {
                        dismiss()
                        onDevices()
                    }
                    AppEntry("视频控件", "使用本机视频流，无需数据点", MiuixIcons.ScreenMirroring) { editTile(null) }
                    AppEntry("新建面板", "为其他场景创建空白面板", MiuixIcons.Layers) { action = BoardAction.CREATE }
                }
            }
        }

        BoardAction.MANAGE -> {
            BoardMenu(
                boards = workspace.boards,
                current = board,
                onDismiss = dismiss,
                onSelect = {
                    selected = it.id
                    dismiss()
                },
                onAction = { action = it },
            )
        }

        BoardAction.CREATE, BoardAction.RENAME -> {
            val creating = action == BoardAction.CREATE
            BoardNameDialog(if (creating) null else board, dismiss) { name ->
                val saved = if (creating) Board(name = name) else board.copy(name = name)
                hub.edit { old ->
                    old.copy(boards = if (creating) old.boards + saved else old.boards.map { if (it.id == saved.id) it.copy(name = name) else it })
                }
                selected = saved.id
                dismiss()
            }
        }

        BoardAction.DELETE -> {
            val last = workspace.boards.size == 1
            ConfirmRemoval(
                title = "删除面板“${board.name}”？",
                message = "将移除面板及其中的 ${board.tiles.size} 个控件，保留数据点、历史与告警。" + if (last) "将新建空白首页。" else "",
                onDismiss = dismiss,
            ) {
                hub.edit { old -> old.copy(boards = old.boards.filterNot { it.id == board.id }.ifEmpty { listOf(Board(name = "首页")) }) }
                selected =
                    hub.config.value.boards
                        .first()
                        .id
                dismiss()
            }
        }

        BoardAction.TILE -> {
            TileEditor(
                workspace = workspace,
                existing = tile,
                onDismiss = dismiss,
                onDelete = { action = BoardAction.REMOVE_TILE },
                onDevices = {
                    dismiss()
                    onDevices()
                },
            ) { saved ->
                changeTiles { tiles -> if (tile == null) tiles + saved else tiles.map { if (it.id == saved.id) saved else it } }
                dismiss()
            }
        }

        BoardAction.REMOVE_TILE -> {
            ConfirmRemoval(
                title = "删除这个控件？",
                message = "仅从当前面板移除，不会删除数据点、历史、告警或其他面板中的控件。",
                onDismiss = { action = BoardAction.TILE },
            ) {
                changeTiles { tiles -> tiles.filterNot { it.id == tileId } }
                if (board.tiles.size == 1) editing = false
                dismiss()
            }
        }

        null -> {}
    }
}

@Composable
private fun BoardMenu(
    boards: List<Board>,
    current: Board,
    onDismiss: () -> Unit,
    onSelect: (Board) -> Unit,
    onAction: (BoardAction) -> Unit,
) {
    ChoiceSheet(
        title = "管理面板",
        choices = remember(boards) { boards.map { it.name } },
        selectedIndex = boards.indexOf(current),
        summary = { "${boards[it].tiles.size} 个控件" },
        onDismiss = onDismiss,
        onSelect = { onSelect(boards[it]) },
    ) {
        HorizontalDivider()
        BasicComponent(title = "新建面板", startAction = { Icon(MiuixIcons.Add, null) }, onClick = { onAction(BoardAction.CREATE) })
        BasicComponent(title = "重命名当前面板", startAction = { Icon(MiuixIcons.Edit, null) }, onClick = { onAction(BoardAction.RENAME) })
        BasicComponent(
            title = "删除当前面板",
            startAction = { Icon(MiuixIcons.Delete, null, tint = MiuixTheme.colorScheme.error) },
            onClick = { onAction(BoardAction.DELETE) },
        )
    }
}

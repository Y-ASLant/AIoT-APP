// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Hyper.kt, MainActivity.kt) — GPL-3.0
package compose.iot.ui.v2

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import compose.iot.ui.components.ChoiceSheet
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class BoardAction { CREATE, RENAME, DELETE, TILE, REMOVE_TILE }

@Composable
fun BoardsPage(
    hub: Hub,
    bottomSpace: Dp,
    onDevices: () -> Unit,
    onTransfer: () -> Unit,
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

    fun changeTiles(change: (List<Tile>) -> List<Tile>) {
        hub.edit { old ->
            old.copy(boards = old.boards.map { if (it.id == board.id) it.copy(tiles = change(it.tiles)) else it })
        }
    }

    fun editTile(id: String?) {
        tileId = id
        action = BoardAction.TILE
    }

    BackHandler(enabled = editing && action == null) { editing = false }
    val empty = board.tiles.isEmpty()
    val miuix = LocalAppearance.current.miuix
    val compact = LocalWindowInfo.current.containerDpSize.height < 480.dp
    val links = hub.links.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val bar = if (miuix && !compact) MiuixScrollBehavior() else null
        val inset = if (miuix) 12.dp else 16.dp
        Column(
            Modifier
                .widthIn(max = if (empty) 760.dp else Dp.Infinity)
                .fillMaxSize()
                .then(if (bar != null) Modifier.nestedScroll(bar.nestedScrollConnection) else Modifier),
        ) {
            val grid = key(board.id, empty) { rememberLazyGridState() }
            val collapsed by remember(grid) { derivedStateOf { grid.firstVisibleItemIndex > 0 } }
            var managing by rememberSaveable { mutableStateOf(false) }
            BoardBar(
                bar = bar,
                compact = compact,
                boards = workspace.boards,
                current = board,
                editing = editing,
                collapsed = collapsed,
                expanded = managing,
                onExpand = { managing = it },
                onSelect = { selected = it.id },
                onAction = { action = it },
                onToggle = { editing = !editing },
                onAdd = { editTile(null) },
            )
            val overview: @Composable () -> Unit = {
                BoardOverview(
                    board = board,
                    workspace = workspace,
                    links = links.value,
                    editing = editing,
                    onManage = { managing = true },
                    onDevices = onDevices,
                )
            }
            val padding = PaddingValues(top = 6.dp, bottom = bottomSpace + 16.dp)
            if (empty) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(1),
                    state = grid,
                    modifier = Modifier.fillMaxSize().padding(horizontal = inset),
                    contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(if (miuix) 12.dp else 14.dp),
                ) {
                    item { overview() }
                    item {
                        EmptyBoard(
                            workspace = workspace,
                            onDevices = onDevices,
                            onAdd = { editTile(null) },
                            onTransfer = onTransfer,
                            onManage = { managing = true },
                        )
                    }
                }
            } else {
                BoardGrid(
                    modifier = Modifier.fillMaxSize().padding(horizontal = inset),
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
                )
            }
        }
    }

    val dismiss = { action = null }
    val tile = tileId?.let { id -> board.tiles.find { it.id == id } }
    when (action) {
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
                dismiss()
            }
        }

        null -> {}
    }
}

@Composable
private fun BoardBar(
    bar: ScrollBehavior?,
    compact: Boolean,
    boards: List<Board>,
    current: Board,
    editing: Boolean,
    collapsed: Boolean,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    onSelect: (Board) -> Unit,
    onAction: (BoardAction) -> Unit,
    onToggle: () -> Unit,
    onAdd: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    val miuix = LocalAppearance.current.miuix
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val narrow = maxWidth < 300.dp * scale
        val controls: @Composable RowScope.() -> Unit = {
            if (collapsed && bar != null) {
                IconButton(onClick = { onExpand(true) }, modifier = Modifier.size(48.dp)) {
                    Icon(MiuixIcons.Layers, "切换或管理面板", Modifier.size(23.dp), tint = colors.onSurface)
                }
            }
            if (current.tiles.isNotEmpty() || editing) {
                val label = if (editing) "完成" else "编辑布局"
                if (miuix || narrow) {
                    IconButton(onClick = onToggle, modifier = Modifier.size(48.dp)) {
                        Icon(
                            if (editing) MiuixIcons.Ok else MiuixIcons.Sort,
                            label,
                            Modifier.size(23.dp),
                            tint = if (editing) colors.primary else colors.onSurface,
                        )
                    }
                } else {
                    AppTextButton(
                        text = label,
                        onClick = onToggle,
                        minHeight = 48.dp,
                        cornerRadius = 16.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.textButtonColors(color = MaterialTheme.colorScheme.secondaryContainer, textColor = MaterialTheme.colorScheme.onSecondaryContainer),
                        textStyle = styles.body2.copy(fontWeight = FontWeight.Medium),
                    )
                    Spacer(Modifier.width(8.dp))
                }
            }
            IconButton(
                onClick = onAdd,
                modifier = Modifier.size(48.dp),
                backgroundColor = if (miuix) Color.Transparent else colors.primary,
                cornerRadius = 16.dp,
            ) {
                Icon(MiuixIcons.Add, "添加控件", Modifier.size(25.dp), tint = if (miuix) colors.primary else colors.onPrimary)
            }
        }
        if (bar != null) {
            TopAppBar(
                title = if (collapsed && !narrow) current.name else "仪表盘",
                largeTitle = "仪表盘",
                modifier = Modifier.consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
                scrollBehavior = bar,
                defaultWindowInsetsPadding = false,
                actions = controls,
            )
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 13.dp, top = if (compact) 4.dp else 12.dp, bottom = if (compact) 2.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    if (!compact) {
                        Text("AIoT", style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp, color = colors.primary)
                    }
                    // Keep both title lines equally tall so a short grid cannot re-expand itself at the scroll limit.
                    Crossfade(targetState = collapsed, animationSpec = tween(155), label = "面板标题") { showBoard ->
                        val picker = if (showBoard) Modifier.clickable(role = Role.Button) { onExpand(true) } else Modifier
                        Row(picker.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (showBoard) current.name else "仪表盘",
                                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                                fontSize = if (compact || narrow || showBoard) 22.sp else 32.sp,
                                lineHeight = if (compact || narrow) 28.sp else 40.sp,
                                fontWeight = if (miuix) FontWeight.Medium else FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (showBoard) {
                                Icon(MiuixIcons.ChevronForward, "切换或管理面板", Modifier.padding(start = 6.dp).size(18.dp).rotate(90f))
                            }
                        }
                    }
                }
                controls()
            }
        }
    }
    if (expanded) {
        fun manage(action: BoardAction) {
            onExpand(false)
            onAction(action)
        }
        ChoiceSheet(
            title = "管理面板",
            choices = remember(boards) { boards.map { it.name } },
            selectedIndex = boards.indexOf(current),
            summary = { "${boards[it].tiles.size} 个控件" },
            onDismiss = { onExpand(false) },
            onSelect = {
                onExpand(false)
                onSelect(boards[it])
            },
        ) {
            HorizontalDivider()
            BasicComponent(title = "新建面板", startAction = { Icon(MiuixIcons.Add, null) }, onClick = { manage(BoardAction.CREATE) })
            BasicComponent(title = "重命名当前面板", startAction = { Icon(MiuixIcons.Edit, null) }, onClick = { manage(BoardAction.RENAME) })
            BasicComponent(
                title = "删除当前面板",
                startAction = { Icon(MiuixIcons.Delete, null, tint = MiuixTheme.colorScheme.error) },
                onClick = { manage(BoardAction.DELETE) },
            )
        }
    }
}

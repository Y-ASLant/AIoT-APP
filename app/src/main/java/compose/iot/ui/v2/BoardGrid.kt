// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Home.kt, Hyper.kt) — GPL-3.0
package compose.iot.ui.v2

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import compose.iot.core.alerts.abnormal
import compose.iot.ui.components.actuator
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppIconAction
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.design.StatusDot
import compose.iot.ui.design.themeCardRadius
import compose.iot.ui.theme.page.video.VideoTile
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

// Keep the grid stable under the finger. Commit only once, on a successful drop.
private class BoardDrag(
    private val grid: LazyGridState,
) {
    var from by mutableIntStateOf(-1)
    var to by mutableIntStateOf(-1)
    var cursor by mutableStateOf(Offset.Zero)

    // Grid index zero is the full-width overview, not a reorderable tile.
    fun start(position: Offset) {
        val layout = grid.layoutInfo
        val y = position.y - layout.beforeContentPadding
        val hit =
            layout.visibleItemsInfo.firstOrNull {
                it.index > 0 && position.x >= it.offset.x && position.x < it.offset.x + it.size.width &&
                    y >= it.offset.y && y < it.offset.y + it.size.height
            } ?: return
        from = hit.index - 1
        cursor = position
        to = from
    }

    fun move(position: Offset) {
        cursor = position
        val layout = grid.layoutInfo
        val y = position.y - layout.beforeContentPadding
        val closest =
            layout.visibleItemsInfo.minByOrNull {
                if (it.index == 0) return@minByOrNull Float.POSITIVE_INFINITY
                val dx = position.x - position.x.coerceIn(it.offset.x.toFloat(), (it.offset.x + it.size.width).toFloat())
                val dy = y - y.coerceIn(it.offset.y.toFloat(), (it.offset.y + it.size.height).toFloat())
                dx * dx + dy * dy
            }
        to = (closest?.index ?: 0) - 1
    }

    fun clear() {
        from = -1
        to = -1
    }
}

@Composable
internal fun BoardGrid(
    modifier: Modifier,
    grid: LazyGridState,
    overview: @Composable () -> Unit,
    links: State<Map<String, Link>>,
    board: Board,
    workspace: Workspace,
    hub: Hub,
    contentPadding: PaddingValues,
    editing: Boolean,
    continuous: Boolean,
    onContinuous: (Boolean) -> Unit,
    onEdit: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onResize: (Tile) -> Unit,
    onHistory: (String) -> Unit,
    onAlerts: (String) -> Unit,
    onVideo: () -> Unit,
) {
    val drag = remember(grid, editing, board.tiles) { BoardDrag(grid) }
    val moveTile by rememberUpdatedState(onMove)
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val columnWidth = with(LocalDensity.current) { maxOf(172.dp, 16.sp.toDp() * 10) }
    val bindings =
        remember(workspace.points, workspace.devices, workspace.sources, workspace.rules) {
            val devices = workspace.devices.associateBy { it.id }
            val sources = workspace.sources.associateBy { it.id }
            val rules =
                workspace.rules
                    .asSequence()
                    .filter { it.enabled }
                    .groupBy { it.pointId }
            workspace.points.associate { point ->
                val device = devices[point.deviceId]
                point.id to Binding(point, device, device?.let { sources[it.sourceId] }, rules[point.id].orEmpty())
            }
        }
    val now by hub.now.collectAsStateWithLifecycle()
    val readings by hub.readings.collectAsStateWithLifecycle()
    val commands by hub.commands.collectAsStateWithLifecycle()
    val gestures =
        if (editing) {
            Modifier.pointerInput(drag) {
                detectDragGesturesAfterLongPress(
                    onDragStart = drag::start,
                    onDragCancel = drag::clear,
                    onDragEnd = {
                        if (drag.from >= 0 && drag.to >= 0 && drag.from != drag.to) moveTile(drag.from, drag.to)
                        drag.clear()
                    },
                    onDrag = { change, _ ->
                        if (drag.from >= 0) {
                            change.consume()
                            drag.move(change.position)
                        }
                    },
                )
            }
        } else {
            Modifier
        }
    Box(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(columnWidth),
            state = grid,
            modifier = Modifier.fillMaxSize().then(gestures),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { overview() }
            itemsIndexed(
                items = board.tiles,
                key = { _, tile -> tile.id },
                span = { _, tile -> GridItemSpan(tile.width.coerceIn(1, maxLineSpan)) },
            ) { index, tile ->
                val binding = bindings[tile.pointId]
                val title = tile.title.ifBlank { binding?.point?.name ?: tile.control.label }
                BoardCard(tile.style, dragging = index == drag.from, target = index == drag.to) {
                    if (editing || tile.control == Control.VIDEO || binding == null) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (editing) Icon(MiuixIcons.Sort, null, Modifier.size(18.dp), tint = MiuixTheme.colorScheme.primary)
                            TileTitle(title, Modifier.weight(1f))
                            EditTileButton(title) { onEdit(tile.id) }
                        }
                    }
                    when {
                        editing -> {
                            Text(
                                "${index + 1} · ${tile.control.label} · ${tile.width} 列",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MoveTileButton(title, forward = true, enabled = index > 0) { onMove(index, index - 1) }
                                AppTextButton(
                                    text = if (tile.width == 1) "加宽" else "缩窄",
                                    onClick = { onResize(tile) },
                                    modifier = Modifier.weight(1f),
                                    insideMargin = PaddingValues(0.dp),
                                    minHeight = 48.dp,
                                )
                                MoveTileButton(title, forward = false, enabled = index < board.tiles.lastIndex) { onMove(index, index + 1) }
                            }
                        }

                        tile.control == Control.VIDEO -> {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                // The player scrolls its status pane inside the grid's unbounded item.
                                val height = (maxWidth * 9f / 16f + 64.dp).coerceIn(240.dp, 480.dp)
                                VideoTile(onVideo, Modifier.fillMaxWidth().height(height))
                            }
                        }

                        binding == null -> {
                            Text(
                                "数据点不存在，请重新绑定。",
                                Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.error,
                            )
                        }

                        else -> {
                            key(tile.pointId, tile.control) {
                                BoundContent(
                                    title = title,
                                    binding = binding,
                                    control = tile.control,
                                    hub = hub,
                                    reading = readings[tile.pointId],
                                    link = binding.source?.let { links.value[it.id] },
                                    now = now,
                                    command = commands[tile.pointId],
                                    continuous = continuous,
                                    onContinuous = onContinuous,
                                    onEdit = { onEdit(tile.id) },
                                    onHistory = onHistory,
                                    onAlerts = onAlerts,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (drag.from >= 0) {
            LaunchedEffect(drag, edge) {
                while (isActive) {
                    val layout = grid.layoutInfo
                    val height = (layout.viewportSize.height - layout.afterContentPadding).coerceAtLeast(0)
                    val zone = minOf(edge, height / 3f)
                    val y = drag.cursor.y
                    val distance =
                        when {
                            y < zone -> (y - zone).coerceAtLeast(-edge)
                            y > height - zone -> (y - height + zone).coerceAtMost(edge)
                            else -> 0f
                        }
                    if (distance != 0f && grid.scrollBy(distance / 3f) != 0f) drag.move(drag.cursor)
                    delay(24)
                }
            }
            if (drag.to >= 0) {
                AppCard(
                    modifier =
                        Modifier.layout { measurable, constraints ->
                            val hint = measurable.measure(constraints)
                            layout(hint.width, hint.height) {
                                val x = (drag.cursor.x - hint.width / 2f).roundToInt()
                                val y = (drag.cursor.y - hint.height - 12.dp.toPx()).roundToInt()
                                hint.place(
                                    x.coerceIn(0, constraints.maxWidth - hint.width),
                                    y.coerceIn(0, constraints.maxHeight - hint.height),
                                )
                            }
                        },
                    colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.primary, contentColor = MiuixTheme.colorScheme.onPrimary),
                    insideMargin = PaddingValues(12.dp),
                ) {
                    Text("移至第 ${drag.to + 1} 位", style = MiuixTheme.textStyles.subtitle)
                }
            }
        }
    }
}

@Composable
private fun TileTitle(
    title: String,
    modifier: Modifier,
) {
    Text(
        title,
        modifier.semantics { heading() },
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        style = MiuixTheme.textStyles.headline1,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun EditTileButton(
    title: String,
    onClick: () -> Unit,
) {
    AppIconAction("编辑控件：$title", MiuixIcons.Edit, onClick, Modifier.size(20.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
private fun MoveTileButton(
    title: String,
    forward: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    AppIconAction(
        label = if (forward) "前移：$title" else "后移：$title",
        icon = MiuixIcons.ChevronForward,
        onClick = onClick,
        iconModifier = Modifier.size(20.dp).rotate(if (forward) -90f else 90f),
        enabled = enabled,
    )
}

@Composable
private fun BoardCard(
    style: Style,
    dragging: Boolean,
    target: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val background by animateColorAsState(
        when {
            target -> colors.primary.copy(alpha = .16f).compositeOver(colors.surfaceContainer)
            style == Style.MINIMAL -> colors.surface
            style == Style.HIGHLIGHT -> colors.primary.copy(alpha = .08f).compositeOver(colors.surfaceContainer)
            else -> colors.surfaceContainer
        },
        tween(175),
        label = "tileColor",
    )
    val frame =
        when {
            target -> Modifier.squircleBorder(2.dp, colors.primary, themeCardRadius)
            dragging -> Modifier.squircleBorder(2.dp, colors.onSurfaceVariantSummary, themeCardRadius)
            style == Style.MINIMAL -> Modifier.squircleBorder(1.dp, colors.outline, themeCardRadius)
            style == Style.HIGHLIGHT -> Modifier.squircleBorder(1.dp, colors.primary.copy(alpha = .32f), themeCardRadius)
            else -> Modifier
        }
    AppCard(cornerRadius = themeCardRadius, colors = CardDefaults.defaultColors(color = background)) {
        Column(frame.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), content = content)
    }
}

private data class Binding(
    val point: Point,
    val device: Device?,
    val source: Source?,
    val rules: List<Rule>,
)

@Composable
private fun BoundContent(
    title: String,
    binding: Binding,
    control: Control,
    hub: Hub,
    reading: Reading?,
    link: Link?,
    now: Long,
    command: Command?,
    continuous: Boolean,
    onContinuous: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onHistory: (String) -> Unit,
    onAlerts: (String) -> Unit,
) {
    val (point, device, source, rules) = binding
    val available = source?.enabled == true && device?.enabled == true && point.enabled
    val alertCount = if (available) rules.count { it.abnormal(point, reading, now) == true } else 0
    val connected = available && link == Link.CONNECTED
    val unsafeRetain =
        source?.protocol == Protocol.MQTT && source.retain &&
            (control == Control.JOYSTICK || control == Control.DIRECTION)
    val colors = MiuixTheme.colorScheme
    val status =
        when {
            !available -> "已停用"
            connected -> "已连接"
            link == Link.CONNECTING -> "连接中"
            link == Link.RETRYING -> "重连中"
            else -> "未连接"
        }
    val statusColor = if (connected) colors.primary else colors.onSurfaceVariantSummary
    Column(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TileTitle(title, Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusDot(statusColor)
                    Text(status, style = MiuixTheme.textStyles.footnote1, color = statusColor)
                }
            }
            Text(
                "${source?.name.orEmpty()} / ${device?.name.orEmpty()}",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PointControls(
            control = control,
            point = point,
            protocol = source?.protocol,
            reading = reading,
            hub = hub,
            enabled = connected && point.writable && !unsafeRetain,
            command = command,
            continuous = continuous,
            onContinuous = onContinuous,
        )
        val issue =
            when {
                unsafeRetain -> "请先关闭数据源的 Retain，避免保留运动指令。"
                control.actuator && !point.writable -> "数据点只读"
                else -> null
            }
        if (issue != null || command != null) {
            val error = issue != null || command == Command.FAILED || command == Command.TIMEOUT
            Text(
                issue ?: commandLabel(command),
                style = MiuixTheme.textStyles.subtitle,
                color = if (error) colors.error else colors.primary,
            )
        }
        Text(
            readingStatus(reading, point, now),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
        )
    }
    HorizontalDivider(Modifier.padding(horizontal = 8.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TileAction("历史", Modifier.weight(1f)) { onHistory(point.id) }
        TileAction("告警", Modifier.weight(1f), alertCount) { onAlerts(point.id) }
        EditTileButton(title, onEdit)
    }
}

@Composable
private fun TileAction(
    label: String,
    modifier: Modifier,
    count: Int = 0,
    onClick: () -> Unit,
) {
    AppButton(
        onClick = onClick,
        modifier = modifier,
        insideMargin = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(color = Color.Transparent, contentColor = MiuixTheme.colorScheme.primary),
    ) {
        Text(label, style = MiuixTheme.textStyles.body2)
        if (count > 0) {
            Spacer(Modifier.width(4.dp))
            Badge { Text(if (count > 99) "99+" else count.toString()) }
        }
    }
}

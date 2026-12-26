// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Home.kt, Hyper.kt) — GPL-3.0
package compose.iot.ui.v2

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import compose.iot.core.*
import compose.iot.ui.components.LinkButton
import compose.iot.ui.components.actuator
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTextButton
import compose.iot.ui.design.themeCardRadius
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.theme.page.video.VideoTile
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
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
) {
    val gap = if (LocalAppearance.current.miuix) 12.dp else 8.dp
    val drag = remember(grid, editing, board.tiles) { BoardDrag(grid) }
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val columnWidth = with(LocalDensity.current) { maxOf(172.dp, 16.sp.toDp() * 10) }
    val bindings =
        remember(workspace.points, workspace.devices, workspace.sources) {
            val devices = workspace.devices.associateBy { it.id }
            val sources = workspace.sources.associateBy { it.id }
            workspace.points.associate { point ->
                val device = devices[point.deviceId]
                point.id to Binding(point, device, device?.let { sources[it.sourceId] })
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
                        if (drag.from >= 0 && drag.to >= 0 && drag.from != drag.to) onMove(drag.from, drag.to)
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
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalArrangement = Arrangement.spacedBy(gap),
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
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val glyph =
                            when {
                                editing -> MiuixIcons.Sort
                                tile.control == Control.VIDEO -> MiuixIcons.ScreenMirroring
                                tile.control.actuator -> MiuixIcons.Tune
                                tile.control == Control.LOG -> MiuixIcons.ListView
                                else -> MiuixIcons.GridView
                            }
                        Icon(glyph, null, Modifier.size(20.dp), tint = MiuixTheme.colorScheme.primary)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            title,
                            Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MiuixTheme.textStyles.headline1,
                            fontWeight = FontWeight.Medium,
                        )
                        IconButton(onClick = { onEdit(tile.id) }, modifier = Modifier.size(48.dp)) {
                            Icon(MiuixIcons.Edit, "编辑控件：$title", Modifier.size(20.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    when {
                        editing -> {
                            Text(
                                "${index + 1} · ${tile.control.label} · ${tile.width} 列",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                                VideoTile(Modifier.fillMaxWidth().height(height))
                            }
                        }

                        binding == null -> {
                            Text("数据点不存在，请重新绑定。")
                        }

                        else -> {
                            key(tile.pointId, tile.control) {
                                BoundContent(
                                    binding = binding,
                                    control = tile.control,
                                    hub = hub,
                                    reading = readings[tile.pointId],
                                    link = binding.source?.let { links.value[it.id] },
                                    now = now,
                                    command = commands[tile.pointId],
                                    continuous = continuous,
                                    onContinuous = onContinuous,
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
                        Modifier.offset {
                            IntOffset((drag.cursor.x - 48.dp.toPx()).roundToInt().coerceAtLeast(0), (drag.cursor.y - 60.dp.toPx()).roundToInt().coerceAtLeast(0))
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
private fun MoveTileButton(
    title: String,
    forward: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics { if (!enabled) disabled() },
    ) {
        Icon(
            imageVector = if (forward) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (forward) "前移：$title" else "后移：$title",
            tint = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface,
        )
    }
}

@Composable
private fun BoardCard(
    style: Style,
    dragging: Boolean,
    target: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val material = MaterialTheme.colorScheme
    val miuix = LocalAppearance.current.miuix
    val radius by animateDpAsState(
        if (target && !miuix) themeCardRadius + 6.dp else themeCardRadius,
        spring(dampingRatio = .72f),
        label = "tileShape",
    )
    val background by animateColorAsState(
        when {
            target -> if (miuix) colors.tertiaryContainer else material.primaryContainer
            style == Style.MINIMAL -> colors.surface
            style == Style.HIGHLIGHT -> colors.primary.copy(alpha = .09f).compositeOver(colors.surfaceContainer)
            miuix -> colors.surfaceContainer
            else -> material.surfaceContainer
        },
        tween(if (miuix) 175 else 195),
        label = "tileColor",
    )
    val stroke =
        when {
            target -> 3.dp to colors.primary
            dragging -> 2.dp to colors.onSurfaceVariantSummary
            style == Style.MINIMAL -> 1.dp to colors.outline
            style == Style.HIGHLIGHT && miuix -> 1.dp to colors.primary.copy(alpha = .32f)
            else -> null
        }
    val fill =
        if (!miuix && style == Style.HIGHLIGHT && !target) {
            Modifier.background(Brush.linearGradient(listOf(material.primaryContainer, material.surfaceContainerHigh)))
        } else {
            Modifier
        }
    val frame =
        when {
            stroke == null -> fill
            miuix -> fill.squircleBorder(stroke.first, stroke.second, radius)
            else -> fill.border(stroke.first, stroke.second, RoundedCornerShape(radius))
        }
    AppCard(cornerRadius = radius, colors = CardDefaults.defaultColors(color = background)) {
        Column(
            frame.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

private data class Binding(
    val point: Point,
    val device: Device?,
    val source: Source?,
)

@Composable
private fun BoundContent(
    binding: Binding,
    control: Control,
    hub: Hub,
    reading: Reading?,
    link: Link?,
    now: Long,
    command: Command?,
    continuous: Boolean,
    onContinuous: (Boolean) -> Unit,
    onHistory: (String) -> Unit,
    onAlerts: (String) -> Unit,
) {
    val (point, device, source) = binding
    val available = source?.enabled == true && device?.enabled == true && point.enabled
    val connected = available && link == Link.CONNECTED
    val unsafeRetain =
        source?.protocol == Protocol.MQTT && source.retain &&
            (control == Control.JOYSTICK || control == Control.DIRECTION)
    val status =
        when {
            !available -> "已停用"
            connected -> "服务已连接"
            link == Link.CONNECTING -> "连接中"
            link == Link.RETRYING -> "等待重连"
            else -> "服务未连接"
        }
    val location = "${source?.name.orEmpty()} / ${device?.name.orEmpty()}"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(7.dp).background(if (connected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline, CircleShape))
        Text(
            "$location · $status",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
    Text(
        readingStatus(reading, point, now),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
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
    if (unsafeRetain) {
        Text("连续控制不能保留运动指令，请先关闭数据源的 Retain。", color = MiuixTheme.colorScheme.error)
    } else if (control.actuator && !point.writable) {
        Text("数据点只读", color = MiuixTheme.colorScheme.error)
    } else if (command != null) {
        Text(
            commandLabel(command),
            style = MiuixTheme.textStyles.subtitle,
            color = if (command == Command.FAILED || command == Command.TIMEOUT) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LinkButton(text = "历史", onClick = { onHistory(point.id) }, modifier = Modifier.weight(1f))
        LinkButton(text = "告警", onClick = { onAlerts(point.id) }, modifier = Modifier.weight(1f))
    }
}

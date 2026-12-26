package compose.iot.ui.v2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.iot.R
import compose.iot.core.*
import compose.iot.ui.design.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BoardOverview(
    board: Board,
    workspace: Workspace,
    links: Map<String, Link>,
    editing: Boolean,
    onManage: () -> Unit,
    onDevices: () -> Unit,
) {
    val sources = workspace.sources
    val online = remember(sources, links) { sources.count { it.enabled && links[it.id] == Link.CONNECTED } }
    val status =
        when {
            sources.isEmpty() -> "未接入数据源"
            online > 0 -> "$online / ${sources.size} 数据源在线"
            sources.any { it.enabled && links[it.id] == Link.CONNECTING } -> "正在连接"
            sources.none { it.enabled } -> "数据源已停用"
            else -> "数据源离线"
        }
    if (board.tiles.isEmpty()) {
        PanelSummary(board.name, status, online > 0, workspace, onManage)
        return
    }
    val colors = MiuixTheme.colorScheme
    AppCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val selector: @Composable (Modifier) -> Unit = { modifier ->
                BoardSelector(board.name, onManage, colors.onSurface, modifier, large = false)
            }
            val state: @Composable () -> Unit = {
                Row(
                    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "管理设备", onClick = onDevices),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusDot(if (online > 0) colors.primary else colors.onSurfaceVariantActions)
                    Text(status, style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary)
                    Icon(MiuixIcons.ChevronForward, null, Modifier.size(14.dp), tint = colors.onSurfaceVariantActions)
                }
            }
            if (maxWidth < 260.dp * LocalDensity.current.fontScale) {
                Column {
                    selector(Modifier.fillMaxWidth())
                    state()
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    selector(Modifier.weight(1f))
                    state()
                }
            }
        }
        if (editing) {
            Text("长按拖动排序，改动自动保存。编辑时不会下发指令。", Modifier.padding(bottom = 8.dp), style = MiuixTheme.textStyles.body2, color = colors.primary)
        }
    }
}

@Composable
private fun BoardSelector(
    title: String,
    onManage: () -> Unit,
    color: Color,
    modifier: Modifier,
    large: Boolean,
) {
    Row(
        modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onManage),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!large) Icon(MiuixIcons.Layers, null, Modifier.size(20.dp), tint = MiuixTheme.colorScheme.primary)
        Text(
            title,
            modifier = Modifier.weight(1f, fill = false),
            color = color,
            style = if (large) MiuixTheme.textStyles.title2 else MiuixTheme.textStyles.headline1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(MiuixIcons.ChevronForward, "切换或管理面板", Modifier.size(18.dp).rotate(90f), tint = color)
    }
}

@Composable
private fun PanelSummary(
    name: String,
    status: String,
    online: Boolean,
    workspace: Workspace,
    onManage: () -> Unit,
) {
    val primary = MiuixTheme.colorScheme.primary
    val base = Color(0xFF0C2832)
    val accent = lerp(base, primary, .46f)
    val tint = lerp(primary, Color.White, .65f)
    val brush = remember(accent) { Brush.linearGradient(listOf(base, accent)) }
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = base, contentColor = Color.White),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(brush).padding(horizontal = 18.dp, vertical = 14.dp)) {
            val showDiagram = maxWidth > 266.dp * LocalDensity.current.fontScale
            if (showDiagram) SignalDiagram(tint, Modifier.align(Alignment.CenterEnd).width(122.dp))
            Column(Modifier.fillMaxWidth().padding(end = if (showDiagram) 132.dp else 0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusDot(if (online) Color(0xFF60F7C4) else tint)
                    Text(status, style = MiuixTheme.textStyles.footnote1, color = Color.White.copy(.86f))
                }
                BoardSelector(name, onManage, Color.White, Modifier.fillMaxWidth(), large = true)
                val summary =
                    when {
                        workspace.sources.isEmpty() -> "选择下方协议，开始接入"
                        workspace.devices.isEmpty() -> "已接入 ${workspace.sources.size} 个数据源，下一步添加设备"
                        else -> "${workspace.devices.size} 台设备 · ${workspace.points.size} 个数据点"
                    }
                Text(summary, color = Color.White.copy(.82f), style = MiuixTheme.textStyles.body2)
            }
        }
    }
}

/** An abstract radio and three routed traces, never a simulated live reading. */
@Composable
private fun SignalDiagram(
    tint: Color,
    modifier: Modifier,
) {
    Canvas(modifier.aspectRatio(1.35f)) {
        scale(size.width / 135f, pivot = Offset.Zero) {
            val center = Offset(70f, 49f)
            val trace = tint.copy(.54f)
            for (x in 5..135 step 10) {
                for (y in 4..100 step 10) drawCircle(tint.copy(.22f), .8f, Offset(x.toFloat(), y.toFloat()))
            }

            fun route(
                a: Offset,
                b: Offset,
                end: Offset,
            ) {
                drawLine(trace, center, a, 1.5f, StrokeCap.Round)
                drawLine(trace, a, b, 1.5f, StrokeCap.Round)
                drawLine(trace, b, end, 1.5f, StrokeCap.Round)
                drawCircle(tint.copy(.14f), 9f, end)
                drawCircle(tint, 4f, end, style = Stroke(1.8f))
            }
            route(Offset(46f, 49f), Offset(26f, 29f), Offset(13f, 29f))
            route(Offset(89f, 49f), Offset(115f, 75f), Offset(126f, 75f))
            route(Offset(70f, 65f), Offset(46f, 89f), Offset(24f, 89f))
            drawCircle(tint.copy(.14f), 23f, center)
            drawCircle(tint.copy(.18f), 16f, center)
            drawCircle(tint, 11f, center)
            drawCircle(Color(0xFF13484C), 5f, center)
            val wave = Stroke(2.5f, cap = StrokeCap.Round)
            repeat(2) { index ->
                val r = 30f + 9f * index
                drawArc(tint, -126f, 72f, false, center - Offset(r, r), Size(r * 2, r * 2), style = wave)
            }
        }
    }
}

@Composable
internal fun EmptyBoard(
    workspace: Workspace,
    onDevices: () -> Unit,
    onConnect: (Protocol) -> Unit,
    onAdd: () -> Unit,
    onTransfer: () -> Unit,
) {
    val hasPoints = workspace.points.isNotEmpty()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (workspace.sources.isEmpty()) {
            SectionHeading("接入设备")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val protocols: @Composable (Modifier) -> Unit = { modifier ->
                    ProtocolTile("MQTT", "订阅与发布", R.drawable.fluentiot24regular, modifier) { onConnect(Protocol.MQTT) }
                    ProtocolTile("Home Assistant", "发现实体", R.drawable.homeassistant, modifier) { onConnect(Protocol.HA) }
                }
                if (maxWidth >= 314.dp * LocalDensity.current.fontScale) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        protocols(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { protocols(Modifier.fillMaxWidth()) }
                }
            }
        } else {
            val action =
                when {
                    hasPoints -> "添加第一个控件"
                    workspace.devices.isEmpty() -> "添加设备"
                    else -> "添加数据点"
                }
            AppTextButton(
                action,
                if (hasPoints) onAdd else onDevices,
                modifier = Modifier.fillMaxWidth(),
                minHeight = 50.dp,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
        SectionHeading("快捷操作")
        AppCard(Modifier.fillMaxWidth()) {
            if (hasPoints) {
                AppEntry("管理设备", "查看连接和数据点", MiuixIcons.SearchDevice, onDevices)
            } else {
                AppEntry("添加视频控件", "使用本机视频流，无需数据点", MiuixIcons.ScreenMirroring, onAdd)
            }
            HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
            AppEntry("导入配置", "扫码或从文件恢复面板", MiuixIcons.Import, onTransfer)
        }
    }
}

@Composable
private fun ProtocolTile(
    label: String,
    summary: String,
    icon: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = MiuixTheme.colorScheme
    AppCard(modifier, insideMargin = PaddingValues(14.dp), onClick = onClick, showIndication = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(28.dp), tint = c.primary)
            Icon(MiuixIcons.ChevronForward, null, Modifier.size(16.dp), tint = c.onSurfaceVariantActions)
        }
        Spacer(Modifier.height(14.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(summary, style = MiuixTheme.textStyles.footnote1, color = c.onSurfaceVariantSummary)
    }
}

package compose.iot.ui.v2

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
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
import top.yukonga.miuix.kmp.utils.MiuixIndication

private val lightFeedback = MiuixIndication(Color.White)
private val overviewInset = 8.dp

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
        SignalCard { tint ->
            Row(Modifier.padding(start = overviewInset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusDot(if (online > 0) Color(0xFF60F7C4) else tint)
                Text(status, style = MiuixTheme.textStyles.footnote1, color = Color.White.copy(.86f))
            }
            BoardSelector(board.name, onManage, Color.White, Modifier.fillMaxWidth(), large = true)
            if (workspace.devices.isNotEmpty()) {
                Text(
                    "${workspace.devices.size} 台设备 · ${workspace.points.size} 个数据点",
                    modifier = Modifier.padding(start = overviewInset),
                    color = Color.White.copy(.82f),
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
        return
    }
    val colors = MiuixTheme.colorScheme
    AppCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(6.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val selector: @Composable (Modifier) -> Unit = { modifier ->
                BoardSelector(board.name, onManage, colors.onSurface, modifier, large = false)
            }
            val state: @Composable (Modifier) -> Unit = { modifier ->
                Row(
                    modifier.overviewAction(onDevices, label = "管理设备"),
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
                    state(Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    selector(Modifier.weight(1f))
                    state(Modifier)
                }
            }
        }
        if (editing) {
            Text("长按拖动排序 · 自动保存", Modifier.padding(horizontal = overviewInset, vertical = 4.dp), style = MiuixTheme.textStyles.body2, color = colors.primary)
        }
    }
}

@Composable
private fun Modifier.overviewAction(
    onClick: () -> Unit,
    label: String? = null,
    onDark: Boolean = false,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    // Keep the full touch target, but draw feedback only around the visible group.
    return this
        .heightIn(min = 48.dp)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
        .wrapContentSize(Alignment.CenterStart)
        .clipRowFeedback()
        .indication(interaction, if (onDark) lightFeedback else LocalIndication.current)
        .heightIn(min = 40.dp)
        .padding(horizontal = overviewInset, vertical = 4.dp)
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
        modifier.overviewAction(onManage, onDark = large),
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
                    ProtocolTile("MQTT", R.drawable.fluentiot24regular, modifier) { onConnect(Protocol.MQTT) }
                    ProtocolTile("Home Assistant", R.drawable.homeassistant, modifier) { onConnect(Protocol.HA) }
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
                AppEntry("管理设备", MiuixIcons.SearchDevice, onClick = onDevices)
            } else {
                AppEntry("添加视频控件", MiuixIcons.ScreenMirroring, onClick = onAdd)
            }
            HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp))
            AppEntry("导入配置", MiuixIcons.Import, onClick = onTransfer)
        }
    }
}

@Composable
private fun ProtocolTile(
    label: String,
    icon: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = MiuixTheme.colorScheme
    AppCard(modifier, insideMargin = PaddingValues(14.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(28.dp), tint = c.primary)
            Icon(MiuixIcons.ChevronForward, null, Modifier.size(16.dp), tint = c.onSurfaceVariantActions)
        }
        Spacer(Modifier.height(10.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (Hyper.kt, Home.kt) — GPL-3.0
package compose.iot.ui.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.iot.core.Board
import compose.iot.core.Link
import compose.iot.core.Workspace
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.themeCardRadius
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun BoardOverview(
    board: Board,
    workspace: Workspace,
    links: Map<String, Link>,
    editing: Boolean,
    onManage: () -> Unit,
    onDevices: () -> Unit,
) {
    val c = MiuixTheme.colorScheme
    val appearance = LocalAppearance.current
    val sources = workspace.sources
    val online = remember(sources, links) { sources.count { it.enabled && links[it.id] == Link.CONNECTED } }
    val status = if (sources.isEmpty()) "尚未接入数据源" else "$online/${sources.size} 个数据源在线"
    val tone =
        when {
            online == 0 -> c.onSurfaceVariantSummary
            appearance.monet || !appearance.miuix -> c.primary
            isSystemInDarkTheme() -> Color(0xFF63DBB2)
            else -> Color(0xFF087659)
        }
    if (board.tiles.isEmpty()) {
        BoardHero(board.name, workspace, status, tone, onManage)
        return
    }
    val background = if (appearance.miuix) c.surfaceContainer else MaterialTheme.colorScheme.secondaryContainer
    AppCard(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = background)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
            val selector: @Composable (Modifier) -> Unit = { modifier ->
                Row(
                    modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onManage),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(MiuixIcons.Layers, null, Modifier.size(21.dp), tint = c.primary)
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(board.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 17.sp)
                        Text("${board.tiles.size} 个控件", fontSize = 13.sp, color = c.onSurfaceVariantSummary)
                    }
                    Icon(MiuixIcons.ChevronForward, "切换或管理面板", Modifier.size(16.dp).rotate(90f), tint = c.primary)
                }
            }
            val connection: @Composable () -> Unit = {
                if (sources.isNotEmpty()) {
                    Row(
                        Modifier.heightIn(min = 48.dp).clickable(onClickLabel = "管理设备", role = Role.Button, onClick = onDevices),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).background(tone, CircleShape))
                        Text(status, fontSize = 14.sp, color = tone)
                        Icon(MiuixIcons.ChevronForward, null, Modifier.size(14.dp), tint = tone)
                    }
                }
            }
            if (maxWidth < 284.dp * LocalDensity.current.fontScale) {
                Column {
                    selector(Modifier.fillMaxWidth())
                    connection()
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selector(Modifier.weight(1f))
                    connection()
                }
            }
        }
        if (editing) {
            Text(
                "长按拖动排序，改动自动保存。编辑时不会下发指令。",
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                style = MiuixTheme.textStyles.body2,
                color = c.primary,
            )
        }
    }
}

@Composable
private fun BoardHero(
    name: String,
    workspace: Workspace,
    status: String,
    tone: Color,
    onManage: () -> Unit,
) {
    val miuix = LocalAppearance.current.miuix
    val c = MiuixTheme.colorScheme
    val colors = MaterialTheme.colorScheme
    val background = if (miuix) lerp(c.surfaceContainer, c.primary, if (isSystemInDarkTheme()) .19f else .115f) else colors.primaryContainer
    val hint =
        when {
            workspace.points.isNotEmpty() -> "从 ${workspace.points.size} 个数据点中选择，添加第一个控件。"
            workspace.sources.isEmpty() -> "接入 MQTT 或 Home Assistant，在这里查看实时数据、控制设备。"
            workspace.devices.isEmpty() -> "在设备页添加设备和数据点，再为面板添加控件。"
            else -> "为已接入的设备添加数据点，再回到这里添加控件。"
        }
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = themeCardRadius + if (miuix) 8.dp else 10.dp,
        colors = CardDefaults.defaultColors(color = background),
        onClick = onManage,
        showIndication = true,
    ) {
        val fill = if (miuix) Modifier else Modifier.background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)))
        BoxWithConstraints(fill.fillMaxWidth()) {
            val ornament = !miuix && maxWidth >= 280.dp * LocalDensity.current.fontScale
            if (miuix) {
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                    Icon(
                        MiuixIcons.GridView,
                        null,
                        Modifier.offset(x = 14.dp, y = 10.dp).size(118.dp).rotate(12f),
                        tint = c.primary.copy(alpha = .14f),
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = if (miuix) 18.dp else 22.dp, vertical = if (miuix) 16.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    if (miuix) Modifier else Modifier.background(colors.surface.copy(alpha = .62f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.size(8.dp).background(tone, CircleShape))
                    Text(status, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = tone)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                name,
                                Modifier.weight(1f, fill = false),
                                fontSize = if (miuix) 38.sp else 40.sp,
                                lineHeight = 46.sp,
                                fontWeight = if (miuix) FontWeight.SemiBold else FontWeight.Bold,
                                color = c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(MiuixIcons.ChevronForward, "切换或管理面板", Modifier.size(20.dp).rotate(90f), tint = c.onSurface)
                        }
                        Text(hint, fontSize = 14.sp, lineHeight = 21.sp, color = c.onSurface)
                    }
                    if (ornament) MaterialBoardMark()
                }
            }
        }
    }
}

@Composable
private fun MaterialBoardMark() {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(88.dp).drawWithCache {
            val r = size.minDimension / 2
            val p = Path()
            for (i in 0..360) {
                val a = i * PI / 180
                val b = r * (.91 + .085 * cos(12 * a))
                val x = r + (b * cos(a)).toFloat()
                val y = r + (b * sin(a)).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            onDrawBehind {
                drawPath(p, colors.primary)
                drawCircle(colors.primaryContainer, .31f * r, center + Offset(r * .16f, -r * .18f))
                drawCircle(colors.tertiaryContainer, .10f * r, center + Offset(-r * .31f, r * .34f))
            }
        },
    )
}

@Composable
internal fun EmptyBoard(
    workspace: Workspace,
    onDevices: () -> Unit,
    onAdd: () -> Unit,
    onTransfer: () -> Unit,
    onManage: () -> Unit,
) {
    val miuix = LocalAppearance.current.miuix
    val hasPoints = workspace.points.isNotEmpty()
    val action =
        when {
            hasPoints -> "添加控件"
            workspace.sources.isNotEmpty() -> "管理设备"
            else -> "接入设备"
        }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (miuix) 12.dp else 14.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val actions: @Composable (Modifier) -> Unit = { modifier ->
                BoardActionTile(
                    modifier,
                    if (hasPoints) MiuixIcons.Add else MiuixIcons.SearchDevice,
                    action,
                    primary = true,
                    onClick = if (hasPoints) onAdd else onDevices,
                )
                BoardActionTile(modifier, MiuixIcons.Import, "导入配置", primary = false, onClick = onTransfer)
            }
            val gap = if (miuix) 12.dp else 6.dp
            if (maxWidth >= 256.dp * LocalDensity.current.fontScale) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    actions(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(gap)) { actions(Modifier.fillMaxWidth()) }
            }
        }
        AppCard(Modifier.fillMaxWidth()) {
            if (hasPoints) {
                BoardShortcut(MiuixIcons.SearchDevice, "管理设备", "${workspace.devices.size} 个设备 · ${workspace.points.size} 个数据点", onDevices)
            } else {
                BoardShortcut(MiuixIcons.ScreenMirroring, "添加视频控件", "无需绑定数据点", onAdd)
            }
            BoardShortcut(MiuixIcons.Layers, "管理面板", "切换、新建、重命名或删除面板", onManage)
        }
    }
}

@Composable
private fun BoardActionTile(
    modifier: Modifier,
    icon: ImageVector,
    name: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val miuix = LocalAppearance.current.miuix
    val c = MiuixTheme.colorScheme
    val colors = MaterialTheme.colorScheme
    val background =
        when {
            miuix -> c.surfaceContainer
            primary -> colors.primary
            else -> colors.surfaceContainerHigh
        }
    val ink = if (!miuix && primary) colors.onPrimary else c.onSurface
    AppButton(
        modifier = modifier,
        onClick = onClick,
        cornerRadius =
            when {
                miuix -> themeCardRadius + 2.dp
                primary -> themeCardRadius + 6.dp
                else -> themeCardRadius * .7f
            },
        insideMargin = if (miuix) PaddingValues(horizontal = 16.dp, vertical = 14.dp) else PaddingValues(17.dp),
        colors = ButtonDefaults.buttonColors(color = background, contentColor = ink),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (miuix) 10.dp else 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(24.dp), tint = if (!miuix && primary) ink else c.primary)
                Spacer(Modifier.weight(1f))
                Icon(MiuixIcons.ChevronForward, null, Modifier.size(16.dp), tint = ink.copy(alpha = .58f))
            }
            Text(name, fontSize = if (miuix) 17.sp else 20.sp, lineHeight = 25.sp, fontWeight = if (miuix) FontWeight.Medium else FontWeight.Bold, color = ink)
        }
    }
}

@Composable
private fun BoardShortcut(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    val c = MiuixTheme.colorScheme
    BasicComponent(
        title = title,
        summary = summary,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        startAction = { Icon(icon, null, Modifier.padding(end = 12.dp).size(21.dp), tint = c.primary) },
        endActions = { Icon(MiuixIcons.ChevronForward, null, Modifier.size(16.dp), tint = c.onSurfaceVariantSummary) },
        onClick = onClick,
    )
}

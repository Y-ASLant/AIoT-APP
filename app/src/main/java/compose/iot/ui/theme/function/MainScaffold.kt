// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (MainActivity.kt, Hyper.kt) — GPL-3.0
package compose.iot.ui.theme.function

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import compose.iot.core.Hub
import compose.iot.core.Protocol
import compose.iot.ui.design.PageHeader
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.theme.page.SettingsPage
import compose.iot.ui.v2.BoardsPage
import compose.iot.ui.v2.DevicesPage
import compose.iot.ui.v2.ToolsPage
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class Tab(
    val label: String,
    val icon: ImageVector,
) {
    BOARDS("仪表盘", MiuixIcons.GridView),
    DEVICES("设备", MiuixIcons.Link),
    TOOLS("工具", MiuixIcons.Tune),
    SETTINGS("设置", MiuixIcons.Settings),
}

private val tabMotion = tween<IntOffset>(durationMillis = 310, easing = CubicBezierEasing(.22f, .68f, .18f, 1f))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScaffold(
    navController: NavController,
    hub: Hub,
    snackbar: SnackbarHostState,
) {
    var selected by rememberSaveable { mutableStateOf(Tab.BOARDS) }
    var requestedProtocol by rememberSaveable { mutableStateOf<Protocol?>(null) }
    val saved = rememberSaveableStateHolder()
    val appearance = LocalAppearance.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val surface = MiuixTheme.colorScheme.surface
    val typing = WindowInsets.isImeVisible
    BoxWithConstraints(Modifier.fillMaxSize().background(surface)) {
        val wide = maxWidth >= 600.dp
        val showDock = !wide && !typing
        val backdrop = if (showDock && appearance.blur) rememberLayerBackdrop() else null
        Scaffold(
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).imePadding(),
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (showDock) AppDock(selected = selected, onSelect = { selected = it }, backdrop = backdrop)
            },
        ) { insets ->
            Row(Modifier.fillMaxSize()) {
                if (wide) SideNavigation(selected) { selected = it }
                AnimatedContent(
                    targetState = selected,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds()
                            .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                            .background(surface),
                    label = "主导航",
                    transitionSpec = {
                        val direction = if ((targetState > initialState) != rtl) 1 else -1
                        val enter = slideInHorizontally(tabMotion) { direction * it }
                        val exit = slideOutHorizontally(tabMotion) { -direction * it }
                        (enter togetherWith exit) using null
                    },
                ) { tab ->
                    saved.SaveableStateProvider(tab.name) {
                        MainPage(
                            tab = tab,
                            bottomSpace = insets.calculateBottomPadding(),
                            navController = navController,
                            hub = hub,
                            requestedProtocol = requestedProtocol,
                            onRequestHandled = { requestedProtocol = null },
                            openDevices = { protocol ->
                                requestedProtocol = protocol
                                selected = Tab.DEVICES
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SideNavigation(
    selected: Tab,
    onSelect: (Tab) -> Unit,
) {
    val haptic = LocalHapticFeedback.current

    fun select(tab: Tab) {
        if (tab != selected) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelect(tab)
        }
    }
    NavigationRail(modifier = Modifier.navigationBarsPadding(), defaultWindowInsetsPadding = false) {
        Tab.entries.forEach { tab -> NavigationRailItem(selected == tab, { select(tab) }, tab.icon, tab.label) }
    }
}

@Composable
private fun MainPage(
    tab: Tab,
    bottomSpace: Dp,
    navController: NavController,
    hub: Hub,
    requestedProtocol: Protocol?,
    onRequestHandled: () -> Unit,
    openDevices: (Protocol?) -> Unit,
) {
    val openTransfer = { navController.navigate("transfer") }
    val openVideo = { navController.navigate("video_stream") }
    if (tab == Tab.BOARDS) {
        BoardsPage(
            hub = hub,
            bottomSpace = bottomSpace,
            onDevices = { openDevices(null) },
            onConnect = openDevices,
            onTransfer = openTransfer,
            onVideo = openVideo,
            onHistory = { navController.navigate("history/${Uri.encode(it)}") },
            onAlerts = { navController.navigate("alerts/${Uri.encode(it)}") },
        )
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            PageHeader(tab.label)
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                when (tab) {
                    Tab.DEVICES -> DevicesPage(hub, bottomSpace, openTransfer, requestedProtocol, onRequestHandled)
                    Tab.TOOLS -> ToolsPage(hub, bottomSpace, { openDevices(null) }, openVideo)
                    Tab.SETTINGS -> SettingsPage(navController, bottomSpace)
                    Tab.BOARDS -> Unit
                }
            }
        }
    }
}

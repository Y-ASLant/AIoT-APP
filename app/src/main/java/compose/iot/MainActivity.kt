package compose.iot

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.util.Consumer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withStarted
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import compose.iot.core.AppHub
import compose.iot.mqtt.MqttForegroundService
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.design.AppTopBar
import compose.iot.ui.theme.AppTheme
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.theme.LocalPreferences
import compose.iot.ui.theme.function.MainScaffold
import compose.iot.ui.theme.function.Tab
import compose.iot.ui.theme.page.AboutPage
import compose.iot.ui.theme.page.AppearancePage
import compose.iot.ui.theme.page.ChangelogPage
import compose.iot.ui.theme.page.video.VideoStreamPage
import compose.iot.ui.v2.AlertsPage
import compose.iot.ui.v2.DeviceEditor
import compose.iot.ui.v2.DeviceEditorPage
import compose.iot.ui.v2.HistoryPage
import compose.iot.ui.v2.RuleEditor
import compose.iot.ui.v2.RuleRoute
import compose.iot.ui.v2.TileEditor
import compose.iot.ui.v2.TileRoute
import compose.iot.ui.v2.TransferPage
import compose.iot.ui.v2.TransferRoute
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as AiotApp
        splash.setKeepOnScreenCondition { app.preferencesManager == null }
        setContent {
            var notification by rememberSaveable { mutableStateOf(NotificationLink.from(intent)) }
            DisposableEffect(Unit) {
                val listener = Consumer<Intent> { notification = NotificationLink.from(it) }
                addOnNewIntentListener(listener)
                onDispose { removeOnNewIntentListener(listener) }
            }
            AppTheme {
                val preferences = LocalPreferences.current
                LaunchedEffect(preferences) {
                    lifecycle.withStarted {
                        if (preferences.appKeepAlive) MqttForegroundService.start(this@MainActivity)
                    }
                }
                AppContent(app.hub, notification) { notification = null }
            }
        }
    }
}

@Composable
private fun AppContent(
    hub: AppHub,
    notification: Uri?,
    consumeNotification: () -> Unit,
) {
    val ready by hub.ready.collectAsStateWithLifecycle()
    val failure by hub.failure.collectAsStateWithLifecycle()
    val notices by hub.notices.collectAsStateWithLifecycle()
    val view = LocalView.current
    val keepOn = LocalPreferences.current.keepScreenOn
    DisposableEffect(view, keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
    if (!ready || failure != null) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
                val error = failure
                if (error != null) Text(error, color = MiuixTheme.colorScheme.error) else InfiniteProgressIndicator()
            }
        }
        return
    }
    if (notices.isNotEmpty()) {
        ActionDialog("本地数据升级", onDismiss = hub::dismissNotices, confirmText = "知道了") {
            Text(notices.joinToString("\n"), style = MiuixTheme.textStyles.body1)
        }
    }
    val nav = rememberNavController()
    var tab by rememberSaveable { mutableStateOf(Tab.BOARDS) }
    val destination by nav.currentBackStackEntryAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notification) {
        val link = notification ?: return@LaunchedEffect
        consumeNotification()
        when (link.authority) {
            NotificationLink.DASHBOARD.route, NotificationLink.DEVICES.route -> {
                tab = if (link.authority == NotificationLink.DEVICES.route) Tab.DEVICES else Tab.BOARDS
                if (nav.currentDestination?.route != "index") nav.navigate("index")
            }

            NotificationLink.ALERTS.route, NotificationLink.HISTORY.route -> {
                val pointId =
                    link.lastPathSegment?.takeIf { id ->
                        hub.config.value.points
                            .any { it.id == id }
                    }
                val route = if (pointId == null) "alerts" else "${link.authority}/${Uri.encode(pointId)}"
                nav.navigate(route) { launchSingleTop = true }
            }
        }
    }
    LaunchedEffect(destination) {
        val screen = destination?.destination ?: return@LaunchedEffect
        if (screen.hasRoute<DeviceEditor>() || screen.hasRoute<TileRoute>() || screen.hasRoute<RuleRoute>()) {
            snackbar.newestSnackbarData()?.dismiss()
        }
    }
    LaunchedEffect(hub) {
        hub.messages.collect { snackbar.showSnackbar(it, duration = SnackbarDuration.Short) }
    }
    val back: () -> Unit = { nav.navigateUp() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        NavHost(
            navController = nav,
            startDestination = "index",
            enterTransition = { slideInHorizontally(tween(300)) { direction * it } },
            exitTransition = { slideOutHorizontally(tween(300)) { -direction * it / 4 } + fadeOut(tween(300)) },
            popEnterTransition = { slideInHorizontally(tween(270)) { -direction * it / 4 } + fadeIn(tween(270)) },
            popExitTransition = { slideOutHorizontally(tween(270)) { direction * it } },
        ) {
            composable("index") { MainScaffold(nav, hub, snackbar, tab) { tab = it } }
            composable<DeviceEditor> { entry -> DeviceEditorPage(hub, entry.toRoute<DeviceEditor>(), back) }
            composable<TileRoute> { entry ->
                TileEditor(hub, entry.toRoute<TileRoute>(), back) {
                    tab = Tab.DEVICES
                    back()
                }
            }
            composable<RuleRoute> { entry -> RuleEditor(hub, entry.toRoute<RuleRoute>(), back) }
            composable("appearance") { Detail("主题设置", back) { AppearancePage() } }
            composable("about") { Detail("关于", back) { AboutPage(nav) } }
            composable("changelog") { ChangelogPage(onBack = back) }
            composable("video_stream") { VideoStreamPage(nav) }
            composable<TransferRoute> { entry ->
                TransferPage(hub, entry.toRoute<TransferRoute>().importing, onBack = back) {
                    tab = Tab.BOARDS
                    back()
                }
            }
            composable("alerts") { Detail("告警规则", back) { AlertsPage(hub, null) { nav.navigate(it) } } }
            composable("alerts/{id}") { entry ->
                Detail("数据点告警", back) { AlertsPage(hub, entry.arguments?.getString("id")) { nav.navigate(it) } }
            }
            composable("history/{id}") { entry ->
                Detail("历史记录", back) { HistoryPage(hub, requireNotNull(entry.arguments?.getString("id"))) }
            }
        }
        // NavHost owns gesture progress and cancellation. Only intercept completed backs when preview is off.
        BackHandler(
            enabled =
                !LocalAppearance.current.predictiveBack && nav.previousBackStackEntry != null &&
                    destination?.destination?.hasRoute<TransferRoute>() != true,
            onBack = back,
        )
        if (destination?.destination?.route != "index") {
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
        }
    }
}

@Composable
private fun Detail(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(topBar = { AppTopBar(title, onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 760.dp).fillMaxSize()) { content() }
        }
    }
}

// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (ThemePage.kt) — GPL-3.0
package compose.iot.ui.theme.page

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import compose.iot.AiotApp
import compose.iot.AppState
import compose.iot.core.alerts.alertsAllowed
import compose.iot.mqtt.MqttForegroundService
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.EntryIcon
import compose.iot.ui.design.SectionHeading
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.theme.ThemeMode
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Alarm
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.icon.extended.Theme

internal val modeLabels = listOf("跟随系统", "浅色", "深色")

@Composable
fun SettingsPage(
    navController: NavController,
    bottomSpace: Dp,
) {
    val context = LocalContext.current
    val prefs = (context.applicationContext as AiotApp).preferencesManager
    var alertsAllowed by remember(context) { mutableStateOf(context.alertsAllowed()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { alertsAllowed = context.alertsAllowed() }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            alertsAllowed = context.alertsAllowed()
        }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomSpace + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppearanceEntry { navController.navigate("appearance") }
        SettingsSection("告警与数据") {
            AppEntry(
                title = "告警规则",
                description = if (alertsAllowed) "阈值、低电量与离线提醒" else "通知已关闭，可在此管理规则与权限",
                icon = MiuixIcons.Alarm,
                onClick = { navController.navigate("alerts") },
            )
            AppEntry(
                title = "备份与分享",
                description = "导入配置、分享面板与扫码",
                icon = MiuixIcons.Share,
                onClick = { navController.navigate("transfer") },
            )
        }
        SettingsSection("运行与显示") {
            AppSwitchPreference(
                title = "后台监控",
                summary = "通过前台服务和常驻通知保持监控，系统省电策略仍可能中断连接。",
                checked = AppState.appKeepAlive.value,
                onCheckedChange = { enabled ->
                    AppState.appKeepAlive.value = enabled
                    prefs.appKeepAlive = enabled
                    if (enabled) {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        MqttForegroundService.start(context)
                    } else {
                        MqttForegroundService.stop(context)
                    }
                },
            )
            AppSwitchPreference(
                title = "保持屏幕常亮",
                summary = "仅在应用位于前台时生效",
                checked = AppState.keepScreenOn.value,
                onCheckedChange = { enabled ->
                    AppState.keepScreenOn.value = enabled
                    prefs.keepScreenOn = enabled
                },
            )
        }
        AppCard(Modifier.fillMaxWidth()) {
            AppArrowPreference(
                title = "关于与更新",
                startAction = { EntryIcon(MiuixIcons.Info) },
                onClick = { navController.navigate("about") },
            )
        }
    }
}

@Composable
private fun AppearanceEntry(onClick: () -> Unit) {
    val appearance = LocalAppearance.current
    val mode =
        when (appearance.mode) {
            ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) "跟随系统（深色）" else "跟随系统（浅色）"
            else -> modeLabels[appearance.mode.ordinal]
        }
    val accent = if (appearance.monet) accentName(appearance.hue) else "默认青绿"
    AppCard(Modifier.fillMaxWidth()) {
        AppEntry(
            title = "主题设置",
            description = "$mode · $accent",
            icon = MiuixIcons.Theme,
            onClick = onClick,
        )
    }
}

@Composable
internal fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(title)
        AppCard(Modifier.fillMaxWidth()) { content() }
    }
}

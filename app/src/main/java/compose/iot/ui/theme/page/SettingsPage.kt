// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (ThemePage.kt) — GPL-3.0
package compose.iot.ui.theme.page

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import compose.iot.BuildConfig
import compose.iot.core.alerts.alertsAllowed
import compose.iot.mqtt.MqttForegroundService
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.SectionHeading
import compose.iot.ui.theme.LocalAppearance
import compose.iot.ui.v2.TransferRoute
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
        AppCard(Modifier.fillMaxWidth()) {
            AppEntry("主题设置", MiuixIcons.Theme, modeLabels[LocalAppearance.current.mode.ordinal]) {
                navController.navigate("appearance")
            }
            AppEntry("告警规则", MiuixIcons.Alarm, if (alertsAllowed) null else "通知已关闭") {
                navController.navigate("alerts")
            }
            AppEntry("导入与导出", MiuixIcons.Share) { navController.navigate(TransferRoute(importing = false)) }
        }
        AppCard(Modifier.fillMaxWidth()) {
            AppSwitchPreference(
                title = "后台监控",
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
                checked = AppState.keepScreenOn.value,
                onCheckedChange = { enabled ->
                    AppState.keepScreenOn.value = enabled
                    prefs.keepScreenOn = enabled
                },
            )
        }
        AppCard(Modifier.fillMaxWidth()) {
            AppEntry("关于与更新", MiuixIcons.Info, "v${BuildConfig.VERSION_NAME}") { navController.navigate("about") }
        }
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

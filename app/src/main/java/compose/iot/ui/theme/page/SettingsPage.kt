// Adapted from Asphyxia-QAQ/Eclipse-Thermal-Android (ThemePage.kt) — GPL-3.0
package compose.iot.ui.theme.page

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import compose.iot.AiotApp
import compose.iot.AppState
import compose.iot.mqtt.MqttForegroundService
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.themeCardRadius
import compose.iot.ui.theme.LocalAppearance
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val modeLabels = listOf("跟随系统", "浅色", "深色")

@Composable
fun SettingsPage(
    navController: NavController,
    bottomSpace: Dp,
) {
    val context = LocalContext.current
    val prefs = (context.applicationContext as AiotApp).preferencesManager
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomSpace + 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppearanceEntry { navController.navigate("appearance") }
        SettingsSection("告警与数据") {
            AppArrowPreference(
                title = "告警规则",
                summary = "阈值、低电量与离线通知",
                startAction = { Icon(Icons.Default.Notifications, null, tint = MiuixTheme.colorScheme.primary) },
                onClick = { navController.navigate("alerts") },
            )
            AppArrowPreference(
                title = "备份与分享",
                summary = "导入配置、分享面板与扫码",
                startAction = { Icon(Icons.Default.Share, null, tint = MiuixTheme.colorScheme.primary) },
                onClick = { navController.navigate("transfer") },
            )
        }
        SettingsSection("运行与显示") {
            AppSwitchPreference(
                title = "保持屏幕常亮",
                summary = "仅在应用显示时生效，适合平板和监控大屏。",
                checked = AppState.keepScreenOn.value,
                onCheckedChange = { enabled ->
                    AppState.keepScreenOn.value = enabled
                    prefs.keepScreenOn = enabled
                },
            )
            AppSwitchPreference(
                title = "后台监控",
                summary = "使用前台服务和常驻通知。系统省电策略或后台时限仍可能暂停监控，告警需要通知权限。",
                checked = AppState.appKeepAlive.value,
                onCheckedChange = { enabled ->
                    AppState.appKeepAlive.value = enabled
                    prefs.appKeepAlive = enabled
                    if (enabled) {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        MqttForegroundService.start(context)
                    } else {
                        MqttForegroundService.stop(context)
                    }
                },
            )
        }
        AppCard(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
            AppArrowPreference(
                title = "关于与更新",
                startAction = { Icon(Icons.Default.Info, null, tint = MiuixTheme.colorScheme.primary) },
                onClick = { navController.navigate("about") },
            )
        }
    }
}

@Composable
private fun AppearanceEntry(onClick: () -> Unit) {
    val appearance = LocalAppearance.current
    val c = MaterialTheme.colorScheme
    val style = if (appearance.miuix) "MIUIX" else "MD3E"
    val monet = if (appearance.monet) "Monet 已开启" else "Monet 已关闭"
    val dock = if (appearance.floating) "悬浮底栏" else "固定底栏"
    val effect =
        when {
            appearance.glass -> "液态玻璃 · 背景模糊"
            appearance.blur -> "背景模糊"
            else -> "无模糊"
        }

    val summary = "$style · ${modeLabels[appearance.mode.ordinal]} · $monet\n$dock · $effect"
    val modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
    if (appearance.miuix) {
        AppCard(modifier = modifier) {
            AppArrowPreference(
                title = "主题设置",
                startAction = { ToolIcon(ToolGlyph.Theme) },
                summary = summary,
                onClick = onClick,
                insideMargin = PaddingValues(20.dp, 15.dp),
            )
        }
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(themeCardRadius),
            color = c.surfaceContainer,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Canvas(Modifier.size(40.dp)) {
                    drawCircle(c.primaryContainer)
                    val u = size.width / 40f
                    drawCircle(c.primary, u * 7, Offset(16 * u, 16 * u))
                    drawCircle(c.tertiary, u * 6, Offset(24 * u, 23 * u))
                    drawCircle(c.onPrimaryContainer, 2.5f * u, Offset(14 * u, 26 * u))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "主题设置",
                        style = MaterialTheme.typography.titleMedium,
                        color = c.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Icon(MiuixIcons.ChevronForward, null, Modifier.size(18.dp), tint = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.widthIn(max = 680.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsHeading(title)
        AppCard(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
internal fun SettingsHeading(title: String) {
    val mi = LocalAppearance.current.miuix
    Text(
        title,
        Modifier.padding(start = if (mi) 16.dp else 8.dp).semantics { heading() },
        color = if (mi) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.primary,
        style = if (mi) MiuixTheme.textStyles.body2 else MaterialTheme.typography.titleSmall,
        fontWeight = if (mi) FontWeight.Medium else FontWeight.SemiBold,
    )
}

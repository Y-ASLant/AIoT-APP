package compose.iot.ui.theme.page

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavController
import compose.iot.BuildConfig
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppEntry
import compose.iot.ui.design.SignalCard
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Recent
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@Composable
fun AboutPage(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var available by remember { mutableStateOf<Release?>(null) }

    fun checkForUpdate() {
        if (checking) return
        checking = true
        scope.launch {
            try {
                val release = latestRelease(BuildConfig.VERSION_NAME)
                available = release
                status = release?.version ?: "已是最新"
            } catch (_: UnknownHostException) {
                status = "网络不可用"
            } catch (_: SocketTimeoutException) {
                status = "连接超时"
            } catch (_: IOException) {
                status = "检查失败，请重试"
            } finally {
                checking = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SignalCard {
            Text("AIoT", style = MiuixTheme.textStyles.title1, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text("v${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}", style = MiuixTheme.textStyles.body2, color = Color.White.copy(.84f))
        }
        AppCard(Modifier.fillMaxWidth()) {
            AppEntry(
                title = "检查更新",
                icon = MiuixIcons.Update,
                value = if (checking) "检查中…" else status,
                enabled = !checking,
                onClick = ::checkForUpdate,
            )
            HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp))
            AppEntry("更新日志", MiuixIcons.Recent) { navController.navigate("changelog") }
        }
    }
    available?.let { release ->
        ActionDialog(
            title = "发现新版本",
            onDismiss = { available = null },
            confirmText = "前往下载",
            cancelText = "稍后",
            onConfirm = {
                available = null
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, release.page.toUri()))
                } catch (_: ActivityNotFoundException) {
                    status = "未找到浏览器"
                }
            },
        ) {
            Text("${BuildConfig.VERSION_NAME} → ${release.version}")
        }
    }
}

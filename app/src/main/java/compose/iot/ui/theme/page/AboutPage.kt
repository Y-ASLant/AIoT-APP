package compose.iot.ui.theme.page

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavController
import compose.iot.BuildConfig
import compose.iot.R
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.EntryIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Recent
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.net.URL
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun AboutPage(navController: NavController) {
    val context = LocalContext.current
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }

    val currentVersionCode = BuildConfig.VERSION_CODE
    val currentVersionName = BuildConfig.VERSION_NAME

    fun checkForUpdate() {
        if (isCheckingUpdate) return
        if (!isNetworkAvailable(context)) {
            updateMessage = "网络连接不可用，请检查网络设置"
            return
        }

        isCheckingUpdate = true
        coroutineScope.launch {
            try {
                Timber.d("开始检查更新，当前版本: $currentVersionName")
                val result = checkForUpdates(currentVersionName, currentVersionCode)
                if (result == null) {
                    Timber.d("没有发现新版本")
                    updateMessage = "已是最新版本"
                } else {
                    Timber.d("发现新版本: ${result.versionName}")
                    updateInfo = result
                }
            } catch (e: Exception) {
                Timber.e(e, "检查更新失败")
                updateMessage = "检查更新失败: ${e.message ?: "未知错误"}"
            } finally {
                isCheckingUpdate = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val colors = MiuixTheme.colorScheme
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.fluentiot24regular),
                    contentDescription = null,
                    modifier = Modifier.size(76.dp).squircleSurface(colors.primary, 22.dp).padding(14.dp),
                    tint = colors.onPrimary,
                )
                Text("AIoT", modifier = Modifier.padding(top = 6.dp), style = MiuixTheme.textStyles.title1)
                Text(
                    text = "版本 $currentVersionName ($currentVersionCode)",
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            AppCard(modifier = Modifier.fillMaxWidth()) {
                AppArrowPreference(
                    title = "更新日志",
                    startAction = { EntryIcon(MiuixIcons.Recent) },
                    onClick = { navController.navigate("changelog") },
                )
            }
            AppButton(
                onClick = ::checkForUpdate,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                enabled = !isCheckingUpdate,
            ) {
                if (isCheckingUpdate) {
                    CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (isCheckingUpdate) "正在检查…" else "检查更新")
            }
            Text(
                "连接 MQTT 与 Home Assistant，在一个面板中查看数据、控制设备。",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
        SnackbarHost(state = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }

    updateInfo?.let { update ->
        ActionDialog(
            title = "发现新版本",
            onDismiss = { updateInfo = null },
            confirmText = "立即更新",
            onConfirm = {
                val intent = Intent(Intent.ACTION_VIEW, "https://aslant-api.cn/d/YASLant/apk/release/latest.apk".toUri())
                context.startActivity(intent)
                updateInfo = null
            },
            cancelText = "稍后再说",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "最新版本：${update.versionName} (${update.versionCode})",
                    style = MiuixTheme.textStyles.headline2,
                    color = MiuixTheme.colorScheme.primary,
                )
                Text(
                    text = "当前版本：$currentVersionName ($currentVersionCode)",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = "安装包大小：${update.apkSize}",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            val changes =
                remember(update.description) {
                    update.description
                        .lineSequence()
                        .filter { it.isNotBlank() }
                        .map { line -> line.trimStart { it.isDigit() || it == '.' || it == ' ' } }
                        .toList()
                }
            if (changes.isNotEmpty()) {
                HorizontalDivider()
                Text("更新内容", style = MiuixTheme.textStyles.headline2)
                ReleaseNotes(changes)
            }
        }
    }
    if (updateMessage.isNotEmpty()) {
        LaunchedEffect(updateMessage) {
            snackbarHostState.showSnackbar(updateMessage, duration = SnackbarDuration.Short)
            updateMessage = ""
        }
    }
}

private data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val description: String,
    val apkSize: String,
)

private suspend fun checkForUpdates(
    currentVersion: String,
    currentVersionCode: Int,
): UpdateInfo? =
    withContext(Dispatchers.IO) {
        Timber.d("进入checkForUpdates函数，当前版本: $currentVersion, 版本号: $currentVersionCode")
        return@withContext try {
            // 实际API调用
            val url = URL("https://aslant.top/version.json")
            Timber.d("请求URL: $url")

            val connection = url.openConnection()
            connection.connectTimeout = 5000
            connection.readTimeout = 5000

            val inputStream = connection.getInputStream()
            val response = inputStream.bufferedReader().use { it.readText() }
            Timber.d("API响应: $response")

            val jsonObject = JSONObject(response)
            val latestVersion = jsonObject.getString("versionName")
            val versionCode = jsonObject.getInt("versionCode")
            val description = jsonObject.getString("description")
            val downloadUrl = jsonObject.getString("downloadUrl")

            // 获取APK文件大小
            val apkSize =
                try {
                    val apkUrl = URL(downloadUrl)
                    val apkConnection = apkUrl.openConnection()
                    apkConnection.connectTimeout = 5000
                    apkConnection.readTimeout = 5000
                    apkConnection.setRequestProperty("Accept-Encoding", "identity")
                    apkConnection.connect()

                    val contentLength = apkConnection.contentLength
                    if (contentLength > 0) {
                        formatFileSize(contentLength.toLong())
                    } else {
                        "未知"
                    }
                } catch (e: Exception) {
                    Timber.e(e, "获取APK大小失败")
                    "未知"
                }

            Timber.d(
                "解析结果 - 最新版本: $latestVersion, 当前版本: $currentVersion, 最新版本号: $versionCode, 当前版本号: $currentVersionCode, APK大小: $apkSize",
            )

            // 比较版本号和版本Code
            val isNewer = isNewerVersion(currentVersion, latestVersion) || versionCode > currentVersionCode
            Timber.d("版本比较结果: $isNewer")

            if (isNewer) {
                UpdateInfo(latestVersion, versionCode, description, apkSize)
            } else {
                null
            }
        } catch (e: Exception) {
            Timber.e(e, "检查更新出错")
            throw e
        }
    }

private fun isNewerVersion(
    currentVersion: String,
    latestVersion: String,
): Boolean {
    val current = currentVersion.split(".").mapNotNull { it.toIntOrNull() }
    val latest = latestVersion.split(".").mapNotNull { it.toIntOrNull() }

    for (i in 0 until minOf(current.size, latest.size)) {
        if (latest[i] > current[i]) return true
        if (latest[i] < current[i]) return false
    }

    return latest.size > current.size
}

private fun isNetworkAvailable(context: Context): Boolean {
    val connectivityManager = context.getSystemService(ConnectivityManager::class.java) ?: return false

    val network = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false

    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@SuppressLint("DefaultLocale")
private fun formatFileSize(size: Long): String {
    if (size <= 0) return "0B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt()
    return String.format("%.2f %s", size / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}

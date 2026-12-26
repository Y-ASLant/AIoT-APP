package compose.iot.ui.theme.page

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import androidx.navigation.NavController
import compose.iot.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.net.URL
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun AboutPage(navController: NavController) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }

    val packageInfo =
        remember {
            try {
                context.packageManager.getPackageInfo(context.packageName, 0)
            } catch (_: Exception) {
                null
            }
        }

    val versionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
    val currentVersionCode = versionCode?.toInt() ?: 0
    val currentVersionName = packageInfo?.versionName ?: "0.0.0"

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
            modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("AIOT Compose", style = MaterialTheme.typography.headlineSmall)
                    Text("物联网数据监控平台", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "版本 $currentVersionName (${versionCode ?: "-"}) · © ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)} ASLant",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = ::checkForUpdate,
                            enabled = !isCheckingUpdate,
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
                                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            }
                            Text(if (isCheckingUpdate) "正在检查…" else "检查更新")
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { navController.navigate("changelog") }) {
                            Text("更新日志")
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("关于此工具", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "使用 Kotlin、Jetpack Compose 和 Material 3 开发。支持 MQTT 与 Home Assistant，可自定义传感器和执行器卡片，查看实时数据和历史记录。",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        AboutLink(R.drawable.upload, "云盘", "https://aslant.top/Cloud/OneDrive/?login=ASLant")
                        AboutLink(R.drawable.data, "主页", "https://aslant.top")
                        AboutLink(R.drawable.download, "下载", "https://aslant.top/Cloud/")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("应用作者", style = MaterialTheme.typography.titleMedium)
                    Text("作者：ASLant\n专业：物联网工程技术\n学校：山东工程职业技术大学", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }

    updateInfo?.let { update ->
        AlertDialog(
            onDismissRequest = { updateInfo = null },
            icon = {
                Icon(
                    painter = painterResource(id = R.drawable.download),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = {
                Text(
                    text = "发现新版本",
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    // 版本信息行
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "当前版本",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "$currentVersionName ($currentVersionCode)",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "最新版本",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${update.versionName} (${update.versionCode})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 安装包大小
                    Text(
                        text = "安装包大小: ${update.apkSize}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    // 更新内容标题
                    Text(
                        text = "更新内容",
                        style = MaterialTheme.typography.titleSmall,
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // 更新内容列表
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                    ) {
                        val lines = remember(update) { update.description.split("\n").filter { it.isNotBlank() } }

                        lines.forEachIndexed { index, line ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                Text(
                                    text = line.trimStart { it.isDigit() || it == '.' || it == ' ' },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            if (index < lines.lastIndex) {
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val intent =
                            Intent(Intent.ACTION_VIEW, "https://aslant-api.cn/d/YASLant/apk/release/latest.apk".toUri())
                        context.startActivity(intent)
                        updateInfo = null
                    },
                ) {
                    Text("立即更新")
                }
            },
            dismissButton = {
                TextButton(onClick = { updateInfo = null }) {
                    Text("稍后再说")
                }
            },
        )
    }

    // 无更新或出错提示
    if (updateMessage.isNotEmpty()) {
        LaunchedEffect(updateMessage) {
            snackbarHostState.showSnackbar(updateMessage, duration = SnackbarDuration.Short)
            updateMessage = ""
        }
    }
}

@Composable
private fun AboutLink(
    icon: Int,
    label: String,
    url: String,
) {
    val context = LocalContext.current
    TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label)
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

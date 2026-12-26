package compose.iot.ui.theme.page.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import compose.iot.AiotApp
import compose.iot.ui.components.ConnectionStatusCard
import compose.iot.ui.components.ConnectionSwitchCard
import compose.iot.ui.components.ConnectionTopBar
import compose.iot.ui.components.CredentialField
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.*
import okio.ByteString
import org.json.JSONObject
import timber.log.Timber
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

private sealed interface VideoState {
    data object Idle : VideoState

    data object Testing : VideoState

    data object Ready : VideoState

    data object Streaming : VideoState

    data object Stopped : VideoState

    data class Failed(
        val message: String,
    ) : VideoState
}

@Composable
fun VideoStreamPage(navController: NavController) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val formScrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val settings = (context.applicationContext as AiotApp).video
    val saved = remember { settings.config.value }
    var serverUrl by remember { mutableStateOf(saved.host) }
    var isSecure by remember { mutableStateOf(saved.secure) }
    var username by remember { mutableStateOf(saved.username) }
    val password = remember { TextFieldState(saved.password) }
    var port by remember { mutableStateOf(saved.port) }
    var path by remember { mutableStateOf(saved.path) }

    // 测试结果仅对当前配置有效。
    var state by remember(serverUrl, port, path, isSecure, username, password.text) {
        mutableStateOf<VideoState>(VideoState.Idle)
    }
    val isTestingConnection = state == VideoState.Testing
    val isStreamingActive = state == VideoState.Streaming
    val config =
        remember(serverUrl, port, path, isSecure, username, password.text) {
            VideoConfig(serverUrl.trim(), port, path, isSecure, username, password.text.toString())
        }
    val request =
        remember(config) {
            try {
                config.request()
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    fun testConnection() {
        focusManager.clearFocus()
        if (request == null) {
            state = VideoState.Failed("请检查服务器地址、端口和路径")
            return
        }
        state = VideoState.Testing
        scope.launch {
            state =
                if (WebSocketClient.testConnection(request)) {
                    VideoState.Ready
                } else {
                    VideoState.Failed("请检查网络、证书或登录凭据")
                }
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            ConnectionTopBar(if (isStreamingActive) "视频流" else "视频流配置", navController)
        },
    ) { padding ->
        val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        if (isStreamingActive && request != null) {
            AppCard(modifier = contentModifier.padding(16.dp)) {
                VideoStreamView(
                    request = request,
                    onClose = { state = VideoState.Stopped },
                    onError = { state = VideoState.Failed(it) },
                )
            }
        } else {
            Column(
                modifier = contentModifier.verticalScroll(formScrollState).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SmallTitle(
                    text = "网络连接",
                    modifier = Modifier.semantics { heading() },
                    insideMargin = PaddingValues(horizontal = 4.dp),
                )
                ConnectionSwitchCard(
                    title = "WebSocket 安全连接",
                    description = if (isSecure) "使用 WSS 加密传输" else "WS 明文传输可能暴露画面及登录凭据",
                    checked = isSecure,
                    enabled = !isTestingConnection,
                    onCheckedChange = { isSecure = it },
                )
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = "服务器地址 / IP",
                            leadingIcon = { Icon(Icons.Rounded.Home, null, Modifier.padding(start = 16.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isTestingConnection,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        AppTextField(
                            value = port,
                            onValueChange = { port = it },
                            label = "端口",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isTestingConnection,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        )
                        AppTextField(
                            value = path,
                            onValueChange = { path = it },
                            label = "请求路径（可选）",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isTestingConnection,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        Text(
                            "例如：地址 example.com，端口 8080，路径 /stream。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                SmallTitle(
                    text = "身份验证",
                    modifier = Modifier.semantics { heading() },
                    insideMargin = PaddingValues(horizontal = 4.dp),
                )
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "用户名（可选）",
                            leadingIcon = { Icon(Icons.Rounded.Person, null, Modifier.padding(start = 16.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isTestingConnection,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        CredentialField(state = password, label = "密码（可选）", enabled = !isTestingConnection)
                    }
                }
                AppCard(Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = "WebSocket 地址预览",
                        summary = if (request == null) "地址无效" else config.url.substringBefore('?'),
                    )
                }

                when (val status = state) {
                    VideoState.Testing -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    VideoState.Ready, is VideoState.Failed -> {
                        val success = status == VideoState.Ready
                        ConnectionStatusCard(
                            connected = success,
                            icon = if (success) Icons.Default.CheckCircle else Icons.Default.Warning,
                            title = if (success) "连接成功" else "连接失败",
                            description = if (status is VideoState.Failed) status.message else "",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    VideoState.Stopped -> {
                        Text(
                            "用户已断开连接",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }

                    VideoState.Idle, VideoState.Streaming -> {}
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppButton(
                        onClick = ::testConnection,
                        modifier = Modifier.weight(1f),
                        enabled = !isTestingConnection,
                    ) {
                        Text(if (isTestingConnection) "正在测试…" else "测试连接", textAlign = TextAlign.Center)
                    }

                    if (state == VideoState.Ready) {
                        AppButton(
                            onClick = {
                                focusManager.clearFocus()
                                state = VideoState.Streaming
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("开始接收", textAlign = TextAlign.Center)
                        }
                    }
                }
                AppButton(
                    onClick = {
                        focusManager.clearFocus()
                        scope.launch {
                            try {
                                settings.save(config)
                                navController.navigateUp()
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                state = VideoState.Failed("无法安全保存视频配置")
                            }
                        }
                    },
                    enabled = !isTestingConnection && request != null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text("保存配置")
                }
            }
        }
    }
}

@Composable
fun VideoTile(modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as AiotApp
    val config by app.video.config.collectAsStateWithLifecycle()
    var playing by remember(config) { mutableStateOf(false) }
    var message by remember(config) { mutableStateOf("") }
    val request = remember(config) { runCatching { config.request() }.getOrNull() }

    Box(modifier, contentAlignment = Alignment.Center) {
        if (playing && request != null) {
            VideoStreamView(
                request = request,
                onClose = {
                    playing = false
                    message = "用户已断开连接"
                },
                onError = {
                    playing = false
                    message = it
                },
            )
        } else {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (request == null) {
                    Text("请先在「工具 → 视频流」保存配置", textAlign = TextAlign.Center, style = MiuixTheme.textStyles.body2)
                } else {
                    if (message.isNotEmpty()) Text(message, textAlign = TextAlign.Center, style = MiuixTheme.textStyles.body2)
                    AppButton(onClick = { playing = true }, colors = ButtonDefaults.buttonColorsPrimary()) {
                        Text(if (config.secure) "播放本机视频" else "播放本机视频（明文 WS）", textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoStreamView(
    request: Request,
    onClose: () -> Unit,
    onError: (String) -> Unit,
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastMessage by remember { mutableStateOf("") }
    var messageCount by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf("") }

    var webSocket by remember { mutableStateOf<WebSocket?>(null) }
    val report by rememberUpdatedState(onError)
    DisposableEffect(request) {
        val listener =
            object : WebSocketListener() {
                override fun onOpen(
                    webSocket: WebSocket,
                    response: Response,
                ) {
                    Timber.d("WebSocket连接已打开")
                    // 连接建立后可发送一个初始消息来请求数据流开始
                    webSocket.send("start")
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    text: String,
                ) {
                    messageCount++
                    lastMessage = if (text.length > 100) text.substring(0, 100) + "..." else text

                    try {
                        val frame = decodeTextFrame(text)
                        if (frame != null) {
                            bitmap = frame
                        } else {
                            errorMessage = "接收到文本消息，但无法解析为图像"
                        }
                    } catch (e: Exception) {
                        errorMessage = "无法解析图像"
                    }
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    bytes: ByteString,
                ) {
                    messageCount++
                    Timber.d("收到二进制消息[$messageCount]: ${bytes.size}字节")

                    try {
                        // 直接尝试解析为图像
                        val imageBytes = bytes.toByteArray()
                        val decodedBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        if (decodedBitmap != null) {
                            bitmap = decodedBitmap
                        } else {
                            // 如果直接解析失败，查看是否为JPEG/PNG格式的二进制数据
                            if (isJPEG(imageBytes) || isPNG(imageBytes)) {
                                errorMessage = "收到图像格式数据但解码失败，可能是格式不支持"
                                Timber.w(errorMessage)
                            } else {
                                errorMessage = "收到二进制数据，但不是支持的图像格式"
                                Timber.w(errorMessage)
                            }
                        }
                    } catch (e: Exception) {
                        errorMessage = "二进制数据解析异常: ${e.message}"
                        Timber.e(e, "解析二进制图像数据失败")
                    }
                }

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?,
                ) {
                    report("视频连接失败，请检查网络和身份验证")
                }

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    if (code != 1000) report("视频连接已关闭（$code）")
                }
            }

        webSocket = WebSocketClient.client.newWebSocket(request, listener)

        // 组件销毁时关闭WebSocket
        onDispose {
            Timber.d("关闭WebSocket连接")
            webSocket?.close(1000, "用户离开页面")
            webSocket = null
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val frame = bitmap
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                webSocket?.send("request_test_frame")
                Timber.d("已发送测试帧请求")
            }) {
                Icon(Icons.Default.Refresh, contentDescription = "请求测试帧", tint = MiuixTheme.colorScheme.primary)
            }
            Text(
                text = if (frame == null) "已接收 $messageCount 条消息" else "已接收 $messageCount 帧画面",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.body2,
                textAlign = TextAlign.Center,
            )
            IconButton(onClick = {
                webSocket?.close(1000, "用户手动关闭")
                webSocket = null
                onClose()
            }) {
                Icon(Icons.Default.Close, contentDescription = "关闭视频流", tint = MiuixTheme.colorScheme.error)
            }
        }

        if (frame != null) {
            Image(
                bitmap = frame.asImageBitmap(),
                contentDescription = "视频流",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text("等待视频流数据…", style = MiuixTheme.textStyles.body1, textAlign = TextAlign.Center)
                if (lastMessage.isNotEmpty()) {
                    Text(
                        "最后消息：$lastMessage",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (errorMessage.isNotEmpty()) {
                    Text(
                        text = "错误：$errorMessage",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun decodeTextFrame(text: String): Bitmap? {
    if (text.startsWith("data:image")) {
        decodeBase64Image(text.substringAfter(','))?.let { return it }
    }

    if (text.startsWith("{")) {
        val image = JSONObject(text).optString("image")
        return if (image.isEmpty()) null else decodeBase64Image(image.substringAfter(','))
    }
    return decodeBase64Image(text)
}

private fun decodeBase64Image(encoded: String): Bitmap? {
    val bytes = Base64.decode(encoded, Base64.DEFAULT)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

// 检查字节数组是否为JPEG格式
private fun isJPEG(bytes: ByteArray): Boolean = bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

// 检查字节数组是否为PNG格式
private fun isPNG(bytes: ByteArray): Boolean {
    return bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() &&
        bytes[1].toInt() == 0x50 && // P
        bytes[2].toInt() == 0x4E && // N
        bytes[3].toInt() == 0x47 && // G
        bytes[4].toInt() == 0x0D && // CR
        bytes[5].toInt() == 0x0A && // LF
        bytes[6].toInt() == 0x1A && // Ctrl+Z
        bytes[7].toInt() == 0x0A // LF
}

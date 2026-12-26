package compose.iot.ui.theme.page.video

import android.content.Context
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
import androidx.compose.material3.*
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
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import compose.iot.ui.components.ConnectionStatusCard
import compose.iot.ui.components.ConnectionSwitchCard
import compose.iot.ui.components.ConnectionTopBar
import compose.iot.ui.components.CredentialField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okio.ByteString
import timber.log.Timber
import java.util.concurrent.TimeUnit

private sealed interface VideoState {
    data object Idle : VideoState
    data object Testing : VideoState
    data object Ready : VideoState
    data object Streaming : VideoState
    data class Failed(val message: String) : VideoState
}

@Composable
fun VideoStreamPage(navController: NavController) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val formScrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val sharedPreferences =
        remember {
            context.getSharedPreferences("video_stream_prefs", Context.MODE_PRIVATE)
        }

    var serverUrl by remember { mutableStateOf(sharedPreferences.getString("server_url", "") ?: "") }
    var isSecure by remember { mutableStateOf(sharedPreferences.getBoolean("is_secure", false)) }
    var username by remember { mutableStateOf(sharedPreferences.getString("username", "") ?: "") }
    val password = remember { TextFieldState(sharedPreferences.getString("password", "").orEmpty()) }
    var port by remember { mutableStateOf(sharedPreferences.getString("port", "8080") ?: "8080") }
    var path by remember { mutableStateOf(sharedPreferences.getString("path", "/video") ?: "/video") }

    // 测试结果仅对当前配置有效。
    var state by remember(serverUrl, port, path, isSecure, username, password.text) {
        mutableStateOf<VideoState>(VideoState.Idle)
    }
    val isTestingConnection = state == VideoState.Testing
    val isStreamingActive = state == VideoState.Streaming
    val fullWebSocketUrl =
        remember(serverUrl, port, path, isSecure) {
            buildString {
                append(if (isSecure) "wss://" else "ws://")
                append(serverUrl)
                if (port.isNotEmpty()) append(":").append(port)
                if (path.isNotEmpty() && !path.startsWith("/")) append("/")
                append(path)
            }
        }

    fun testConnection() {
        focusManager.clearFocus()
        if (serverUrl.isEmpty() || port.isEmpty()) {
            state = VideoState.Failed("服务器地址和端口不能为空")
            return
        }
        state = VideoState.Testing
        scope.launch {
            val (success, message) = withContext(Dispatchers.IO) { WebSocketClient.testConnection(fullWebSocketUrl) }
            state = if (success) VideoState.Ready else VideoState.Failed(message)
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            ConnectionTopBar(if (isStreamingActive) "视频流" else "视频流配置", navController)
        },
    ) { padding ->
        val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        if (isStreamingActive) {
            Box(modifier = contentModifier.padding(16.dp)) {
                VideoStreamView(
                    websocketUrl = fullWebSocketUrl,
                    onError = { state = VideoState.Failed(it) },
                )
            }
        } else {
            Column(
                modifier = contentModifier.verticalScroll(formScrollState).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "网络连接",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    ConnectionSwitchCard(
                        title = "WebSocket 安全连接",
                        description = if (isSecure) "使用 WSS 加密传输" else "使用 WS 明文传输",
                        checked = isSecure,
                        enabled = !isTestingConnection,
                        onCheckedChange = { isSecure = it },
                    )
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("服务器地址 / IP") },
                        placeholder = { Text("example.com") },
                        leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isTestingConnection,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("端口") },
                        placeholder = { Text("8080") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isTestingConnection,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        label = { Text("请求路径（可选）") },
                        placeholder = { Text("/stream") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isTestingConnection,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "身份验证",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("用户名（可选）") },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isTestingConnection,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    CredentialField(state = password, label = "密码（可选）", enabled = !isTestingConnection)
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("WebSocket 地址预览", style = MaterialTheme.typography.titleMedium)
                        Text(fullWebSocketUrl, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                when (val status = state) {
                    VideoState.Testing -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
                    VideoState.Idle, VideoState.Streaming -> Unit
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = ::testConnection,
                        modifier = Modifier.weight(1f),
                        enabled = !isTestingConnection,
                    ) {
                        Text(if (isTestingConnection) "正在测试…" else "测试连接")
                    }

                    if (state == VideoState.Ready) {
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                state = VideoState.Streaming
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("开始接收")
                        }
                    } else {
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                sharedPreferences.edit {
                                    putString("server_url", serverUrl)
                                    putBoolean("is_secure", isSecure)
                                    putString("username", username)
                                    putString("password", password.text.toString())
                                    putString("port", port)
                                    putString("path", path)
                                }
                                navController.navigateUp()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("保存配置")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoStreamView(
    websocketUrl: String,
    onError: (String) -> Unit,
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastMessage by remember { mutableStateOf("") }
    var messageCount by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf("") }

    val webSocketClient =
        remember {
            OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build()
        }
    var webSocket by remember { mutableStateOf<WebSocket?>(null) }

    // 在组件挂载时连接WebSocket
    DisposableEffect(websocketUrl) {
        val request =
            Request.Builder()
                .url(websocketUrl)
                .build()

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
                    Timber.d("收到文本消息[$messageCount]: $lastMessage")

                    try {
                        val frame = decodeTextFrame(text)
                        if (frame != null) {
                            bitmap = frame
                        } else {
                            errorMessage = "接收到文本消息，但无法解析为图像：$lastMessage"
                            Timber.w(errorMessage)
                        }
                    } catch (e: Exception) {
                        errorMessage = "图像解析异常: ${e.message}"
                        Timber.e(e, "解析图像数据失败")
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
                    Timber.e(t, "WebSocket连接失败")
                    errorMessage = "连接失败: ${t.message}"
                    onError(t.message ?: "连接失败")
                }

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    Timber.d("WebSocket连接已关闭: code=$code, reason=$reason")
                }
            }

        webSocket = webSocketClient.newWebSocket(request, listener)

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
                Icon(Icons.Default.Refresh, contentDescription = "请求测试帧")
            }
            Text(
                text = if (frame == null) "已接收 $messageCount 条消息" else "已接收 $messageCount 帧画面",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            IconButton(onClick = {
                webSocket?.close(1000, "用户手动关闭")
                webSocket = null
                onError("用户已断开连接")
            }) {
                Icon(Icons.Default.Close, contentDescription = "关闭视频流")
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
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text("等待视频流数据…", style = MaterialTheme.typography.bodyLarge)
                if (lastMessage.isNotEmpty()) {
                    Text("最后消息: $lastMessage", style = MaterialTheme.typography.bodyMedium)
                }
                if (errorMessage.isNotEmpty()) {
                    Text(
                        text = "错误: $errorMessage",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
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

    if (text.startsWith("{") && text.contains("\"image\"")) {
        try {
            val prefix = "\"image\":\""
            val encoded = text.substring(text.indexOf(prefix) + prefix.length, text.lastIndexOf('"'))
            decodeBase64Image(encoded)?.let { return it }
        } catch (e: Exception) {
            Timber.e(e, "JSON格式解析失败")
        }
    }

    return try {
        decodeBase64Image(text)
    } catch (e: Exception) {
        Timber.e(e, "纯Base64解析失败")
        null
    }
}

private fun decodeBase64Image(encoded: String): Bitmap? {
    val bytes = Base64.decode(encoded, Base64.DEFAULT)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

// 检查字节数组是否为JPEG格式
private fun isJPEG(bytes: ByteArray): Boolean {
    return bytes.size >= 2 && bytes[0].toInt() == 0xFF && bytes[1].toInt() == 0xD8
}

// 检查字节数组是否为PNG格式
private fun isPNG(bytes: ByteArray): Boolean {
    return bytes.size >= 8 &&
        bytes[0].toInt() == 0x89 &&
        bytes[1].toInt() == 0x50 && // P
        bytes[2].toInt() == 0x4E && // N
        bytes[3].toInt() == 0x47 && // G
        bytes[4].toInt() == 0x0D && // CR
        bytes[5].toInt() == 0x0A && // LF
        bytes[6].toInt() == 0x1A && // Ctrl+Z
        bytes[7].toInt() == 0x0A // LF
}

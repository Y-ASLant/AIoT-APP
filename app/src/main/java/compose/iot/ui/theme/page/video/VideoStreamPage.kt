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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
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
import compose.iot.ui.components.ConnectionTopBar
import compose.iot.ui.components.CredentialField
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import compose.iot.ui.design.AppSwitchPreference
import compose.iot.ui.design.AppTextField
import compose.iot.ui.design.SectionHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

private sealed interface VideoState {
    data object Idle : VideoState

    data object Testing : VideoState

    data object Ready : VideoState

    data object Streaming : VideoState

    data object Stopped : VideoState

    data object Saving : VideoState

    data class Failed(
        val message: String,
    ) : VideoState
}

private fun VideoConfig.requestOrNull(): Request? =
    try {
        request()
    } catch (_: IllegalArgumentException) {
        null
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

    // Keep credentials out of the saved-state bundle. Editing the connection invalidates its test.
    val config =
        remember(serverUrl, port, path, isSecure, username, password.text) {
            VideoConfig(serverUrl.trim(), port, path, isSecure, username, password.text.toString())
        }
    val request = remember(config) { config.requestOrNull() }
    var state by remember(config) { mutableStateOf<VideoState>(VideoState.Idle) }
    val busy = state == VideoState.Testing || state == VideoState.Saving
    val canPlay = state == VideoState.Ready || state == VideoState.Stopped

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { ConnectionTopBar("视频流", navController) },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        if (state == VideoState.Streaming && request != null) {
            AppCard(modifier = content.padding(16.dp)) {
                VideoStreamView(
                    request = request,
                    onClose = { state = VideoState.Stopped },
                    onError = { state = VideoState.Failed(it) },
                )
            }
            return@Scaffold
        }
        Box(content, contentAlignment = Alignment.TopCenter) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .verticalScroll(formScrollState)
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionHeading("WebSocket 连接")
                AppCard(Modifier.fillMaxWidth()) {
                    AppSwitchPreference(
                        title = "加密连接（WSS）",
                        summary = if (isSecure) null else "明文 WS 可能暴露画面和登录凭据",
                        checked = isSecure,
                        enabled = !busy,
                        onCheckedChange = { isSecure = it },
                    )
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = "域名或 IP",
                            leadingIcon = { Icon(MiuixIcons.Link, null, Modifier.padding(start = 16.dp).size(22.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        AppTextField(
                            value = port,
                            onValueChange = { port = it },
                            label = "端口",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        )
                        AppTextField(
                            value = path,
                            onValueChange = { path = it },
                            label = "请求路径（可选）",
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        if (request != null) {
                            Text(
                                config.url.substringBefore('?').substringBefore('#'),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        } else if (serverUrl.isNotBlank()) {
                            Text(
                                if (port.toIntOrNull() !in 1..65535) "端口应为 1–65535" else "请检查地址和路径，域名无需填写协议或端口",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.error,
                            )
                        }
                    }
                }
                SectionHeading("身份验证（可选）")
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "用户名",
                            leadingIcon = { Icon(MiuixIcons.ContactsCircle, null, Modifier.padding(start = 16.dp).size(22.dp)) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        CredentialField(state = password, label = "密码", enabled = !busy)
                    }
                }
                when (val status = state) {
                    VideoState.Testing, VideoState.Saving -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    VideoState.Ready, is VideoState.Failed -> {
                        val success = status == VideoState.Ready
                        ConnectionStatusCard(
                            connected = success,
                            icon = if (success) MiuixIcons.Ok else MiuixIcons.Info,
                            title = if (status is VideoState.Failed) status.message else "连接测试通过",
                            description = "",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    VideoState.Stopped -> {
                        Text(
                            "已停止播放",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }

                    VideoState.Idle, VideoState.Streaming -> {}
                }
                if (canPlay) {
                    AppButton(
                        onClick = {
                            focusManager.clearFocus()
                            state = VideoState.Streaming
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Icon(MiuixIcons.Play, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (state == VideoState.Stopped) "重新播放" else "播放视频")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppButton(
                        onClick = {
                            if (request != null) {
                                focusManager.clearFocus()
                                state = VideoState.Testing
                                scope.launch {
                                    state =
                                        if (WebSocketClient.testConnection(request)) {
                                            VideoState.Ready
                                        } else {
                                            VideoState.Failed("连接失败，请检查网络、证书或凭据")
                                        }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !busy && request != null,
                    ) {
                        Text(if (state == VideoState.Testing) "测试中…" else "测试连接", textAlign = TextAlign.Center)
                    }
                    AppButton(
                        onClick = {
                            focusManager.clearFocus()
                            state = VideoState.Saving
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
                        enabled = !busy && request != null,
                        modifier = Modifier.weight(1f),
                        colors = if (canPlay) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text(if (state == VideoState.Saving) "保存中…" else "保存配置", textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
fun VideoTile(
    onConfigure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as AiotApp
    val config by app.video.config.collectAsStateWithLifecycle()
    var playing by remember(config) { mutableStateOf(false) }
    var message by remember(config) { mutableStateOf("") }
    val request = remember(config) { config.requestOrNull() }

    Box(modifier, contentAlignment = Alignment.Center) {
        if (playing && request != null) {
            VideoStreamView(
                request = request,
                onClose = {
                    playing = false
                    message = "已停止播放"
                },
                onError = {
                    playing = false
                    message = it
                },
            )
        } else {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (request == null) {
                    AppButton(onClick = onConfigure) {
                        Icon(MiuixIcons.ScreenMirroring, null, Modifier.size(20.dp), tint = MiuixTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("配置视频流", textAlign = TextAlign.Center)
                    }
                } else {
                    if (message.isNotEmpty()) Text(message, textAlign = TextAlign.Center, style = MiuixTheme.textStyles.body2)
                    AppButton(onClick = { playing = true }, colors = ButtonDefaults.buttonColorsPrimary()) {
                        Icon(MiuixIcons.Play, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (config.secure) "播放视频" else "播放视频（明文 WS）", textAlign = TextAlign.Center)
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
    var bitmap by remember(request) { mutableStateOf<Bitmap?>(null) }
    var messageCount by remember(request) { mutableIntStateOf(0) }
    var frameCount by remember(request) { mutableIntStateOf(0) }
    var errorMessage by remember(request) { mutableStateOf("") }
    var socket by remember(request) { mutableStateOf<WebSocket?>(null) }
    val scope = rememberCoroutineScope()
    val report by rememberUpdatedState(onError)
    val stopped by rememberUpdatedState(onClose)
    DisposableEffect(request) {
        val listener =
            object : WebSocketListener() {
                override fun onOpen(
                    webSocket: WebSocket,
                    response: Response,
                ) {
                    webSocket.send("start")
                }

                private fun receive(
                    frame: Bitmap?,
                    error: String,
                ) {
                    messageCount++
                    if (frame != null) {
                        bitmap = frame
                        frameCount++
                        errorMessage = ""
                    } else {
                        errorMessage = error
                    }
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    text: String,
                ) {
                    val frame =
                        try {
                            decodeTextFrame(text)
                        } catch (_: JSONException) {
                            null
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                    receive(frame, if (frame == null) "文本消息无法解码（${text.length} 字符）" else "")
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    bytes: ByteString,
                ) {
                    val data = bytes.toByteArray()
                    val frame = BitmapFactory.decodeByteArray(data, 0, data.size)
                    val error =
                        when {
                            frame != null -> ""
                            bytes.startsWith(jpegHeader) -> "JPEG 图像解码失败"
                            bytes.startsWith(pngHeader) -> "PNG 图像解码失败"
                            else -> "无法解码二进制图像（${bytes.size} 字节）"
                        }
                    receive(frame, error)
                }

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?,
                ) {
                    scope.launch {
                        if (socket === webSocket) report("视频连接失败，请检查网络和身份验证")
                    }
                }

                override fun onClosing(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    scope.launch {
                        if (socket === webSocket) {
                            if (code == 1000) stopped() else report("视频连接已关闭（$code）")
                        }
                    }
                }
            }
        val connection = WebSocketClient.client.newWebSocket(request, listener)
        socket = connection
        onDispose {
            socket = null
            connection.close(1000, null)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val frame = bitmap
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { socket?.send("request_test_frame") }, modifier = Modifier.size(48.dp)) {
                Icon(MiuixIcons.Refresh, contentDescription = "请求测试帧", tint = MiuixTheme.colorScheme.primary)
            }
            Text(
                text = if (frame == null) "已收 $messageCount 条消息" else "已收 $frameCount 帧",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.body2,
                textAlign = TextAlign.Center,
            )
            IconButton(onClick = {
                socket = null
                onClose()
            }, modifier = Modifier.size(48.dp)) {
                Icon(MiuixIcons.Close, contentDescription = "关闭视频流", tint = MiuixTheme.colorScheme.error)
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
                Text("等待视频画面…", style = MiuixTheme.textStyles.body1, textAlign = TextAlign.Center)
                if (errorMessage.isNotEmpty()) {
                    Text(errorMessage, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                }
            }
        }
    }
}

private val jpegHeader = byteArrayOf(0xff.toByte(), 0xd8.toByte())
private val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)

private fun decodeTextFrame(text: String): Bitmap? {
    val encoded =
        when {
            text.startsWith("{") -> JSONObject(text).optString("image").substringAfter(',')
            text.startsWith("data:image") -> text.substringAfter(',')
            else -> text
        }
    if (encoded.isEmpty()) return null
    val bytes = Base64.decode(encoded, Base64.DEFAULT)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

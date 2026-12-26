package compose.iot.ui.theme.page.video

import android.content.Context
import compose.iot.core.Credentials
import compose.iot.core.Store
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

@Serializable
data class VideoConfig(
    val host: String = "",
    val port: String = "8080",
    val path: String = "/video",
    val secure: Boolean = true,
    val username: String = "",
    val password: String = "",
) {
    val url: String
        get() = (if (secure) "wss" else "ws") + "://$host:$port/${path.removePrefix("/")}"

    fun request(): Request {
        require(host.isNotBlank() && host.none { it in "@/?#\\" } && port.toIntOrNull() in 1..65535)
        val builder = Request.Builder().url(url)
        if (username.isNotBlank()) builder.header("Authorization", okhttp3.Credentials.basic(username, password))
        return builder.build()
    }
}

private const val VIDEO_KEY = "@video"

class VideoSettings(
    private val store: Store,
) {
    private val current = MutableStateFlow(VideoConfig())
    val config = current.asStateFlow()

    suspend fun load(context: Context) {
        val old = context.getSharedPreferences("video_stream_prefs", Context.MODE_PRIVATE)
        val saved = store.credentials(VIDEO_KEY).password
        if (saved.isNotEmpty()) {
            current.value = Json.decodeFromString<VideoConfig>(saved)
        } else if (old.all.isNotEmpty()) {
            save(
                VideoConfig(
                    host = old.getString("server_url", "").orEmpty(),
                    port = old.getString("port", "8080").orEmpty(),
                    path = old.getString("path", "/video").orEmpty(),
                    secure = old.getBoolean("is_secure", false),
                    username = old.getString("username", "").orEmpty(),
                    password = old.getString("password", "").orEmpty(),
                ),
            )
        }
        if (old.all.isNotEmpty()) check(old.edit().clear().commit())
    }

    suspend fun save(settings: VideoConfig) =
        withContext(Dispatchers.IO) {
            store.saveCredentials(VIDEO_KEY, Credentials(password = Json.encodeToString(settings)))
            current.value = settings
        }
}

internal object WebSocketClient {
    val client =
        OkHttpClient
            .Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()

    suspend fun testConnection(request: Request): Boolean {
        val result = CompletableDeferred<Boolean>()
        val socket =
            client.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(
                        webSocket: WebSocket,
                        response: Response,
                    ) {
                        webSocket.close(1000, "测试完成")
                        result.complete(true)
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        t: Throwable,
                        response: Response?,
                    ) {
                        result.complete(false)
                    }
                },
            )
        return try {
            withTimeoutOrNull(5000L) { result.await() } == true
        } finally {
            if (!result.isCompleted) socket.cancel()
        }
    }
}

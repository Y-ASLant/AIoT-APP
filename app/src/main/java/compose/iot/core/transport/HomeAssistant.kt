package compose.iot.core.transport

import compose.iot.core.Credentials
import compose.iot.core.Entity
import compose.iot.core.Link
import compose.iot.core.Point
import compose.iot.core.Source
import compose.iot.core.validEntityId
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

internal class HomeAssistant(
    source: Source,
    credentials: Credentials,
    initial: Interests,
    dispatch: DispatchEvent,
    private val client: () -> OkHttpClient,
) : Endpoint(source, credentials, initial, dispatch) {
    private val api = source.url.trimEnd('/') + "/api/"
    private val refresh = Channel<Unit>(Channel.CONFLATED)

    override fun update(next: Interests) {
        val added = !interests.topics.containsAll(next.topics)
        super.update(next)
        if (added) refresh.trySend(Unit)
    }

    override suspend fun maintain() {
        val interval = source.pollSeconds.coerceAtLeast(1) * 1000L
        val backoff = Backoff(interval)
        var connected = false
        while (currentCoroutineContext().isActive) {
            val wait =
                try {
                    serial.withLock {
                        // One snapshot per source, not one request or retry loop per entity.
                        refresh.tryReceive()
                        val snapshot = if (interests.topics.isEmpty()) execute("") { emptyList<JsonElement>() } else states()
                        if (!connected) emit { link(id, Link.CONNECTED) }
                        connected = true
                        for (item in snapshot) {
                            val state = item as? JsonObject ?: continue
                            val topic = state.string("entity_id") ?: continue
                            if (topic !in interests.topics || state.string("state") == null) continue
                            currentCoroutineContext().ensureActive()
                            val payload = state.toString()
                            emit { if (topic in interests.topics) received(id, topic, payload) }
                        }
                    }
                    backoff.reset()
                    interval
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    connected = false
                    val retry = backoff.next()
                    emit {
                        link(id, Link.RETRYING)
                        diagnostic(id, "${e.message}，${retry / 1000} 秒后重试")
                    }
                    retry
                }
            // New points need not wait hours for their first sample. Coalesce edits, and
            // never shorten either a failed poll's backoff or the minimum poll interval.
            if (connected && wait > 1_000L) {
                delay(1_000L)
                withTimeoutOrNull(wait - 1_000L) { refresh.receive() }
            } else {
                delay(wait)
            }
        }
    }

    suspend fun entities(): List<Entity> =
        request {
            states().mapNotNull { item ->
                val state = item as? JsonObject ?: return@mapNotNull null
                val entity = state.string("entity_id")?.takeIf(::validEntityId) ?: return@mapNotNull null
                val attributes = state["attributes"] as? JsonObject
                Entity(
                    id = entity,
                    name = attributes?.string("friendly_name")?.ifBlank { entity } ?: entity,
                    state = state.string("state") ?: return@mapNotNull null,
                    unit = attributes?.string("unit_of_measurement").orEmpty(),
                )
            }
        }

    suspend fun call(
        entityId: String,
        value: String,
        point: Point,
    ) = request {
        if (!validEntityId(entityId)) throw IOException("HA 实体标识无效")
        val domain = entityId.substringBefore('.')
        val data = JSONObject().put("entity_id", entityId)
        val service = data.service(domain, value, point)
        execute("services/$domain/$service", data) { Unit }
    }

    private suspend fun states(): JsonArray =
        execute("states") { response ->
            val body = response.body?.string() ?: throw IOException()
            Json.parseToJsonElement(body) as? JsonArray ?: throw IllegalArgumentException()
        }

    private suspend fun <T> execute(
        path: String,
        data: JSONObject? = null,
        read: (Response) -> T,
    ): T {
        if (credentials.password.isBlank()) throw IOException("HA 访问令牌未配置")
        val request =
            try {
                Request
                    .Builder()
                    .url(api + path)
                    .header("Authorization", "Bearer ${credentials.password}")
                    .apply { if (data != null) post(data.toString().toRequestBody("application/json".toMediaType())) }
                    .build()
            } catch (_: IllegalArgumentException) {
                throw IOException("HA 地址或访问令牌格式无效")
            }
        return suspendCancellableCoroutine { continuation ->
            val call = client().newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        continuation.resumeWithException(IOException("HA 网络或安全连接失败"))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        response.use {
                            if (!response.isSuccessful) {
                                val error =
                                    when (response.code) {
                                        401, 403 -> "HA 认证或授权失败"
                                        else -> "HA 请求失败"
                                    }
                                continuation.resumeWithException(IOException("$error（HTTP ${response.code}）"))
                                return
                            }
                            try {
                                continuation.resume(read(response))
                            } catch (_: IOException) {
                                continuation.resumeWithException(IOException("HA 响应读取失败"))
                            } catch (_: IllegalArgumentException) {
                                continuation.resumeWithException(IOException("HA 状态数据格式无效"))
                            }
                        }
                    }
                },
            )
        }
    }
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JSONObject.service(
    domain: String,
    value: String,
    point: Point,
): String {
    fun invalid(): Nothing = throw IOException("不支持此 HA 实体或控制值")

    fun numeric() = value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: invalid()

    fun switch(
        on: String,
        off: String,
    ) = when (value) {
        point.onValue, "on", "true", "1" -> on
        point.offValue, "off", "false", "0" -> off
        else -> invalid()
    }
    return when (domain) {
        "number", "input_number" -> {
            put(
                "value",
                when (value) {
                    "on" -> 1.0
                    "off" -> 0.0
                    else -> numeric()
                },
            )
            "set_value"
        }

        "text", "input_text" -> {
            put("value", value)
            "set_value"
        }

        "select", "input_select" -> {
            put("option", value)
            "select_option"
        }

        "button", "input_button" -> {
            "press"
        }

        "light" -> {
            when {
                value.startsWith('#') && value.length == 7 -> {
                    val color = value.substring(1).toIntOrNull(16) ?: invalid()
                    put("rgb_color", JSONArray().put(color shr 16).put(color shr 8 and 255).put(color and 255))
                    "turn_on"
                }

                value.toDoubleOrNull() != null -> {
                    put("brightness", numeric().takeIf { it in 0.0..255.0 }?.roundToInt() ?: invalid())
                    "turn_on"
                }

                else -> {
                    switch("turn_on", "turn_off")
                }
            }
        }

        "fan" -> {
            if (value.toDoubleOrNull() != null) {
                put("percentage", numeric().takeIf { it in 0.0..100.0 }?.roundToInt() ?: invalid())
                "set_percentage"
            } else {
                switch("turn_on", "turn_off")
            }
        }

        "cover" -> {
            when (value) {
                "open" -> "open_cover"
                "closed", "close" -> "close_cover"
                "stop" -> "stop_cover"
                else -> switch("open_cover", "close_cover")
            }
        }

        "lock" -> {
            when (value) {
                "locked", "lock" -> "lock"
                "unlocked", "unlock" -> "unlock"
                else -> switch("lock", "unlock")
            }
        }

        "switch", "input_boolean", "automation", "script", "siren", "humidifier" -> {
            switch("turn_on", "turn_off")
        }

        else -> {
            invalid()
        }
    }
}

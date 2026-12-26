package compose.iot.core.transport

import compose.iot.core.Credentials
import compose.iot.core.Link
import compose.iot.core.Source
import compose.iot.core.validFilter
import compose.iot.core.validTopic
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.io.IOException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class Interests(
    val topics: Set<String>,
    val monitor: String?,
) {
    private val levels = monitor?.takeIf(::validFilter)?.split('/')

    fun accepts(topic: String): Boolean = topic in topics || monitored(topic)

    // Keep a single non-overlapping set on the broker: MQTT 3.1.1 permits a separate
    // delivery per matching filter, even when the client uses just one callback.
    fun filters(): Set<String> {
        if (monitor == null || levels == null) return topics
        return topics.filterNotTo(linkedSetOf(monitor), ::monitored)
    }

    private fun monitored(topic: String): Boolean {
        val parts = levels ?: return false
        if (topic.startsWith('$') && (parts.first() == "+" || parts.first() == "#")) return false
        var start = 0
        for ((index, part) in parts.withIndex()) {
            if (part == "#") return true
            val end = topic.indexOf('/', start).let { if (it == -1) topic.length else it }
            if (part != "+" && (part.length != end - start || !topic.regionMatches(start, part, 0, part.length))) return false
            if (end == topic.length) return index == parts.lastIndex || parts[index + 1] == "#"
            start = end + 1
        }
        return false
    }
}

internal class Mqtt(
    source: Source,
    credentials: Credentials,
    initial: Interests,
    dispatch: DispatchEvent,
) : Endpoint(source, credentials, initial, dispatch) {
    private val changes = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var active: MqttAsyncClient? = null

    override fun update(next: Interests) {
        super.update(next)
        changes.trySend(Unit)
    }

    private fun options() =
        MqttConnectOptions().apply {
            mqttVersion = MqttConnectOptions.MQTT_VERSION_3_1_1
            isCleanSession = true
            isAutomaticReconnect = false
            isHttpsHostnameVerificationEnabled = true
            connectionTimeout = 8
            keepAliveInterval = 15
            if (credentials.username.isNotEmpty() || credentials.password.isNotEmpty()) userName = credentials.username
            if (credentials.password.isNotEmpty()) password = credentials.password.toCharArray()
            if (source.willTopic.isNotEmpty()) {
                setWill(source.willTopic, source.willPayload.toByteArray(), source.qos, source.retain)
            }
        }

    private fun callback(client: MqttAsyncClient) =
        object : MqttCallback {
            override fun connectionLost(cause: Throwable?) {
                // Loss can race CONNACK, before the owner has installed the new active client.
                changes.trySend(Unit)
            }

            override fun messageArrived(
                topic: String,
                message: MqttMessage,
            ) {
                val payload = message.payload.decodeToString()
                emit {
                    if (active === client && interests.accepts(topic)) received(id, topic, payload)
                }
            }

            override fun deliveryComplete(token: IMqttDeliveryToken) = Unit
        }

    override suspend fun maintain() {
        val backoff = Backoff(1_000L)
        while (currentCoroutineContext().isActive) {
            var connectedAt = 0L
            val reason =
                try {
                    val client = MqttAsyncClient(source.url, source.clientId, MemoryPersistence())
                    try {
                        client.setCallback(callback(client))
                        val options = options()
                        action { client.connect(options, null, it) }
                        var subscribed = emptySet<String>()
                        while (true) {
                            serial.withLock {
                                if (!client.isConnected || (connectedAt != 0L && active !== client)) {
                                    throw MqttException(MqttException.REASON_CODE_CONNECTION_LOST.toInt())
                                }
                                active = client
                                subscribed = sync(client, subscribed, interests)
                                if (connectedAt == 0L) {
                                    connectedAt = System.nanoTime()
                                    emit { link(id, Link.CONNECTED) }
                                }
                            }
                            changes.receive()
                        }
                    } finally {
                        withContext(NonCancellable) {
                            serial.withLock {
                                active = null
                                close(client)
                            }
                        }
                    }
                } catch (e: MqttException) {
                    when (e.reasonCode) {
                        4, 5 -> "MQTT 认证或授权失败"
                        MqttException.REASON_CODE_CLIENT_TIMEOUT.toInt() -> "MQTT 请求超时"
                        MqttException.REASON_CODE_CONNECTION_LOST.toInt() -> "MQTT 连接中断"
                        else -> if (e.cause is SSLException) "MQTT TLS 校验失败" else "MQTT 连接失败（${e.reasonCode}）"
                    }
                } catch (_: IllegalArgumentException) {
                    "MQTT 连接或订阅参数无效"
                }
            currentCoroutineContext().ensureActive()
            // A broker immediately evicting duplicate client IDs must not cause a hot loop.
            if (connectedAt != 0L && System.nanoTime() - connectedAt >= 15_000_000_000L) backoff.reset()
            val wait = backoff.next()
            emit {
                link(id, Link.RETRYING)
                diagnostic(id, "$reason，${wait / 1000} 秒后重连")
            }
            delay(wait)
        }
    }

    private suspend fun sync(
        client: MqttAsyncClient,
        current: Set<String>,
        target: Interests,
    ): Set<String> {
        val desired = target.filters()
        if (desired == current) return current
        // Remove covered concrete filters before enabling a wildcard, and vice versa.
        val removed = current - desired
        if (removed.isNotEmpty()) action { client.unsubscribe(removed.toTypedArray(), null, it) }
        val added = desired - current
        if (added.isEmpty()) return desired
        val granted = action { client.subscribe(added.toTypedArray(), IntArray(added.size) { source.qos }, null, it) }.grantedQos
        if (granted.size != added.size) throw MqttException(MqttException.REASON_CODE_INVALID_MESSAGE.toInt())
        if (granted.all { it in 0..2 }) {
            emit { diagnostic(id, "MQTT 新增订阅 ${added.size} 项") }
            return desired
        }
        val accepted = desired.toMutableSet()
        added.forEachIndexed { index, filter -> if (granted[index] !in 0..2) accepted.remove(filter) }
        emit { diagnostic(id, "MQTT 服务器拒绝了 ${desired.size - accepted.size} 项订阅") }
        // A denied debugger wildcard must not take the user's ordinary points offline.
        if (target.monitor != null && target.monitor in added && target.monitor !in accepted) {
            return sync(client, accepted, Interests(target.topics, null))
        }
        return accepted
    }

    suspend fun publish(
        topic: String,
        payload: String,
        qos: Int,
        retain: Boolean,
    ) {
        if (!validTopic(topic) || qos !in 0..2) throw IOException("MQTT 发布参数无效")
        val client = active ?: throw IOException("MQTT 未连接")
        request {
            if (active !== client || !client.isConnected) throw IOException("MQTT 连接已断开")
            try {
                action { client.publish(topic, payload.toByteArray(), qos, retain, null, it) }
            } catch (e: MqttException) {
                active = null
                changes.trySend(Unit)
                throw IOException("MQTT 发布失败（${e.reasonCode}）")
            } catch (_: IllegalArgumentException) {
                throw IOException("MQTT 发布参数无效")
            }
        }
    }

    private fun close(client: MqttAsyncClient) {
        try {
            client.disconnectForcibly(0, 1_000, client.isConnected)
        } catch (_: MqttException) {
            // A broken socket cannot carry DISCONNECT. Always release Paho's client resources.
        } finally {
            client.close(true)
        }
    }
}

private suspend inline fun action(crossinline start: (IMqttActionListener) -> Unit): IMqttToken =
    withTimeoutOrNull(12_000L) {
        suspendCancellableCoroutine<IMqttToken> { continuation ->
            start(
                object : IMqttActionListener {
                    override fun onSuccess(token: IMqttToken) = continuation.resume(token)

                    override fun onFailure(
                        token: IMqttToken?,
                        exception: Throwable,
                    ) {
                        continuation.resumeWithException(exception as? MqttException ?: MqttException(exception))
                    }
                },
            )
        }
    } ?: throw MqttException(MqttException.REASON_CODE_CLIENT_TIMEOUT.toInt())

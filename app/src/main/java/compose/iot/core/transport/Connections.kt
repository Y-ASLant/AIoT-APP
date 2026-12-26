package compose.iot.core.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import compose.iot.core.Credentials
import compose.iot.core.Entity
import compose.iot.core.Link
import compose.iot.core.Point
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Transport
import compose.iot.core.TransportEvents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

class Connections(
    private val scope: CoroutineScope,
    private val events: TransportEvents,
) : Transport {
    // A replacement can be requested while its predecessor is still closing the same client ID.
    private val desired = mutableMapOf<String, Endpoint>()
    private val running = mutableMapOf<String, Job>()
    private val http by lazy {
        val client =
            OkHttpClient
                .Builder()
                .followRedirects(false)
                .retryOnConnectionFailure(false)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
        scope.coroutineContext.job.invokeOnCompletion {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
        client
    }

    fun watchNetwork(context: Context) {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                private var current = manager.activeNetwork

                override fun onLost(network: Network) {
                    if (network == current) current = null
                }

                override fun onAvailable(network: Network) {
                    if (network == current) return
                    current = network
                    scope.launch(Dispatchers.IO) { networkChanged() }
                }
            }
        manager.registerDefaultNetworkCallback(callback)
        scope.coroutineContext.job.invokeOnCompletion { manager.unregisterNetworkCallback(callback) }
    }

    private fun networkChanged() {
        val hasHttp =
            synchronized(this) {
                // An apparently connected TCP socket can still belong to the old default route.
                desired.values.filterIsInstance<Mqtt>().forEach { replace(it.source, it.credentials, it.interests) }
                desired.values.any { it is HomeAssistant }
            }
        if (hasHttp) http.connectionPool.evictAll()
    }

    @Synchronized
    override fun reconcile(
        source: Source,
        credentials: Credentials,
        topics: Set<String>,
        monitor: String?,
    ) {
        if (!source.enabled || !scope.isActive) {
            remove(source.id)
            if (!source.enabled && scope.isActive) events.link(source.id, Link.DISABLED)
            return
        }
        val old = desired[source.id]
        if (old != null && old.credentials == credentials &&
            (source == old.source || source == old.source.copy(name = source.name, group = source.group))
        ) {
            if (old.interests.topics != topics || old.interests.monitor != monitor) {
                old.update(Interests(topics.toSet(), monitor))
            }
            return
        }
        replace(source, credentials, Interests(topics.toSet(), monitor))
    }

    private fun replace(
        source: Source,
        credentials: Credentials,
        interests: Interests,
    ) {
        val id = source.id
        remove(id)
        val endpoint =
            when (source.protocol) {
                Protocol.MQTT -> Mqtt(source, credentials, interests, ::dispatch)
                Protocol.HA -> HomeAssistant(source, credentials, interests, ::dispatch) { http }
            }
        desired[id] = endpoint
        events.link(id, Link.CONNECTING)
        start(id)
    }

    private fun start(id: String) {
        if (id in running) return
        val endpoint = desired[id] ?: return
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { endpoint.run() }
        running[id] = job
        job.invokeOnCompletion {
            synchronized(this) {
                running.remove(id)
                if (desired.remove(id, endpoint)) endpoint.stop()
                start(id)
            }
        }
        job.start()
    }

    @Synchronized
    override fun remove(sourceId: String) {
        desired.remove(sourceId)?.stop()
        running[sourceId]?.cancel()
    }

    @Synchronized
    private fun dispatch(
        endpoint: Endpoint,
        event: TransportEvents.() -> Unit,
    ) {
        if (scope.isActive && desired[endpoint.source.id] === endpoint) events.event()
    }

    private inline fun <reified T : Endpoint> endpoint(id: String): T = synchronized(this) { desired[id] as? T } ?: throw IOException("数据源未启用或类型不匹配")

    override suspend fun publish(
        sourceId: String,
        topic: String,
        payload: String,
        qos: Int,
        retain: Boolean,
    ) = endpoint<Mqtt>(sourceId).publish(topic, payload, qos, retain)

    override suspend fun call(
        sourceId: String,
        entityId: String,
        value: String,
        point: Point,
    ) = endpoint<HomeAssistant>(sourceId).call(entityId, value, point)

    override suspend fun entities(sourceId: String): List<Entity> = endpoint<HomeAssistant>(sourceId).entities()
}

internal typealias DispatchEvent = (Endpoint, TransportEvents.() -> Unit) -> Unit

internal abstract class Endpoint(
    val source: Source,
    val credentials: Credentials,
    initial: Interests,
    private val dispatch: DispatchEvent,
) {
    val id = source.id
    protected val serial = Mutex()
    private val started = CompletableDeferred<CoroutineScope>()

    @Volatile
    var interests = initial
        private set

    open fun update(next: Interests) {
        interests = next
    }

    protected fun emit(event: TransportEvents.() -> Unit) = dispatch(this, event)

    suspend fun run() =
        supervisorScope {
            started.complete(this)
            maintain()
        }

    fun stop() {
        started.cancel()
    }

    protected abstract suspend fun maintain()

    // Caller cancellation and source removal must both cancel the in-flight operation. Never
    // let a failed command cancel polling or let a later command overtake the cancelled one.
    protected suspend fun <T> request(block: suspend () -> T): T {
        try {
            val owner = started.await()
            return serial.withLock {
                val task = owner.async { block() }
                try {
                    task.await()
                } finally {
                    if (!task.isCompleted) withContext(NonCancellable) { task.cancelAndJoin() }
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw IOException("数据源已断开")
        }
    }
}

internal class Backoff(
    private val base: Long,
) {
    private var interval = base

    fun next(): Long = interval.also { interval = (interval * 2).coerceAtMost(base.coerceAtLeast(60_000L)) }

    fun reset() {
        interval = base
    }
}

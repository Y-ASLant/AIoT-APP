package compose.iot.core

import compose.iot.core.transfer.ImportPlan
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

/** Process-owned owner of connection state. Only the main dispatcher mutates visible state. */
class AppHub(
    private val scope: CoroutineScope,
    private val store: Store,
    createTransport: (TransportEvents) -> Transport,
) : Hub,
    TransportEvents {
    private val mutableConfig = MutableStateFlow(Workspace())
    override val config = mutableConfig.asStateFlow()
    private val mutableLinks = MutableStateFlow<Map<String, Link>>(emptyMap())
    override val links = mutableLinks.asStateFlow()
    private val mutableReadings = MutableStateFlow<Map<String, Reading>>(emptyMap())
    override val readings = mutableReadings.asStateFlow()
    private val mutableCommands = MutableStateFlow<Map<String, Command>>(emptyMap())
    override val commands = mutableCommands.asStateFlow()
    private val mutableLogs = MutableStateFlow<List<LogEntry>>(emptyList())
    override val logs = mutableLogs.asStateFlow()
    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    override val messages = mutableMessages.asSharedFlow()
    private val clock = MutableStateFlow(System.currentTimeMillis())
    override val now = clock.asStateFlow()
    private val loaded = MutableStateFlow(false)
    val ready = loaded.asStateFlow()
    private val storageError = MutableStateFlow<String?>(null)
    val failure = storageError.asStateFlow()
    private val startupNotices = MutableStateFlow<List<String>>(emptyList())
    val notices = startupNotices.asStateFlow()

    private var routes = Routes(config.value)
    private val transport = createTransport(this)
    private val sourceCredentials = mutableMapOf<String, Credentials>()
    private val filters = mutableMapOf<String, String>()
    private val pending = mutableMapOf<String, Pending>()
    private val writers = mutableMapOf<String, Mutex>()
    private val waitingMotion = mutableMapOf<String, Any>()
    private val persistence = Mutex()
    private val sequence = AtomicLong()
    private val sourceStart = mutableMapOf<String, Long>()
    private val incoming = Channel<Frame>(capacity = 512)

    private class Frame(
        val sourceId: String,
        val topic: String,
        val text: String,
        val serial: Long,
        val time: Long,
    )

    private class Pending(
        val expected: String,
        val serial: Long,
        val needsReport: Boolean,
    ) {
        var matched = false
        var sent = false
        var timeout: Job? = null
    }

    fun start(afterLoad: suspend () -> Unit = {}) {
        scope.launch {
            val snapshot =
                try {
                    withContext(Dispatchers.IO) { store.load().also { afterLoad() } }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    storageError.value = "无法打开本地数据（${e.javaClass.simpleName}）。请检查存储空间后重启，勿清除应用数据。"
                    return@launch
                }
            mutableReadings.value = snapshot.latest
            startupNotices.value = snapshot.notices
            snapshot.workspace.sources.forEach { sourceCredentials[it.id] = store.credentials(it.id) }
            applyConfig(snapshot.workspace.cleanReferences())
            loaded.value = true
            launch { receiveFrames() }
            launch {
                while (isActive) {
                    delay(1000)
                    clock.value = System.currentTimeMillis()
                }
            }
            launch {
                while (isActive) {
                    val current = config.value
                    write { trim(current.historyDays, current.historyLimit) }
                    delay(60 * 60 * 1000L)
                }
            }
        }
    }

    fun dismissNotices() {
        startupNotices.value = emptyList()
    }

    override fun notify(message: String) {
        mutableMessages.tryEmit(message)
    }

    override fun credentials(sourceId: String): Credentials = sourceCredentials[sourceId] ?: Credentials()

    override fun saveSource(
        source: Source,
        credentials: Credentials,
    ) {
        validateSource(source)?.let {
            notify(it)
            return
        }
        val previous = routes.sources[source.id]
        val next =
            config.value.copy(
                sources =
                    if (previous == null) {
                        config.value.sources + source
                    } else {
                        config.value.sources.map { if (it.id == source.id) source else it }
                    },
            )
        if (sourceCredentials.put(source.id, credentials) != credentials) {
            sourceStart[source.id] = sequence.get()
        }
        if (previous != source) applyConfig(next) else reconcile(source)
        write { saveSource(next, source.id, credentials) }
    }

    override fun edit(change: (Workspace) -> Workspace) {
        if (!ready.value) return
        val old = config.value
        val updated = change(old).cleanReferences()
        if (updated != old) persistEdit(old, updated)
    }

    // Check and apply on the main dispatcher before suspending. A second confirmation cannot replay the same plan.
    internal suspend fun commitImport(plan: ImportPlan): Boolean {
        if (!ready.value || storageError.value != null || config.value !== plan.before) return false
        persistEdit(plan.before, plan.after).join()
        return storageError.value == null
    }

    private fun persistEdit(
        old: Workspace,
        updated: Workspace,
    ): Job {
        applyConfig(updated)
        return write {
            save(updated)
            if (old.historyDays != updated.historyDays || old.historyLimit != updated.historyLimit) {
                trim(updated.historyDays, updated.historyLimit)
            }
        }
    }

    // Keep configuration edits, incoming samples and clear operations in the order the user saw.
    private fun write(block: suspend Store.() -> Unit): Job =
        scope.launch {
            persistence.withLock {
                try {
                    withContext(Dispatchers.IO) { store.block() }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    storageError.value = "保存失败（${e.javaClass.simpleName}）。请检查存储空间后重新打开应用。"
                }
            }
        }

    private fun applyConfig(next: Workspace) {
        val old = routes
        routes = Routes(next)
        val removed = old.sources.keys - routes.sources.keys
        for (id in removed) {
            transport.remove(id)
            sourceStart.remove(id)
            sourceCredentials.remove(id)
            filters.remove(id)
        }
        mutableLinks.update { it - removed }
        mutableLogs.update { logs -> logs.filterNot { it.sourceId in removed } }
        val invalid =
            old.points.keys.filterTo(mutableSetOf()) { id ->
                val point = routes.points[id]
                point == null || point != old.points[id] || routes.enabledSource(point) != old.enabledSource(point)
            }
        for (id in invalid) {
            pending.remove(id)?.timeout?.cancel()
            waitingMotion.remove(id)
        }
        writers.keys.retainAll(routes.points.keys)
        mutableCommands.update { it - invalid }
        mutableReadings.update { values ->
            values.filterKeys { it in routes.points }.mapValues { (id, reading) ->
                if (id in invalid) reading.copy(cached = true) else reading
            }
        }
        mutableConfig.value = next
        for (source in next.sources) {
            val previous = old.sources[source.id]
            if (previous == null || previous.url != source.url || previous.enabled != source.enabled) {
                sourceStart[source.id] = sequence.get()
            }
            if (previous != source || old.bySource[source.id]?.keys != routes.bySource[source.id]?.keys) {
                reconcile(source)
            }
        }
    }

    private fun reconcile(source: Source) {
        val id = source.id
        if (!source.enabled || validateSource(source) != null) {
            transport.remove(id)
            setLink(id, Link.DISABLED)
            return
        }
        transport.reconcile(source, credentials(id), routes.bySource[id]?.keys.orEmpty(), filters[id])
    }

    override fun link(
        sourceId: String,
        link: Link,
    ) {
        val serial = sequence.incrementAndGet()
        scope.launch {
            if (routes.sources[sourceId]?.enabled == true && serial > sourceStart.getValue(sourceId)) {
                setLink(sourceId, link, serial)
            }
        }
    }

    private fun setLink(
        id: String,
        link: Link,
        serial: Long = sequence.get(),
    ) {
        if (links.value[id] == link) return
        mutableLinks.update { it + (id to link) }
        val status =
            when (link) {
                Link.DISABLED -> "已停用"
                Link.CONNECTING -> "正在连接"
                Link.CONNECTED -> "已连接"
                Link.RETRYING -> "已断开，等待重试"
            }
        log(id, "", status, "诊断")
        if (link != Link.CONNECTED) {
            sourceStart[id] = serial
            val ids =
                routes.bySource[id]
                    ?.values
                    ?.flatten()
                    ?.mapTo(hashSetOf()) { it.id }
                    .orEmpty()
            for (pointId in ids) {
                waitingMotion.remove(pointId)
                pending[pointId]?.let { finish(pointId, it, Command.FAILED) }
            }
            mutableReadings.update { values ->
                values.mapValues { (key, reading) -> if (key in ids) reading.copy(cached = true) else reading }
            }
        }
    }

    override fun received(
        sourceId: String,
        topic: String,
        payload: String,
    ) {
        val frame = Frame(sourceId, topic, payload, sequence.incrementAndGet(), System.currentTimeMillis())
        if (!incoming.trySend(frame).isSuccess) diagnostic(sourceId, "消息队列已满，已丢弃当前消息")
    }

    private suspend fun receiveFrames() {
        for (frame in incoming) {
            val source = routes.sources[frame.sourceId]?.takeIf { it.enabled } ?: continue
            if (frame.serial <= sourceStart.getValue(source.id)) continue
            val points = routes.bySource[source.id]?.get(frame.topic).orEmpty()
            val results =
                withContext(Dispatchers.Default) {
                    val packet = Packet(frame.text)
                    points.associateWith { point ->
                        try {
                            packet.value(point)
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                    }
                }
            if (source != routes.sources[source.id] || frame.serial <= sourceStart.getValue(source.id)) continue
            log(source.id, frame.topic, frame.text, "收到")
            val updates = mutableMapOf<String, Reading>()
            for ((point, value) in results) {
                if (routes.points[point.id] != point || routes.enabledSource(point) != source) continue
                if (value == null || (source.protocol == Protocol.HA && (value == "unavailable" || value == "unknown"))) {
                    diagnostic(source.id, "数据不可用或字段解析失败：${point.name}")
                    continue
                }
                updates[point.id] = Reading(value, frame.time, cached = links.value[source.id] != Link.CONNECTED)
            }
            if (updates.isNotEmpty()) {
                mutableReadings.update { it + updates }
                for ((id, reading) in updates) {
                    val request = pending[id] ?: continue
                    if (request.needsReport && frame.serial > request.serial && sameValue(request.expected, reading.value)) {
                        request.matched = true
                        if (request.sent) finish(id, request, Command.CONFIRMED)
                    }
                }
                val current = config.value
                // Backpressure stays at the bounded input channel instead of queuing unbounded writes.
                write { append(updates, current.historyDays, current.historyLimit) }.join()
            }
        }
    }

    override fun send(
        pointId: String,
        value: String,
        motion: Boolean,
    ) {
        val point = routes.points[pointId] ?: return
        val source = routes.enabledSource(point)
        if (!point.writable || source == null || links.value[source.id] != Link.CONNECTED) {
            mutableCommands.update { it + (pointId to Command.FAILED) }
            notify("无法发送，请检查数据源和设备连接")
            return
        }
        val topic = point.commandTopic.ifBlank { point.topic }
        val writer = writers.getOrPut(pointId) { Mutex() }
        // Coalesce unsent movements on a slow link, but always queue a release behind the active write.
        val movement = if (motion && value != "stop" && value != "0,0") Any() else null
        if (movement != null) waitingMotion[pointId] = movement else waitingMotion.remove(pointId)
        val session = sourceStart.getValue(source.id)
        scope.launch {
            writer.withLock {
                if (movement != null && !waitingMotion.remove(pointId, movement)) return@launch
                if (routes.points[pointId] != point || routes.enabledSource(point) != source ||
                    sourceStart[source.id] != session || links.value[source.id] != Link.CONNECTED
                ) {
                    return@launch
                }
                val canConfirm = source.protocol != Protocol.MQTT || topic != point.topic
                val request = Pending(value, sequence.get(), canConfirm)
                pending.put(pointId, request)?.timeout?.cancel()
                mutableCommands.update { it + (pointId to Command.SENDING) }
                try {
                    val wire = point.wireValue(value)
                    when (source.protocol) {
                        Protocol.MQTT -> {
                            val payload = point.payload(wire)
                            transport.publish(source.id, topic, payload, source.qos, source.retain && !motion)
                            log(source.id, topic, payload, "发送")
                        }

                        Protocol.HA -> {
                            transport.call(source.id, topic, wire, point)
                            log(source.id, topic, wire, "发送")
                        }
                    }
                    if (pending[pointId] !== request) return@launch
                    request.sent = true
                    when {
                        !canConfirm -> {
                            finish(pointId, request, Command.SENT)
                        }

                        request.matched -> {
                            finish(pointId, request, Command.CONFIRMED)
                        }

                        else -> {
                            mutableCommands.update { it + (pointId to Command.SENT) }
                            request.timeout =
                                scope.launch {
                                    delay(if (source.protocol == Protocol.HA) maxOf(10000L, source.pollSeconds * 2000L) else 10000L)
                                    finish(pointId, request, Command.TIMEOUT)
                                }
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    finish(pointId, request, Command.FAILED)
                    diagnostic(source.id, "发送失败：${e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun finish(
        id: String,
        request: Pending,
        result: Command,
    ) {
        if (pending[id] !== request) return
        pending.remove(id)
        request.timeout?.cancel()
        mutableCommands.update { it + (id to result) }
    }

    override fun publish(
        sourceId: String,
        topic: String,
        payload: String,
        qos: Int,
        retain: Boolean,
    ) {
        val source = routes.sources[sourceId]
        if (source?.protocol != Protocol.MQTT || !source.enabled || !validTopic(topic) || qos !in 0..2) {
            notify("无效的 MQTT 数据源、主题或 QoS")
            return
        }
        scope.launch {
            try {
                transport.publish(sourceId, topic, payload, qos, retain)
                log(sourceId, topic, payload, "发送")
                notify("已发送")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                diagnostic(sourceId, "发布失败：${e.javaClass.simpleName}")
                notify("发送失败，请检查连接和权限")
            }
        }
    }

    override fun monitor(
        sourceId: String,
        filter: String?,
    ) {
        val source = routes.sources[sourceId]?.takeIf { it.protocol == Protocol.MQTT } ?: return
        if (filter != null && !validFilter(filter)) {
            notify("订阅过滤器格式错误")
            return
        }
        if (filter == filters[sourceId]) return
        if (filter == null) filters.remove(sourceId) else filters[sourceId] = filter
        reconcile(source)
    }

    override suspend fun entities(sourceId: String): List<Entity> = transport.entities(sourceId)

    override fun diagnostic(
        sourceId: String,
        message: String,
    ) {
        val serial = sequence.incrementAndGet()
        scope.launch {
            if (serial > (sourceStart[sourceId] ?: Long.MAX_VALUE)) log(sourceId, "", message, "诊断")
        }
    }

    private fun log(
        sourceId: String,
        topic: String,
        message: String,
        kind: String,
    ) {
        if (sourceId !in routes.sources) return
        val credentials = credentials(sourceId)
        val entry = LogEntry(System.currentTimeMillis(), sourceId, redact(topic, credentials), redact(message, credentials), kind)
        mutableLogs.update { listOf(entry) + it.take(299) }
    }

    override fun history(
        pointId: String,
        limit: Int,
    ): Flow<List<Reading>> = store.history(pointId, limit)

    override fun clearHistory(pointId: String) {
        write { clearHistory(pointId) }
    }
}

private val secretField = Regex("""(?i)(authorization|pass(word|wd)?|token|secret|api[_-]?key|cookie)["']?\s*[:=]|bearer\s|://[^/\s]+@""")

internal fun redact(
    text: String,
    credentials: Credentials,
): String {
    if (secretField.containsMatchIn(text) || (credentials.password.isNotEmpty() && text.contains(credentials.password))) {
        return "[已隐藏敏感内容]"
    }
    val safe = if (credentials.username.isNotBlank()) text.replace(credentials.username, "***") else text
    return if (safe.length > 4096) safe.take(4096) + "…" else safe
}

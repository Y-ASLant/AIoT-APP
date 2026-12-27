package compose.iot.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private const val LOG_LIMIT = 300
private const val BATCH_MS = 100L

/** The hub owns the queue on Main. Only recordDrop runs on transport callback threads. */
internal class HubLog(
    private val scope: CoroutineScope,
    private val credentials: (String) -> Credentials,
) {
    private val published = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries = published.asStateFlow()
    private val sources = ConcurrentHashMap<String, SourceLog>()
    private var pending = ArrayDeque<Pending>()
    private var worker: Job? = null

    private class SourceLog {
        val dropped = AtomicInteger()
    }

    private class Pending(
        val source: SourceLog,
        val auth: Credentials,
        val entry: LogEntry,
    ) {
        fun redacted() = entry.copy(topic = redact(entry.topic, auth), text = redact(entry.text, auth))
    }

    fun updateSources(ids: Set<String>) {
        if (sources.keys.removeAll { it !in ids }) {
            pending.removeAll { it.entry.sourceId !in ids }
            published.value = published.value.filter { it.sourceId in ids }
        }
        for (id in ids) sources.computeIfAbsent(id) { SourceLog() }
    }

    fun recordDrop(sourceId: String) {
        sources[sourceId]?.dropped?.incrementAndGet()
    }

    fun reportDrops() {
        for ((id, source) in sources) {
            val count = source.dropped.getAndSet(0)
            if (count > 0) add(id, "", "消息队列已满，已丢弃 $count 条消息", "诊断")
        }
    }

    fun add(
        sourceId: String,
        topic: String,
        message: String,
        kind: String,
    ) {
        val source = sources[sourceId] ?: return
        val entry = LogEntry(System.currentTimeMillis(), sourceId, topic, message, kind)
        if (pending.size == LOG_LIMIT) pending.removeLast()
        pending.addFirst(Pending(source, credentials(sourceId), entry))
        if (worker?.isActive != true) worker = scope.launch { flushBatches() }
    }

    private suspend fun flushBatches() {
        while (pending.isNotEmpty()) {
            delay(BATCH_MS)
            val batch = pending
            pending = ArrayDeque()
            val safe = withContext(Dispatchers.Default) { batch.map { it.redacted() } }
            val previous = published.value
            published.value =
                buildList(minOf(LOG_LIMIT, safe.size + previous.size)) {
                    for ((index, entry) in safe.withIndex()) {
                        // A source can be deleted and recreated with the same ID during redaction.
                        if (sources[entry.sourceId] === batch[index].source) add(entry)
                    }
                    addAll(previous.subList(0, minOf(previous.size, LOG_LIMIT - size)))
                }
        }
    }
}

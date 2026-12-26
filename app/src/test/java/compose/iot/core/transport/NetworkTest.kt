package compose.iot.core.transport

import compose.iot.core.Link
import compose.iot.core.TransportEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal data class Receipt(
    val id: String,
    val topic: String,
    val payload: String,
)

internal class Events : TransportEvents {
    val messages = Channel<Receipt>(Channel.UNLIMITED)
    val diagnostics = Channel<String>(Channel.UNLIMITED)
    private val links = Channel<Pair<String, Link>>(Channel.UNLIMITED)

    override fun link(
        sourceId: String,
        link: Link,
    ) {
        links.trySend(sourceId to link)
    }

    suspend fun awaitLink(
        id: String,
        link: Link,
    ) {
        for (item in links) if (item.first == id && item.second == link) return
    }

    override fun received(
        sourceId: String,
        topic: String,
        payload: String,
    ) {
        messages.trySend(Receipt(sourceId, topic, payload))
    }

    override fun diagnostic(
        sourceId: String,
        message: String,
    ) {
        diagnostics.trySend(message)
    }
}

internal fun networkTest(block: suspend CoroutineScope.(Connections, Events) -> Unit) =
    runBlocking {
        val job = SupervisorJob()
        val events = Events()
        val transport = Connections(CoroutineScope(job + Dispatchers.IO), events)
        try {
            withTimeout(15_000L) { block(transport, events) }
        } finally {
            job.cancelAndJoin()
        }
    }

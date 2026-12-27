package compose.iot.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HubLogTest {
    @Test
    fun burstKeepsNewestEntriesInOrderAcrossBatches() =
        runBlocking {
            val log = HubLog(this) { Credentials() }
            log.updateSources(setOf("a"))
            repeat(1000) { log.add("a", "lab", it.toString(), "收到") }
            val batch = withTimeout(5000) { log.entries.first { it.isNotEmpty() } }
            assertEquals((999 downTo 700).map { it.toString() }, batch.map { it.text })
            log.add("a", "lab", "1000", "发送")
            val next = withTimeout(5000) { log.entries.first { it != batch } }
            assertEquals((1000 downTo 701).map { it.toString() }, next.map { it.text })
        }

    @Test
    fun redactsWithOriginalCredentialsEvenAfterRotationAndBeforeTruncation() =
        runBlocking {
            var login = Credentials("operator", "old-password")
            val log = HubLog(this) { login }
            log.updateSources(setOf("a"))
            log.add("a", "operator/status", "x".repeat(8000) + login.password, "收到")
            login = Credentials("next", "replacement")
            log.add("a", "next/set", "ok", "发送")
            val entries = withTimeout(5000) { log.entries.first { it.isNotEmpty() } }
            assertEquals(listOf("***/set", "***/status"), entries.map { it.topic })
            assertEquals(listOf("ok", "[已隐藏敏感内容]"), entries.map { it.text })
        }

    @Test
    fun deletedSourceCannotResurfaceThroughQueuedLogsOrDropCounters() =
        runBlocking {
            val log = HubLog(this) { Credentials() }
            log.updateSources(setOf("a", "b"))
            log.add("a", "", "old", "诊断")
            withTimeout(5000) { log.entries.first { it.isNotEmpty() } }
            log.add("a", "", "queued", "诊断")
            log.recordDrop("a")
            log.updateSources(setOf("b"))
            assertTrue(log.entries.value.isEmpty())
            log.updateSources(setOf("a", "b"))
            coroutineScope {
                repeat(4) { launch(Dispatchers.Default) { repeat(1000) { log.recordDrop("b") } } }
            }
            log.reportDrops()
            log.reportDrops()
            log.add("a", "", "new", "诊断")
            val entries = withTimeout(5000) { log.entries.first { it.firstOrNull()?.text == "new" } }
            assertEquals(listOf("a", "b"), entries.map { it.sourceId })
            assertTrue(entries.last().text.contains("4000"))
        }
}

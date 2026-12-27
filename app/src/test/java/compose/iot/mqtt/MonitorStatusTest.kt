package compose.iot.mqtt

import compose.iot.core.Link
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Workspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitorStatusTest {
    private val source = Source(id = "lab", name = "实验室", protocol = Protocol.MQTT, url = "ssl://private:8883", enabled = true)

    @Test
    fun countsConfiguredSourcesDespiteStaleAndPendingLinkEvents() {
        val workspace =
            Workspace(
                sources = listOf(source, source.copy(id = "retry"), source.copy(id = "new"), source.copy(id = "paused", enabled = false)),
            )
        val links = mapOf("lab" to Link.CONNECTED, "retry" to Link.RETRYING, "paused" to Link.CONNECTED, "removed" to Link.CONNECTED)
        val status = monitorStatus(workspace, links, ready = true, failure = null)
        assertTrue(status.title.contains("1 / 4 数据源在线"))
        assertTrue(status.title.contains("1 个重连中"))
        assertTrue(status.title.contains("1 个连接中"))
        assertFalse(status.detail.contains(source.url))
    }

    @Test
    fun disabledAndUnavailableDataAreNotReportedAsAnOutage() {
        val workspace = Workspace(sources = listOf(source.copy(enabled = false)))
        val disabled = monitorStatus(workspace, mapOf("lab" to Link.CONNECTED), ready = true, failure = null)
        assertEquals("数据源已全部停用", disabled.title)
        assertEquals("正在启动", monitorStatus(Workspace(), emptyMap(), ready = false, failure = null).title)
        assertEquals("本地数据异常", monitorStatus(workspace, emptyMap(), ready = false, failure = "读取失败").title)
        assertEquals("未接入数据源", monitorStatus(Workspace(), emptyMap(), ready = true, failure = null).title)
    }
}

package compose.iot.ui.v2

import compose.iot.core.Board
import compose.iot.core.Control
import compose.iot.core.Entity
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Workspace
import compose.iot.core.readValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DevicesDiscoveryTest {
    @Test
    fun nestedAndLiteralKeysStayDistinctOnLaterReports() {
        val sample = """{"a.b":1,"a":{"b":2},"sensors":[{"air.temp":3},null],"light":true}"""
        val next = """{"a.b":11,"a":{"b":22},"sensors":[{"air.temp":33},null],"light":false}"""
        val fields = discoverFields("esp32", "greenhouse/state", sample).fields
        assertEquals(
            mapOf("1" to "11", "2" to "22", "3" to "33", "true" to "false"),
            fields.associate { it.value to readValue(it.point, next) },
        )
        val light = fields.single { it.control == Control.INDICATOR }
        assertEquals("true", light.point.onValue)
        assertEquals("false", light.point.offValue)
    }

    @Test
    fun sameEntityAcrossServersGetsSeparateMappingsAndNoDuplicateInsideOneServer() {
        val first = Source(name = "A", protocol = Protocol.HA, url = "https://ha-a.local")
        val second = Source(name = "B", protocol = Protocol.HA, url = "https://ha-b.local")
        val board = Board(name = "开关")
        val entity = Entity("switch.lamp", "灯", "off", "")
        val workspace =
            Workspace(sources = listOf(first, second), boards = listOf(Board(name = "首页"), board))
                .addEntity(first, entity, null, null)
                .addEntity(second, entity, null, board.id)
        assertSame(workspace, workspace.addEntity(second, entity, null, board.id))
        val tile =
            workspace.boards
                .last()
                .tiles
                .single()
        val point = workspace.points.single { it.id == tile.pointId }
        assertEquals(Control.SWITCH, tile.control)
        assertEquals(second, workspace.sourceFor(point))
        assertEquals(first, workspace.sourceFor(workspace.points.single { it.id != point.id }))
        assertEquals("off", readValue(point, """{"state":"off"}"""))
    }
}

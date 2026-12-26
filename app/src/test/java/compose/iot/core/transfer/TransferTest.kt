package compose.iot.core.transfer

import compose.iot.core.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

class TransferTest {
    private val source =
        Source(
            id = "server",
            name = "温室",
            protocol = Protocol.MQTT,
            url = "ssl://broker.local:8883",
            enabled = true,
            clientId = "private-client",
            qos = 1,
            retain = true,
            willTopic = "private-will-topic",
            willPayload = "private-will-content",
        )
    private val device = Device(id = "device", sourceId = source.id, name = "灯")
    private val point =
        Point(
            id = "point",
            deviceId = device.id,
            name = "补光",
            topic = "greenhouse/state",
            path = "light",
            writable = true,
            commandTopic = "greenhouse/set",
            commandField = "light",
            onValue = "on",
            offValue = "off",
            options = listOf("on", "off"),
        )
    private val board =
        Board(
            id = "board",
            name = "首页",
            tiles =
                listOf(
                    Tile(id = "switch", pointId = point.id, control = Control.SWITCH, style = Style.HIGHLIGHT, width = 2),
                    Tile(id = "lamp", pointId = point.id, control = Control.INDICATOR),
                    Tile(id = "camera", pointId = "", control = Control.VIDEO),
                ),
        )
    private val rule = Rule(id = "rule", pointId = point.id, type = RuleType.OFFLINE, threshold = 60.0)
    private val workspace = Workspace(listOf(source), listOf(device), listOf(point), listOf(board), listOf(rule), historyDays = 5, historyLimit = 333)

    private fun rejected(block: () -> Unit) {
        try {
            block()
            fail("Expected invalid configuration to be rejected")
        } catch (_: IllegalArgumentException) {
            // Includes strict serialization errors as well as domain validation errors.
        }
    }

    private fun invalid(file: TransferFile) = rejected { decodeConfig(Json.encodeToString(file).encodeToByteArray()) }

    @Test
    fun restoreRemapsSharedReferencesAndPreservesLayoutWithoutActivation() {
        val file = decodeConfig(exportConfig(workspace, null))
        val plan = planImport(Workspace(), file, emptyMap())
        val result = plan.after
        val server = result.sources.single()
        val lamp = result.devices.single()
        val reading = result.points.single()
        val home = result.boards.single()
        assertTrue(plan.replaceEmptyHome)
        assertEquals(5, result.historyDays)
        assertEquals(333, result.historyLimit)
        assertFalse(server.enabled)
        assertNotEquals(source.clientId, server.clientId)
        assertEquals("", server.willTopic)
        assertEquals("", server.willPayload)
        assertEquals(1, server.qos)
        assertTrue(server.retain)
        assertNotEquals(source.id, server.id)
        assertEquals(server.id, lamp.sourceId)
        assertTrue(lamp.enabled)
        assertEquals(point.copy(id = reading.id, deviceId = lamp.id), reading)
        assertEquals(board.name, home.name)
        assertEquals(listOf(reading.id, reading.id, ""), home.tiles.map { it.pointId })
        assertEquals(board.tiles.map { it.control }, home.tiles.map { it.control })
        assertEquals(2, home.tiles.first().width)
        assertEquals(Style.HIGHLIGHT, home.tiles.first().style)
        assertEquals(rule.copy(id = result.rules.single().id, pointId = reading.id), result.rules.single())
        assertTrue(result.rules.single().enabled)
    }

    @Test
    fun templateOmitsUnrelatedBranchesHostAndPolicyAndCanBindOnAnotherPhone() {
        val other = source.copy(id = "other", name = "private-source")
        val extraDevice = device.copy(id = "extra", sourceId = other.id, name = "private-device")
        val extraPoint = point.copy(id = "extra-point", deviceId = extraDevice.id, topic = "private/topic")
        val local =
            workspace.copy(
                sources = listOf(source, other),
                devices = listOf(device, extraDevice),
                points = listOf(point, extraPoint),
                boards = listOf(board, Board(name = "private-board", tiles = listOf(Tile(pointId = extraPoint.id)))),
            )
        val bytes = exportConfig(local, board.id)
        val text = bytes.decodeToString()
        for (value in listOf("broker.local", "private", "policy", "rules")) assertFalse(text.contains(value))
        val file = decodeQr(requireNotNull(qrContent(bytes)))
        assertTrue(file.template)
        assertEquals(listOf(source.id), file.sources.map { it.id })
        assertEquals(listOf(board), file.boards)
        rejected { planImport(Workspace(), file, emptyMap()) }
        val binding = mapOf(source.id to Binding(address = "ssl://mine.local:8883"))
        val added = planImport(Workspace(), file, binding).after.sources.single()
        assertEquals("ssl://mine.local:8883", added.url)
        assertFalse(added.enabled)
        val existing = source.copy(id = "local", url = "ssl://different.local:1883")
        val base = Workspace(sources = listOf(existing))
        val merged = planImport(base, file, mapOf(source.id to Binding(existingId = existing.id))).after
        assertEquals(listOf(existing), merged.sources)
        assertEquals(existing.id, merged.devices.single().sourceId)
        assertFalse(merged.devices.single().enabled)
    }

    @Test
    fun collisionsAreVisibleAndNeverOverwriteLocalDataOrSettings() {
        val file = decodeConfig(exportConfig(workspace, null))
        val base = workspace.copy(historyDays = 10, historyLimit = 200)
        val plan = planImport(base, file, mapOf(source.id to Binding(existingId = source.id)))
        assertTrue(plan.conflicts.any { it.contains(board.name) })
        assertTrue(plan.conflicts.any { it.contains(point.topic) })
        val merged = plan.after
        assertEquals(base.sources, merged.sources)
        assertEquals(device, merged.devices.first())
        assertFalse(merged.devices.last().enabled)
        assertEquals(rule, merged.rules.first())
        assertFalse(merged.rules.last().enabled)
        assertEquals(board, merged.boards.first())
        assertNotEquals(board.name, merged.boards.last().name)
        assertNotEquals(board.id, merged.boards.last().id)
        assertNotEquals(point.id, merged.points.last().id)
        assertEquals(
            merged.points.last().id,
            merged.boards
                .last()
                .tiles
                .first()
                .pointId,
        )
        assertEquals(merged.points.last().id, merged.rules.last().pointId)
        assertEquals(10, merged.historyDays)
        assertEquals(200, merged.historyLimit)
        val separate = planImport(base, file, emptyMap()).after
        assertEquals(source, separate.sources.first())
        assertFalse(separate.sources.last().enabled)
        assertNotEquals(source.id, separate.sources.last().id)
        assertEquals(separate.sources.last().id, separate.devices.last().sourceId)
    }

    @Test
    fun exportsNeverCopyCredentialBearingUrlsWillOrPastedSecrets() {
        val server = source.copy(url = "ssl://alice:private-pass@broker.local:8883/private-path?token=private-token#private-fragment")
        val bytes = exportConfig(workspace.copy(sources = listOf(server)), null)
        val text = bytes.decodeToString()
        for (value in listOf("private", "alice", "willTopic", "willPayload", "clientId", "password", "token", "readings", "history")) {
            assertFalse(text.contains(value, ignoreCase = true))
        }
        assertEquals(source.url, decodeConfig(bytes).sources.single().url)
        for (unsafe in listOf(
            point.copy(buttonValue = """{"access_token":"abcdef"}"""),
            point.copy(commandField = "password", onValue = "secret"),
            point.copy(name = "设备 https://a:b@host/path"),
            point.copy(options = listOf("Bearer xyz")),
        )) {
            rejected { exportConfig(workspace.copy(points = listOf(unsafe)), null) }
        }
    }

    @Test
    fun malformedAndOverreachingArchivesAreRejectedBeforePlanning() {
        val file = decodeConfig(exportConfig(workspace, null))
        val spec = file.sources.single()
        invalid(file.copy(version = file.version + 1))
        invalid(file.copy(sources = listOf(spec, spec)))
        invalid(file.copy(sources = listOf(spec.copy(url = "ssl://user:pwd@host:8883"))))
        invalid(file.copy(points = listOf(point.copy(topic = "greenhouse/#"))))
        invalid(file.copy(points = listOf(point.copy(step = 0f))))
        invalid(file.copy(points = listOf(point.copy(deviceId = "orphan"))))
        invalid(file.copy(boards = listOf(board.copy(tiles = listOf(Tile(pointId = "orphan"))))))
        invalid(file.copy(boards = listOf(board.copy(tiles = board.tiles + board.tiles.first()))))
        invalid(file.copy(rules = listOf(rule.copy(threshold = -1.0))))
        invalid(file.copy(policy = HistoryPolicy(1, Int.MAX_VALUE)))
        val template = decodeConfig(exportConfig(workspace, board.id))
        invalid(template.copy(points = listOf(point, point.copy(id = "hidden"))))
        val json = Json.encodeToString(file)
        rejected { decodeConfig(json.replace("\"protocol\":", "\"enabled\":true,\"protocol\":").encodeToByteArray()) }
        rejected { decodeConfig(json.replaceFirst("{", "{\"password\":\"unsafe\",").encodeToByteArray()) }
    }

    @Test
    fun haPathsAreNotSharedAndOnlyValidEntityIdsCanBeRestored() {
        val ha = source.copy(protocol = Protocol.HA, url = "https://ha.local:8123/proxy/private-path")
        val entity = point.copy(topic = "light.greenhouse", path = "state", commandTopic = "switch.greenhouse", commandField = "")
        val file = decodeConfig(exportConfig(workspace.copy(sources = listOf(ha), points = listOf(entity)), null))
        assertEquals("https://ha.local:8123", file.sources.single().url)
        invalid(file.copy(points = listOf(entity.copy(topic = "../services/light"))))
        invalid(file.copy(points = listOf(entity.copy(commandTopic = "different/target"))))
        val userUrl = "https://home.local/ha"
        val restored = planImport(Workspace(), file, mapOf(ha.id to Binding(address = userUrl))).after
        assertEquals(userUrl, restored.sources.single().url)
        assertFalse(restored.sources.single().enabled)
        assertEquals(entity.topic, restored.points.single().topic)
        assertEquals(entity.commandTopic, restored.points.single().commandTopic)
    }

    @Test
    fun importingOldMixedBackupKeepsOnlyRealSourcesAndTheirTiles() {
        val original = decodeConfig(exportConfig(workspace, null))
        val mixed =
            original.copy(
                sources = listOf(original.sources.single().copy(id = "old", url = "")) + original.sources,
                devices = original.devices + device.copy(id = "retired", sourceId = "old"),
                points = original.points + point.copy(id = "obsolete", deviceId = "retired"),
                boards = listOf(board.copy(tiles = board.tiles + Tile(pointId = "obsolete"))),
                rules = original.rules + rule.copy(id = "old-rule", pointId = "obsolete"),
            )

        fun legacyBytes(file: TransferFile) = Json.encodeToString(file).replaceFirst("\"protocol\":\"MQTT\"", "\"protocol\":\"DEMO\"").encodeToByteArray()

        assertEquals(original, decodeConfig(legacyBytes(mixed)))
        val oldBoard = Board(name = "旧面板", tiles = listOf(Tile(pointId = "obsolete")))
        val realWithoutBoard = decodeConfig(legacyBytes(mixed.copy(boards = listOf(oldBoard))))
        assertEquals(original.sources, realWithoutBoard.sources)
        assertTrue(
            realWithoutBoard.boards
                .single()
                .tiles
                .isEmpty(),
        )
        val videoOnly = decodeConfig(legacyBytes(original))
        assertEquals(
            Control.VIDEO,
            videoOnly.boards
                .single()
                .tiles
                .single()
                .control,
        )
        val noVideo = board.copy(tiles = board.tiles.filterNot { it.control == Control.VIDEO })
        rejected { decodeConfig(legacyBytes(original.copy(boards = listOf(noVideo)))) }
    }

    @Test
    fun templateRequiresValidAddressOrMatchingLocalProtocolBeforeImport() {
        val template = decodeConfig(exportConfig(workspace, board.id))
        val spec = template.sources.single()
        val local = source.copy(id = "local", protocol = Protocol.HA, url = "https://ha.local")
        val base = Workspace(sources = listOf(local))
        for (binding in listOf(
            Binding(),
            Binding(existingId = local.id),
            Binding(existingId = "deleted"),
            Binding(address = "ssl://broker.local"),
            Binding(address = "ssl://user:password@broker.local:8883"),
            Binding(address = "https://ha.local"),
        )) {
            assertNotNull(spec.bindingIssue(binding, base.sources))
            rejected { planImport(base, template, mapOf(spec.id to binding)) }
        }
        val input = Binding(address = "  tcp://server.local:1883 ")
        assertNull(spec.bindingIssue(input, base.sources))
        val result = planImport(base, template, mapOf(spec.id to input)).after
        assertEquals("tcp://server.local:1883", result.sources.last().url)
        assertFalse(result.sources.last().enabled)
    }

    @Test
    fun restoringTheEmptyHomeDoesNotReportAnInternalIdCollision() {
        val empty = Workspace()
        val file = decodeConfig(exportConfig(empty, null))
        val plan = planImport(empty, file, emptyMap())
        assertTrue(plan.replaceEmptyHome)
        assertEquals(
            "首页",
            plan.after.boards
                .single()
                .name,
        )
        assertNotEquals(
            empty.boards.single().id,
            plan.after.boards
                .single()
                .id,
        )
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test
    fun invalidImportDoesNotBecomeAnEmptyWorkspace() {
        for (text in listOf("", "  ", "\uFEFF\n", "{}", "[]", "AIOT1:abc")) {
            rejected { decodeConfig(text.encodeToByteArray()) }
        }
        rejected { decodeQr("AIOT1:") }
        rejected { decodeQr("https://example.org/") }
        val bytes = exportConfig(workspace, null)
        val file = readConfigBytes(bytes.inputStream())
        assertEquals(decodeConfig(file), decodeQr(requireNotNull(qrContent(file))))
    }

    @Test
    fun limitsApplyToRawStreamsNestedDocumentsAndInflatedQrPayloads() {
        val oversized = ByteArray(1024 * 1024 + 1) { 32 }
        rejected { readConfigBytes(oversized.inputStream()) }
        rejected { decodeConfig(oversized) }
        rejected { decodeConfig("[".repeat(20000).encodeToByteArray()) }
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { it.write(oversized) }
        val code = "AIOT1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed.toByteArray())
        assertTrue(code.length < 2000)
        try {
            decodeQr(code)
            fail("Oversized inflated content must not reach JSON decoding")
        } catch (error: TransferIssue) {
            assertTrue(error.message.orEmpty().contains("1 MiB"))
        }
        assertNull(qrContent(kotlin.random.Random(42).nextBytes(8192)))
    }
}

package compose.iot.ui.v2

import compose.iot.core.Board
import compose.iot.core.Protocol
import compose.iot.core.Source
import compose.iot.core.Workspace
import compose.iot.core.transfer.TransferIssue
import compose.iot.core.transfer.decodeQr
import compose.iot.core.transfer.exportConfig
import compose.iot.core.transfer.qrContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ConfigQrTest {
    @Test
    fun whiteBorderSurroundsTheEntireScannableConfig() {
        val source = Source(id = "server", name = "温室", protocol = Protocol.MQTT, url = "ssl://broker.local:8883")
        val workspace = Workspace(sources = listOf(source), boards = listOf(Board(id = "home", name = "首页")))
        val matrix = requireNotNull(configQrMatrix(exportConfig(workspace, null)))
        val (left, top, width, height) = matrix.enclosingRectangle
        // The first black run is the seven-module top edge of the finder pattern.
        var finder = 0
        while (matrix[left + finder, top]) finder++
        val quiet = 4 * finder / 7
        assertTrue(left >= quiet && top >= quiet)
        assertTrue(matrix.width - left - width >= quiet && matrix.height - top - height >= quiet)
        val image = ByteArray(matrix.width * matrix.height) { if (matrix[it % matrix.width, it / matrix.width]) 0 else -1 }
        val text = decodeQrLuminance(image, matrix.width, matrix.height)
        assertEquals("温室", decodeQr(text).sources.single().name)
    }

    @Test
    fun denseCodeSurvivesFractionalResizingAndRotationInsideAFullScreenshot() {
        val bytes = Random(123).nextBytes(1450)
        val matrix = requireNotNull(configQrMatrix(bytes))
        val width = 2400
        val height = 1080
        val image = ByteArray(width * height) { 48 }
        val side = 787
        for (y in 0 until side) {
            for (x in 0 until side) {
                val black = matrix[y * matrix.width / side, matrix.height - 1 - x * matrix.height / side]
                image[(y + 147) * width + x + 640] = if (black) 0 else -1
            }
        }
        assertEquals(qrContent(bytes), decodeQrLuminance(image, width, height))
    }

    @Test
    fun oversizedConfigNeverProducesAPartialCode() {
        assertNull(configQrMatrix(Random(42).nextBytes(8192)))
        assertNull(configQrMatrix(ByteArray(1024 * 1024 + 1)))
    }

    @Test
    fun blankImageIsNotAConfiguration() {
        assertThrows(TransferIssue::class.java) { decodeQrLuminance(ByteArray(320 * 240) { -1 }, 320, 240) }
    }

    @Test
    fun photoSamplingKeepsScreenshotDetailAndRejectsInvalidBoundsBeforeAllocation() {
        assertEquals(1, qrSampleSize(1440, 3200))
        assertTrue(qrSampleSize(8000, 6000) >= 4)
        assertThrows(TransferIssue::class.java) { qrSampleSize(-1, -1) }
        assertThrows(TransferIssue::class.java) { qrSampleSize(10000, 10000) }
        assertThrows(TransferIssue::class.java) { qrSampleSize(Int.MAX_VALUE, 100) }
    }
}

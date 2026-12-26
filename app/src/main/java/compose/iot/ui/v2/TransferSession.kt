package compose.iot.ui.v2

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import compose.iot.core.AppHub
import compose.iot.core.Board
import compose.iot.core.transfer.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal enum class ExportAction { SAVE, SHARE, QR }

internal sealed interface TransferStep {
    data object Home : TransferStep

    data class Code(
        val image: ImageBitmap,
        val label: String,
        val saved: Boolean = false,
    ) : TransferStep

    data class Review(
        val file: TransferFile,
        val bindings: Map<String, Binding>,
        val plan: ImportPlan? = null,
    ) : TransferStep

    class Imported(
        val board: Board,
        val count: Int,
        val newSources: Int,
    ) : TransferStep
}

// Keep documents and decoded configurations in memory, never in routes or the saved-state Bundle.
internal class TransferSession(
    private val hub: AppHub,
) : ViewModel() {
    var step by mutableStateOf<TransferStep>(TransferStep.Home)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var outputIntent by mutableStateOf<Intent?>(null)
        private set
    private var pending: TransferDocument? = null

    fun back() {
        if (busy) return
        val current = step
        step =
            if (current is TransferStep.Review && current.plan != null && current.file.sources.isNotEmpty()) {
                current.copy(plan = null)
            } else {
                TransferStep.Home
            }
    }

    fun dismissError() {
        error = null
    }

    fun fail(message: String) {
        error = message
    }

    private fun run(
        message: String,
        block: suspend () -> Unit,
    ) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                block()
            } catch (issue: TransferIssue) {
                error = issue.message ?: message
            } catch (_: SecurityException) {
                error = "没有访问权限，请重新选择"
            } catch (_: IOException) {
                error = message
            } catch (_: IllegalArgumentException) {
                // Never echo untrusted JSON, addresses or QR payloads in the error message.
                error = message
            } finally {
                busy = false
            }
        }
    }

    fun export(
        context: Context,
        boardId: String?,
        action: ExportAction,
    ) {
        val config = hub.config.value
        run("导出失败，请检查配置") {
            val bytes = withContext(Dispatchers.Default) { exportConfig(config, boardId) }
            if (action == ExportAction.QR) {
                val image = withContext(Dispatchers.Default) { configQrImage(bytes) }
                if (image == null) throw TransferIssue("配置超过二维码容量，请改用 JSON 文件")
                val label = if (boardId == null) "完整备份" else config.boards.first { it.id == boardId }.name
                step = TransferStep.Code(image, label)
            } else {
                deliver(context, TransferDocument.json(bytes, boardId != null), action == ExportAction.SHARE)
            }
        }
    }

    fun exportImage(
        context: Context,
        share: Boolean,
    ) {
        val code = step as? TransferStep.Code ?: return
        run("无法生成二维码图片") {
            val document = withContext(Dispatchers.Default) { TransferDocument.png(code.image) }
            deliver(context, document, share)
        }
    }

    private suspend fun deliver(
        context: Context,
        document: TransferDocument,
        share: Boolean,
    ) {
        if (share) {
            outputIntent = withContext(Dispatchers.IO) { document.shareIntent(context) }
        } else {
            pending = document
            outputIntent = document.createIntent()
        }
    }

    fun launchOutput(launch: (Intent) -> Unit) {
        val intent = outputIntent ?: return
        outputIntent = null
        try {
            launch(intent)
        } catch (_: ActivityNotFoundException) {
            pending = null
            error = "找不到可处理此操作的应用"
        } catch (_: SecurityException) {
            pending = null
            error = "无法访问所选应用"
        }
    }

    fun finishSave(
        context: Context,
        uri: Uri?,
    ) {
        val document = pending
        pending = null
        if (uri == null) return
        run("保存失败，请检查存储空间和文件权限") {
            if (document == null) throw TransferIssue("导出已中断，请重试")
            withContext(Dispatchers.IO) { document.write(context.contentResolver, uri) }
            val current = step
            if (current is TransferStep.Code) {
                step = current.copy(saved = true)
            } else {
                hub.notify("配置已导出")
            }
        }
    }

    fun loadFile(
        context: Context,
        uri: Uri,
    ) = load("无法读取配置，请检查 JSON 格式和版本") {
        readTransferDocument(context.contentResolver, uri)
    }

    fun loadImage(
        context: Context,
        uri: Uri,
    ) = load("无法读取配置二维码") {
        decodeQr(readQrImage(context.contentResolver, uri))
    }

    fun loadCode(text: String) = load("二维码已损坏或版本不兼容") { decodeQr(text) }

    private fun load(
        message: String,
        read: () -> TransferFile,
    ) {
        run(message) {
            val file = withContext(Dispatchers.IO) { read() }
            val bindings = file.sources.associate { it.id to Binding(address = it.url) }
            val review = TransferStep.Review(file, bindings)
            step = if (file.sources.isEmpty()) prepare(review) else review
        }
    }

    fun changeBinding(
        id: String,
        binding: Binding,
    ) {
        val review = step as? TransferStep.Review ?: return
        if (!busy && review.plan == null) step = review.copy(bindings = review.bindings + (id to binding))
    }

    private suspend fun prepare(review: TransferStep.Review): TransferStep.Review {
        val before = hub.config.value
        val plan = withContext(Dispatchers.Default) { planImport(before, review.file, review.bindings) }
        return review.copy(plan = plan)
    }

    fun advance() {
        val review = step as? TransferStep.Review ?: return
        val plan = review.plan
        if (plan == null) {
            run("无法生成导入预览") { step = prepare(review) }
            return
        }
        run("导入失败，请重试") {
            if (!hub.commitImport(plan)) {
                step = if (review.file.sources.isEmpty()) prepare(review) else review.copy(plan = null)
                throw TransferIssue("本机配置已更改，请重新确认")
            }
            val count = review.file.boards.size
            val board = plan.after.boards[plan.after.boards.size - count]
            step = TransferStep.Imported(board, count, plan.after.sources.size - plan.before.sources.size)
        }
    }
}

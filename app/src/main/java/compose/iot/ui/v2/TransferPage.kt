package compose.iot.ui.v2

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import compose.iot.core.Hub
import compose.iot.core.transfer.*
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.OptionPicker
import compose.iot.ui.design.AppArrowPreference
import compose.iot.ui.design.AppButton
import compose.iot.ui.design.AppCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.IOException

private const val JSON_MIME = "application/json"

// Keep large documents out of the saved-state Bundle, including during scanner/picker rotations.
private class TransferSession : ViewModel() {
    var pending: ByteArray? = null
    var incoming by mutableStateOf<TransferFile?>(null)
    var bindings by mutableStateOf<Map<String, Binding>>(emptyMap())
    var plan by mutableStateOf<ImportPlan?>(null)
    var reviewError by mutableStateOf<String?>(null)

    fun closeReview() {
        incoming = null
        bindings = emptyMap()
        plan = null
        reviewError = null
    }
}

@Composable
fun TransferPage(hub: Hub) {
    val config by hub.config.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = viewModel { TransferSession() }
    var busy by remember { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }

    fun runAction(
        error: String,
        report: (String) -> Unit = hub::notify,
        action: suspend () -> Unit,
    ) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (issue: TransferIssue) {
                report(issue.message ?: error)
            } catch (_: ActivityNotFoundException) {
                report("找不到可处理此操作的应用")
            } catch (_: SecurityException) {
                report("无访问权限，请重新授权或选择其他文件")
            } catch (_: IOException) {
                report(error)
            } catch (_: IllegalArgumentException) {
                // Serialization errors can quote untrusted input. Never surface or log them.
                report(error)
            } finally {
                busy = false
            }
        }
    }

    val create =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON_MIME)) { uri ->
            val bytes = session.pending
            session.pending = null
            if (uri != null) {
                runAction("写入失败，请检查目标文件与可用空间") {
                    if (bytes == null) throw TransferIssue("导出已中断，请重试")
                    withContext(Dispatchers.IO) {
                        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw IOException()
                        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                        output.use { it.write(bytes) }
                    }
                    hub.notify("配置已导出")
                }
            }
        }
    val open =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runAction("无法读取配置，请检查 JSON 格式和版本") {
                    session.incoming =
                        withContext(Dispatchers.IO) {
                            if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw IOException()
                            val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                            decodeConfig(input.use(::readConfigBytes))
                        }
                }
            }
        }
    val scan =
        rememberLauncherForActivityResult(ScanContract()) { result ->
            val content = result.contents
            if (content != null) {
                runAction("二维码数据损坏或版本不兼容") {
                    session.incoming = withContext(Dispatchers.Default) { decodeQr(content) }
                }
            }
        }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (!allowed) {
                hub.notify("扫码需要相机权限，也可从文件导入")
            } else {
                runAction("无法启动相机，请改用文件导入") {
                    scan.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("扫描 AIoT 配置二维码")
                            .setBeepEnabled(false)
                            .setOrientationLocked(false),
                    )
                }
            }
        }

    val incoming = session.incoming
    if (incoming != null) {
        TransferReview(
            file = incoming,
            config = config,
            bindings = session.bindings,
            change = { id, binding -> session.bindings = session.bindings + (id to binding) },
            plan = session.plan,
            busy = busy,
            error = session.reviewError,
            dismissError = { session.reviewError = null },
            cancel = { if (session.plan != null) session.plan = null else session.closeReview() },
            preview = {
                val before = hub.config.value
                val bindings = session.bindings
                runAction("配置无效，未导入", report = { session.reviewError = it }) {
                    session.plan = withContext(Dispatchers.Default) { planImport(before, incoming, bindings) }
                }
            },
            confirm = { plan ->
                if (hub.config.value !== plan.before) {
                    session.plan = null
                    session.reviewError = "本机配置已更改，请重新检查冲突"
                } else {
                    hub.edit { current -> if (current === plan.before) plan.after else current }
                    session.closeReview()
                    hub.notify("已导入配置，请在设备页核对并启用")
                }
            },
        )
    }

    fun export(block: suspend (ByteArray) -> Unit) {
        val snapshot = hub.config.value
        val boardId = selectedId
        runAction("导出失败，请检查配置") {
            block(withContext(Dispatchers.Default) { exportConfig(snapshot, boardId) })
        }
    }

    val choices =
        remember(config.boards) {
            buildList {
                add("完整备份")
                config.boards.forEach { add("面板模板 · ${it.name}") }
            }
        }
    val selected = selectedId?.let { id -> config.boards.find { it.id == id } }
    val selection =
        when {
            selectedId == null -> choices.first()
            selected == null -> "面板已删除，请重新选择"
            else -> "面板模板 · ${selected.name}"
        }
    val idle = !busy && incoming == null
    val ready = idle && (selectedId == null || selected != null)
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppCard(Modifier.fillMaxWidth()) {
            Text("导出配置", Modifier.padding(start = 16.dp, top = 16.dp), style = MiuixTheme.textStyles.title4)
            if (idle) {
                OptionPicker("导出范围", selection, choices, framed = false) { index ->
                    selectedId = if (index == 0) null else config.boards[index - 1].id
                }
            } else {
                BasicComponent(title = "导出范围", summary = selection, enabled = false)
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (selectedId == null) {
                    DeviceHint("全部数据源、设备、数据点、面板、告警与保留策略。地址只保留协议、主机和端口。")
                } else {
                    DeviceHint("只包含所选面板、布局和引用的设备与数据点，不含服务器地址或告警。")
                }
                DeviceHint("不含登录凭据、遗嘱、视频地址或历史。名称、主题和控制值会保留，请先确认其中没有私密内容。")
                AppButton(
                    onClick = {
                        export { bytes ->
                            session.pending = bytes
                            create.launch(if (selectedId == null) "AIoT-backup.json" else "AIoT-board.json")
                        }
                    },
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text("导出 JSON 文件") }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            AppArrowPreference(
                title = "分享文件",
                onClick = {
                    export { bytes ->
                        val intent = withContext(Dispatchers.IO) { shareIntent(context, bytes) }
                        context.startActivity(Intent.createChooser(intent, "分享配置"))
                    }
                },
                enabled = ready,
            )
            AppArrowPreference(
                title = "显示二维码",
                onClick = {
                    export { bytes ->
                        qr = withContext(Dispatchers.Default) { qrImage(bytes) }
                        if (qr == null) hub.notify("超出二维码容量，请改用分享文件或导出 JSON")
                    }
                },
                enabled = ready,
            )
        }
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("恢复与导入", style = MiuixTheme.textStyles.title4)
                DeviceHint("选择 AIoT 配置文件（最多 1 MiB）或扫描二维码。先绑定数据源、查看冲突，确认后才会写入。")
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            AppArrowPreference(
                title = "选择文件",
                onClick = { runAction("无法选择文件") { open.launch(arrayOf("*/*")) } },
                enabled = idle,
            )
            AppArrowPreference(
                title = "扫码导入",
                onClick = { runAction("无法请求相机权限") { camera.launch(Manifest.permission.CAMERA) } },
                enabled = idle,
            )
        }
        if (busy && incoming == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    qr?.let { image ->
        ActionDialog(title = "配置二维码", onDismiss = { qr = null }, confirmText = "关闭") {
            // A scrollable dialog must still show the whole code at once, including in landscape.
            val maxSide = LocalWindowInfo.current.containerDpSize.height * 0.4f
            Image(
                image,
                "在另一台设备使用扫码导入",
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = maxSide)
                    .fillMaxWidth()
                    .aspectRatio(1f),
                filterQuality = FilterQuality.None,
            )
            DeviceHint("在另一台设备使用“扫码导入”。仅向可信的人展示。")
        }
    }
}

private fun shareIntent(
    context: Context,
    bytes: ByteArray,
): Intent {
    val folder = File(context.cacheDir, "transfer")
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException()
    val cutoff = System.currentTimeMillis() - 86_400_000L
    folder.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    val file = File.createTempFile("AIoT-", ".json", folder)
    file.writeBytes(bytes)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.transfer", file)
    return Intent(Intent.ACTION_SEND).apply {
        type = JSON_MIME
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("AIoT", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private fun qrImage(bytes: ByteArray): ImageBitmap? {
    val content = qrContent(bytes) ?: return null
    val matrix =
        try {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
        } catch (_: WriterException) {
            return null
        }
    val size = matrix.width
    val pixels = IntArray(size * size) { if (matrix[it % size, it / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565).asImageBitmap()
}

package compose.iot.ui.v2

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import compose.iot.core.AppHub
import compose.iot.core.Workspace
import compose.iot.ui.components.ActionDialog
import compose.iot.ui.components.ChoiceSheet
import compose.iot.ui.design.*
import compose.iot.ui.theme.LocalAppearance
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Serializable
internal data class TransferRoute(
    val importing: Boolean,
)

@Composable
internal fun TransferPage(
    hub: AppHub,
    importing: Boolean,
    onBack: () -> Unit,
    onOpenBoard: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val session = viewModel { TransferSession(hub) }
    val config by hub.config.collectAsStateWithLifecycle()
    var importTab by rememberSaveable { mutableStateOf(importing) }
    var boardId by rememberSaveable { mutableStateOf<String?>(null) }
    var denied by rememberSaveable { mutableStateOf(false) }

    fun launch(action: () -> Unit) {
        try {
            action()
        } catch (_: ActivityNotFoundException) {
            session.fail("未找到可用应用")
        } catch (_: SecurityException) {
            session.fail("没有访问权限")
        }
    }

    val save =
        rememberLauncherForActivityResult(StartActivityForResult()) { result ->
            val uri = result.data?.data
            session.finishSave(app, uri.takeIf { result.resultCode == Activity.RESULT_OK })
            if (result.resultCode == Activity.RESULT_OK && uri == null) session.fail("未取得保存位置，请重新选择")
        }
    val file =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) session.loadFile(app, uri)
        }
    val photo =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) session.loadImage(app, uri)
        }
    val scan =
        rememberLauncherForActivityResult(StartActivityForResult()) { result ->
            when (result.resultCode) {
                Activity.RESULT_OK -> {
                    val text = result.data?.getStringExtra(ConfigScannerActivity.EXTRA_CODE)
                    if (text == null) session.fail("未获取二维码内容") else session.loadCode(text)
                }

                Activity.RESULT_FIRST_USER -> {
                    session.fail("无法打开相机，请检查权限或从图片导入")
                }
            }
        }

    fun startScan() = launch { scan.launch(Intent(context, ConfigScannerActivity::class.java)) }
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) { granted ->
            if (granted) startScan() else denied = true
        }
    LaunchedEffect(session.outputIntent) {
        session.launchOutput { intent ->
            if (intent.action == Intent.ACTION_CREATE_DOCUMENT) save.launch(intent) else context.startActivity(intent)
        }
    }

    val step = session.step
    val busy = session.busy

    fun back() {
        if (busy) return
        if (step == TransferStep.Home) onBack() else session.back()
    }
    BackHandler(busy || step != TransferStep.Home || !LocalAppearance.current.predictiveBack, ::back)
    val title =
        when (step) {
            TransferStep.Home -> "导入与导出"
            is TransferStep.Code -> "配置二维码"
            is TransferStep.Review -> if (step.plan == null) "绑定数据源" else "确认导入"
            is TransferStep.Imported -> "导入完成"
        }
    EditorPage(title, ::back) { compact ->
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (step) {
            TransferStep.Home -> {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppTabs(listOf("导入", "导出"), if (importTab) 0 else 1, { if (!busy) importTab = it == 0 })
                    if (importTab) {
                        ImportOptions(
                            enabled = !busy,
                            chooseFile = { launch { file.launch(arrayOf("application/json", "text/json", "text/plain", "application/octet-stream")) } },
                            chooseImage = { launch { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } },
                            scan = {
                                if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                    startScan()
                                } else {
                                    launch { permission.launch(Manifest.permission.CAMERA) }
                                }
                            },
                        )
                    } else {
                        ExportOptions(config, boardId, { boardId = it }, !busy) { session.export(app, boardId, it) }
                    }
                }
            }

            is TransferStep.Code -> {
                QrPreview(step, !busy) { share -> session.exportImage(app, share) }
            }

            is TransferStep.Review -> {
                TransferReview(step, config, busy, compact, session::changeBinding, session::advance)
            }

            is TransferStep.Imported -> {
                ImportResult(step, onDone = onBack) {
                    app.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit { putString("selected_board_id", step.board.id) }
                    onOpenBoard()
                }
            }
        }
    }
    if (denied) {
        ActionDialog(
            title = "未开启相机权限",
            onDismiss = { denied = false },
            confirmText = "去设置",
            cancelText = "取消",
            onConfirm = {
                denied = false
                launch { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
            },
        ) { Text("也可从图片或文件导入。") }
    }
    session.error?.let { message ->
        ActionDialog(title = "操作未完成", onDismiss = session::dismissError, confirmText = "知道了") { Text(message) }
    }
}

@Composable
private fun ImportOptions(
    enabled: Boolean,
    chooseFile: () -> Unit,
    chooseImage: () -> Unit,
    scan: () -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        AppEntry("选择 JSON 文件", MiuixIcons.File, "≤ 1 MiB", enabled, chooseFile)
        HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp))
        AppEntry("扫码导入", MiuixIcons.Scan, enabled = enabled, onClick = scan)
        HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp))
        AppEntry("从图片识别", MiuixIcons.Album, enabled = enabled, onClick = chooseImage)
    }
}

@Composable
private fun ExportOptions(
    config: Workspace,
    boardId: String?,
    select: (String?) -> Unit,
    enabled: Boolean,
    export: (ExportAction) -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val boards = config.boards
    val index = boards.indexOfFirst { it.id == boardId }
    val ready = enabled && (boardId == null || index >= 0)
    SectionHeading("导出范围")
    AppCard(Modifier.fillMaxWidth()) {
        AppRadioOption("完整备份", boardId == null, { select(null) }, enabled = enabled)
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        AppRadioOption(
            "面板模板",
            boardId != null,
            { choosing = true },
            summary = if (boardId == null) null else boards.getOrNull(index)?.name ?: "请重新选择面板",
            enabled = enabled,
        )
    }
    SectionHeading("导出方式")
    AppCard(Modifier.fillMaxWidth()) {
        AppEntry("保存 JSON 文件", MiuixIcons.Download, enabled = ready) { export(ExportAction.SAVE) }
        HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp))
        AppEntry("分享文件", MiuixIcons.Share, enabled = ready) { export(ExportAction.SHARE) }
        HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp))
        AppEntry("生成二维码", MiuixIcons.GridView, enabled = ready) { export(ExportAction.QR) }
    }
    DeviceHint(if (boardId == null) "不含凭据、遗嘱、视频地址和历史。分享前请核对主题和控制值。" else "仅含面板和关联配置，不含服务器地址。")
    if (choosing) {
        ChoiceSheet(
            title = "选择面板",
            choices = remember(boards) { boards.map { it.name } },
            selectedIndex = index,
            onDismiss = { choosing = false },
            onSelect = {
                select(boards[it].id)
                choosing = false
            },
            summary = { "${boards[it].tiles.size} 个控件" },
        )
    }
}

@Composable
private fun ColumnScope.QrPreview(
    code: TransferStep.Code,
    enabled: Boolean,
    export: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(code.label, style = MiuixTheme.textStyles.title3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Image(
            bitmap = code.image,
            contentDescription = "AIoT 配置二维码",
            modifier = Modifier.weight(1f).widthIn(max = 460.dp).fillMaxWidth(),
            filterQuality = FilterQuality.None,
        )
        DeviceHint(if (code.saved) "二维码已保存" else "仅向可信的人展示或分享。")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppTextButton("保存图片", { export(false) }, Modifier.weight(1f), enabled = enabled)
            AppTextButton("分享图片", { export(true) }, Modifier.weight(1f), enabled = enabled, colors = ButtonDefaults.textButtonColorsPrimary())
        }
    }
}

@Composable
private fun ImportResult(
    result: TransferStep.Imported,
    onDone: () -> Unit,
    onOpenBoard: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(MiuixIcons.Ok, null, Modifier.size(52.dp), tint = MiuixTheme.colorScheme.primary)
        Text("已导入 ${result.count} 个面板", style = MiuixTheme.textStyles.title2, textAlign = TextAlign.Center)
        if (result.newSources > 0) DeviceHint("${result.newSources} 个新数据源已停用，请在设备页补填凭据并启用。")
        AppTextButton("查看面板", onOpenBoard, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColorsPrimary())
        AppTextButton("完成", onDone, Modifier.fillMaxWidth())
    }
}

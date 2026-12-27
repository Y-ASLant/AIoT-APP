package compose.iot.ui.v2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.BarcodeFormat
import com.google.zxing.ResultPoint
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import compose.iot.ui.theme.AppTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

class ConfigScannerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_CODE = "compose.iot.extra.QR_CODE"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val hasFlash = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        setContent {
            AppTheme {
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = false
                    }
                }
                ScannerScreen(hasFlash, onBack = { finish() }, onResult = ::complete)
            }
        }
    }

    private fun complete(code: String?) {
        if (isFinishing || isDestroyed) return
        if (code == null) setResult(RESULT_FIRST_USER) else setResult(RESULT_OK, Intent().putExtra(EXTRA_CODE, code))
        finish()
    }
}

private val headerHeight = 56.dp
private val guideColor = Color(0xFF69DFCF)

@Composable
private fun ScannerScreen(
    hasFlash: Boolean,
    onBack: () -> Unit,
    onResult: (String?) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val left = insets.getLeft(density, direction)
        val top = insets.getTop(density) + with(density) { headerHeight.roundToPx() }
        val width = constraints.maxWidth - left - insets.getRight(density, direction)
        val height = constraints.maxHeight - top - insets.getBottom(density)
        val side = minOf((width * .78f).toInt(), (height * .86f).toInt(), with(density) { 420.dp.roundToPx() })
        if (side <= 0) return@BoxWithConstraints
        val x = left + (width - side) / 2
        val y = top + (height - side) / 2
        // ZXing fixes the decoder crop when preview starts. Recreate it on a window resize.
        key(constraints, x, y, side) {
            val frame = remember { Rect(x, y, x + side, y + side) }
            val camera = remember { ScanCamera(context, frame, onResult) }
            var torch by remember { mutableStateOf(false) }
            AndroidView(factory = { camera.view }, modifier = Modifier.fillMaxSize())
            LifecycleResumeEffect(camera) {
                camera.start()
                onPauseOrDispose {
                    camera.stop()
                    torch = false
                }
            }
            ScanGuide(frame)
            Box(
                Modifier
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .height(headerHeight)
                    .padding(horizontal = 8.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).size(48.dp)) {
                    Icon(MiuixIcons.Back, "返回", tint = Color.White)
                }
                Text(
                    "扫码导入",
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 52.dp).semantics { heading() },
                    style = MiuixTheme.textStyles.title3,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasFlash) {
                    TorchButton(torch, Modifier.align(Alignment.CenterEnd)) {
                        torch = !torch
                        camera.view.setTorch(torch)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanGuide(frame: Rect) {
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "将二维码对准取景框" }) {
        val corner = Offset(frame.left.toFloat(), frame.top.toFloat())
        val side = frame.width().toFloat()
        clipRect(corner.x, corner.y, corner.x + side, corner.y + side, ClipOp.Difference) {
            drawRect(Color.Black.copy(alpha = .62f))
        }
        drawRect(Color.White.copy(alpha = .55f), corner, Size(side, side), style = Stroke(1.dp.toPx()))
        val pivot = Offset(frame.exactCenterX(), frame.exactCenterY())
        val length = minOf(26.dp.toPx(), side / 6f)
        val stroke = 4.dp.toPx()
        repeat(4) { index ->
            rotate(90f * index, pivot) {
                drawLine(guideColor, corner, corner + Offset(length, 0f), stroke, StrokeCap.Round)
                drawLine(guideColor, corner, corner + Offset(0f, length), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun TorchButton(
    on: Boolean,
    modifier: Modifier,
    toggle: () -> Unit,
) {
    TooltipBox(text = if (on) "关闭手电筒" else "打开手电筒", modifier = modifier) {
        IconButton(
            onClick = toggle,
            backgroundColor = if (on) MiuixTheme.colorScheme.primary else Color.Black.copy(alpha = .32f),
            modifier =
                Modifier.size(48.dp).semantics {
                    contentDescription = "手电筒"
                    stateDescription = if (on) "已开启" else "已关闭"
                },
        ) {
            val tint = if (on) MiuixTheme.colorScheme.onPrimary else Color.White
            Canvas(Modifier.size(24.dp)) {
                val outline =
                    Path().apply {
                        moveTo(6.dp.toPx(), 3.dp.toPx())
                        lineTo(18.dp.toPx(), 3.dp.toPx())
                        lineTo(18.dp.toPx(), 7.dp.toPx())
                        lineTo(15.dp.toPx(), 11.dp.toPx())
                        lineTo(15.dp.toPx(), 21.dp.toPx())
                        lineTo(9.dp.toPx(), 21.dp.toPx())
                        lineTo(9.dp.toPx(), 11.dp.toPx())
                        lineTo(6.dp.toPx(), 7.dp.toPx())
                        close()
                    }
                drawPath(outline, tint, style = Stroke(1.8.dp.toPx()))
                drawLine(tint, Offset(6.dp.toPx(), 7.dp.toPx()), Offset(18.dp.toPx(), 7.dp.toPx()), 1.8.dp.toPx())
                drawCircle(tint, 1.dp.toPx(), Offset(center.x, 14.dp.toPx()))
            }
        }
    }
}

private class ScanCamera(
    context: Context,
    frame: Rect,
    private val onResult: (String?) -> Unit,
) : BarcodeCallback,
    CameraPreview.StateListener {
    val view =
        object : BarcodeView(context) {
            override fun calculateFramingRect(
                container: Rect,
                surface: Rect,
            ) = frame
        }.apply {
            decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
            addStateListener(this@ScanCamera)
            keepScreenOn = true
        }

    private var lastFrame = 0L
    private val watchdog = Runnable { checkCamera() }

    private fun hasPermission() = view.context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (!hasPermission()) return onResult(null)
        lastFrame = SystemClock.uptimeMillis()
        view.postDelayed(watchdog, FRAME_TIMEOUT_MS)
        try {
            view.decodeSingle(this)
            view.resume()
        } catch (_: SecurityException) {
            onResult(null)
        }
    }

    fun stop() {
        view.removeCallbacks(watchdog)
        view.stopDecoding()
        view.pause()
        view.setTorch(false)
    }

    // previewStarted only means the camera thread was asked to start; it may never deliver frames.
    private fun checkCamera() {
        val remaining = FRAME_TIMEOUT_MS - (SystemClock.uptimeMillis() - lastFrame)
        if (remaining <= 0 || !hasPermission()) onResult(null) else view.postDelayed(watchdog, remaining)
    }

    override fun possibleResultPoints(resultPoints: List<ResultPoint>) {
        // ZXing posts this after every decoded frame, including frames without a QR code.
        lastFrame = SystemClock.uptimeMillis()
    }

    override fun barcodeResult(result: BarcodeResult) {
        val code = result.text
        if (code.isNullOrEmpty()) {
            // decodeSingle stops immediately after this callback returns.
            view.post { if (view.isPreviewActive) view.decodeSingle(this) }
        } else {
            onResult(if (hasPermission()) code else null)
        }
    }

    override fun cameraError(error: Exception) = onResult(null)

    override fun previewSized() = Unit

    override fun previewStarted() = Unit

    override fun previewStopped() = Unit

    override fun cameraClosed() = Unit

    private companion object {
        const val FRAME_TIMEOUT_MS = 6_000L
    }
}

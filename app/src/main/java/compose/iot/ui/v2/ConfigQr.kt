package compose.iot.ui.v2

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.ResultPointCallback
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GridSampler
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.detector.Detector
import compose.iot.core.transfer.TransferIssue
import compose.iot.core.transfer.ensureTransfer
import compose.iot.core.transfer.qrContent
import java.io.IOException
import java.io.InputStream

private const val QR_SIDE = 1280
private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
private const val MAX_DECODE_PIXELS = 5_000_000L
private const val IMAGE_ERROR = "无法读取图片，请重新选择"
private const val IMAGE_TOO_LARGE = "图片过大，请裁剪后重试"
private const val NO_QR = "未识别到二维码，请选择清晰的图片"

internal fun configQrMatrix(bytes: ByteArray): BitMatrix? {
    val content =
        try {
            qrContent(bytes) ?: return null
        } catch (_: TransferIssue) {
            return null
        }
    return try {
        QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            QR_SIDE,
            QR_SIDE,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4),
        )
    } catch (_: WriterException) {
        null
    }
}

internal fun configQrImage(bytes: ByteArray): ImageBitmap? {
    val matrix = configQrMatrix(bytes) ?: return null
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
    val row = IntArray(matrix.width)
    for (y in 0 until matrix.height) {
        for (x in row.indices) row[x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
    }
    return bitmap.asImageBitmap()
}

internal fun readQrImage(
    resolver: ContentResolver,
    uri: Uri,
): String {
    ensureTransfer(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank(), IMAGE_ERROR)
    val bitmap =
        try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { file ->
                val length = file.length
                ensureTransfer(length <= MAX_IMAGE_BYTES, IMAGE_TOO_LARGE)
                file.createInputStream().use { it.readQrBitmap(length.toInt()) }
            } ?: throw TransferIssue(IMAGE_ERROR)
        } catch (issue: TransferIssue) {
            throw issue
        } catch (_: IOException) {
            throw TransferIssue(IMAGE_ERROR)
        } catch (_: SecurityException) {
            throw TransferIssue(IMAGE_ERROR)
        } catch (_: IllegalArgumentException) {
            throw TransferIssue(IMAGE_ERROR)
        }
    val width = bitmap.width
    val height = bitmap.height
    val luminance =
        try {
            bitmap.luminance()
        } finally {
            bitmap.recycle()
        }
    return decodeQrLuminance(luminance, width, height)
}

// Keep both decode passes on the same bounded bytes, including for non-seekable picker streams.
private fun InputStream.readQrBitmap(length: Int): Bitmap {
    var data = ByteArray(if (length > 0) length else 64 * 1024)
    var size = 0
    while (true) {
        if (size == data.size) {
            val next = read()
            if (next < 0) break
            ensureTransfer(size < MAX_IMAGE_BYTES, IMAGE_TOO_LARGE)
            data = data.copyOf(minOf(size * 2, MAX_IMAGE_BYTES))
            data[size++] = next.toByte()
        } else {
            val count = read(data, size, data.size - size)
            if (count < 0) break
            ensureTransfer(count > 0, IMAGE_ERROR)
            size += count
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, size, options)
    options.inSampleSize = qrSampleSize(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    options.inPreferredConfig = Bitmap.Config.RGB_565
    return BitmapFactory.decodeByteArray(data, 0, size, options) ?: throw TransferIssue(IMAGE_ERROR)
}

internal fun qrSampleSize(
    width: Int,
    height: Int,
): Int {
    ensureTransfer(width >= 21 && height >= 21, IMAGE_ERROR)
    val pixels = width.toLong() * height
    ensureTransfer(maxOf(width, height) <= 16384 && pixels <= 64_000_000L, IMAGE_TOO_LARGE)
    var sample = 1
    while (pixels > MAX_DECODE_PIXELS * sample * sample) sample *= 2
    return sample
}

// Use only one ARGB row plus the Y plane. Composite transparent PNG pixels over white.
private fun Bitmap.luminance(): ByteArray {
    val result = ByteArray(width * height)
    val row = IntArray(width)
    var offset = 0
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (pixel in row) {
            val gray = (Color.red(pixel) + 2 * Color.green(pixel) + Color.blue(pixel)) / 4
            result[offset++] = (255 - (255 - gray) * Color.alpha(pixel) / 255).toByte()
        }
    }
    return result
}

internal fun decodeQrLuminance(
    data: ByteArray,
    width: Int,
    height: Int,
): String {
    val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
    // ZXing orders the finder patterns independently of the image's EXIF rotation.
    var candidates = 0
    val hints =
        mapOf(
            DecodeHintType.TRY_HARDER to true,
            // Detector compares triples; reject pathological images before that search.
            DecodeHintType.NEED_RESULT_POINT_CALLBACK to ResultPointCallback { ensureTransfer(++candidates <= 128, NO_QR) },
        )
    try {
        val image = HybridBinarizer(source).blackMatrix
        val result = Detector(image).detect(hints)
        val decoder = Decoder()
        try {
            return decoder.decode(result.bits).text
        } catch (_: ReaderException) {
            // Fractional screenshot scaling can shift the estimated QR version. Reuse the
            // three finder centers to sample nearby square grids, without rescaling the photo.
            val (bottomLeft, topLeft, topRight) = result.points
            for (delta in intArrayOf(0, 4, -4, 8, -8, 12, -12)) {
                val side = result.bits.width + delta
                if (side !in 21..177) continue
                val near = 3.5f
                val far = side - near
                val grid =
                    GridSampler.getInstance().sampleGrid(
                        image,
                        side,
                        side,
                        near,
                        near,
                        far,
                        near,
                        far,
                        far,
                        near,
                        far,
                        topLeft.x,
                        topLeft.y,
                        topRight.x,
                        topRight.y,
                        topRight.x + bottomLeft.x - topLeft.x,
                        topRight.y + bottomLeft.y - topLeft.y,
                        bottomLeft.x,
                        bottomLeft.y,
                    )
                try {
                    return decoder.decode(grid).text
                } catch (_: ReaderException) {
                    continue
                }
            }
        }
    } catch (_: ReaderException) {
        throw TransferIssue(NO_QR)
    }
    throw TransferIssue(NO_QR)
}

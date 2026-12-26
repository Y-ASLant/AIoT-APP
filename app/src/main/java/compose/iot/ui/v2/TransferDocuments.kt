package compose.iot.ui.v2

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.FileProvider
import compose.iot.core.transfer.TransferFile
import compose.iot.core.transfer.decodeConfig
import compose.iot.core.transfer.readConfigBytes
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

internal class TransferDocument private constructor(
    val name: String,
    val mime: String,
    private val bytes: ByteArray,
) {
    companion object {
        fun json(
            bytes: ByteArray,
            template: Boolean,
        ): TransferDocument {
            val scope = if (template) "board" else "backup"
            return TransferDocument("AIoT-$scope-${LocalDateTime.now().format(timestamp)}.json", "application/json", bytes)
        }

        fun png(image: ImageBitmap): TransferDocument {
            val buffer = ByteArrayOutputStream()
            if (!image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, buffer)) throw IOException()
            return TransferDocument("AIoT-QR-${LocalDateTime.now().format(timestamp)}.png", "image/png", buffer.toByteArray())
        }
    }

    fun createIntent(): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, name)
        }

    fun write(
        resolver: ContentResolver,
        uri: Uri,
    ) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val output = resolver.openOutputStream(uri, "wt") ?: throw IOException()
        output.use { it.write(bytes) }
    }

    fun shareIntent(context: Context): Intent {
        val folder = File(context.cacheDir, "transfer")
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException()
        val cutoff = System.currentTimeMillis() - 86_400_000L
        folder.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        val file = File.createTempFile("AIoT-", ".${name.substringAfterLast('.')}", folder)
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.transfer", file, name)
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        return Intent.createChooser(send, "分享配置")
    }
}

internal fun readTransferDocument(
    resolver: ContentResolver,
    uri: Uri,
): TransferFile {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val input = resolver.openInputStream(uri) ?: throw IOException()
    return decodeConfig(input.use(::readConfigBytes))
}

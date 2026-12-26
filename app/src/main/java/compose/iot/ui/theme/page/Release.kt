package compose.iot.ui.theme.page

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val releases = "https://github.com/Y-ASLant/AIoT-APP/releases"
private val versionPattern = Regex("v?[0-9]+(?:\\.[0-9]+)*")

internal data class Release(
    val version: String,
    val page: String,
)

internal suspend fun latestRelease(installed: String): Release? =
    withContext(Dispatchers.IO) {
        // GitHub's latest endpoint redirects to the published tag. No APK download or API token needed.
        val request = URL("$releases/latest").openConnection() as HttpURLConnection
        try {
            request.requestMethod = "HEAD"
            request.instanceFollowRedirects = false
            request.connectTimeout = 5000
            request.readTimeout = 5000
            if (request.responseCode !in 301..303) throw IOException("Release lookup failed")
            val location = request.getHeaderField("Location") ?: throw IOException("Missing release tag")
            newerRelease(installed, location)
        } finally {
            request.disconnect()
        }
    }

internal fun newerRelease(
    installed: String,
    location: String,
): Release? {
    val tag = location.substringAfterLast('/')
    if (!location.equals("$releases/tag/$tag", ignoreCase = true)) throw IOException("Unexpected release location")

    fun parts(value: String): List<Int> {
        if (!versionPattern.matches(value)) throw IOException("Invalid release version")
        return value.removePrefix("v").split('.').map { it.toIntOrNull() ?: throw IOException("Invalid version number") }
    }
    val current = parts(installed)
    val latest = parts(tag)
    for (i in 0 until maxOf(current.size, latest.size)) {
        val next = latest.getOrElse(i) { 0 }
        val local = current.getOrElse(i) { 0 }
        if (next != local) return if (next > local) Release(tag.removePrefix("v"), "$releases/tag/$tag") else null
    }
    return null
}

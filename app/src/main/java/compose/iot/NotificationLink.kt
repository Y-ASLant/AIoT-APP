package compose.iot

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

internal enum class NotificationLink(
    val route: String,
) {
    DASHBOARD("dashboard"),
    DEVICES("devices"),
    ALERTS("alerts"),
    HISTORY("history"),
    ;

    fun open(
        context: Context,
        pointId: String? = null,
    ): PendingIntent {
        // PendingIntent identity includes the URI, but not extras. Each point needs its own target.
        val uri = Uri.Builder().scheme(SCHEME).authority(route)
        if (pointId != null) uri.appendPath(pointId)
        val intent =
            Intent(context, MainActivity::class.java)
                .setData(uri.build())
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        private const val SCHEME = "aiot-notification"

        fun from(intent: Intent): Uri? = intent.data?.takeIf { it.scheme == SCHEME }
    }
}

package compose.iot.data.preferences

import android.content.Context
import androidx.core.content.edit
import compose.iot.ui.theme.AppearanceStore

class PreferencesManager(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    internal val appearance = AppearanceStore(prefs)

    var appKeepAlive: Boolean
        get() = prefs.getBoolean("app_keep_alive", false)
        set(value) = prefs.edit { putBoolean("app_keep_alive", value) }

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(value) = prefs.edit { putBoolean("keep_screen_on", value) }
}

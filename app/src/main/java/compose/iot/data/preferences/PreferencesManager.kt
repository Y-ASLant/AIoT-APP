package compose.iot.data.preferences

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import compose.iot.ui.theme.AppearanceStore

internal class PreferencesManager
    @WorkerThread
    constructor(
        context: Context,
    ) {
        private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val appearance = AppearanceStore(prefs)
        var appKeepAlive by mutableStateOf(prefs.getBoolean("app_keep_alive", false))
            private set
        var keepScreenOn by mutableStateOf(prefs.getBoolean("keep_screen_on", false))
            private set
        var selectedBoardId by mutableStateOf(prefs.getString("selected_board_id", null))
            private set
        var continuousSlider by mutableStateOf(prefs.getBoolean("slider_continuous_update", false))
            private set

        fun changeMonitoring(enabled: Boolean) {
            appKeepAlive = enabled
            prefs.edit { putBoolean("app_keep_alive", enabled) }
        }

        fun changeKeepScreenOn(enabled: Boolean) {
            keepScreenOn = enabled
            prefs.edit { putBoolean("keep_screen_on", enabled) }
        }

        fun selectBoard(id: String) {
            if (selectedBoardId == id) return
            selectedBoardId = id
            prefs.edit { putString("selected_board_id", id) }
        }

        fun changeContinuousSlider(enabled: Boolean) {
            continuousSlider = enabled
            prefs.edit { putBoolean("slider_continuous_update", enabled) }
        }
    }

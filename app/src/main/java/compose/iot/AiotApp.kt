package compose.iot

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import compose.iot.core.AppHub
import compose.iot.core.alerts.Alerts
import compose.iot.core.transport.Connections
import compose.iot.data.preferences.PreferencesManager
import compose.iot.data.room.AndroidStore
import compose.iot.ui.theme.page.video.VideoSettings
import compose.iot.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class AiotApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var hub: AppHub
        private set
    internal var preferencesManager by mutableStateOf<PreferencesManager?>(null)
        private set
    lateinit var video: VideoSettings
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        appScope.launch {
            preferencesManager = withContext(Dispatchers.IO) { PreferencesManager(this@AiotApp) }
        }

        val store = AndroidStore(this)
        video = VideoSettings(store)
        hub =
            AppHub(appScope, store) { events ->
                Connections(appScope, events).apply { watchNetwork(this@AiotApp) }
            }
        hub.start { video.load(this@AiotApp) }
        appScope.launch {
            hub.ready.first { it }
            Alerts(this@AiotApp, hub, appScope).start()
            Widgets(this@AiotApp, hub, appScope).start()
        }
    }
}

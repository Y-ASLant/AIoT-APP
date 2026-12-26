package compose.iot.core

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import compose.iot.core.transfer.decodeConfig
import compose.iot.core.transfer.exportConfig
import compose.iot.core.transfer.planImport
import compose.iot.core.transport.Connections
import compose.iot.data.room.AndroidStore
import compose.iot.data.room.AppDatabase
import compose.iot.data.room.CredentialVault
import compose.iot.data.room.WorkspaceRow
import compose.iot.ui.theme.page.video.VideoSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class HubIntegrationTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "hub-test-${newId()}"
    private val prefFiles = mutableSetOf<String>()
    private val isolated =
        object : ContextWrapper(app) {
            override fun getSharedPreferences(
                name: String,
                mode: Int,
            ): SharedPreferences {
                val file = "$prefix-$name"
                prefFiles.add(file)
                return app.getSharedPreferences(file, mode)
            }
        }
    private val db = AppDatabase.open(app, prefix)
    private val store = AndroidStore(isolated, db, CredentialVault(prefix))
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val hub = AppHub(scope, store) { Connections(scope, it) }

    @After
    fun close() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        db.close()
        app.deleteDatabase(prefix)
        prefFiles.forEach { app.deleteSharedPreferences(it) }
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(prefix)
    }

    @Test
    fun oldWorkspaceDropsOnlyRetiredDataAndKeepsMixedPanelsAcrossRestart() =
        runBlocking {
            val real = Source(id = "real", name = "温室", protocol = Protocol.MQTT, url = "ssl://example.org:8883")
            val old = Source(id = "old", name = "旧来源", protocol = Protocol.MQTT, url = "")
            val device = Device(id = "d", sourceId = real.id, name = "温室 ESP32")
            val point = Point(id = "sensor", deviceId = device.id, name = "温度", topic = "greenhouse/state")
            val retired = point.copy(id = "retired", deviceId = "old-device")
            val video = Tile(pointId = "", control = Control.VIDEO)
            val tile = Tile(pointId = point.id)
            val oldTile = Tile(pointId = retired.id)
            val mixed = Board(name = "混合", tiles = listOf(tile, oldTile, video))
            val empty = Board(name = "空白")
            val rule = Rule(pointId = point.id, type = RuleType.HIGH, threshold = 30.0)
            val original =
                Workspace(
                    sources = listOf(old, real),
                    devices = listOf(device, device.copy(id = retired.deviceId, sourceId = old.id)),
                    points = listOf(point, retired),
                    boards = listOf(empty, mixed, Board(name = "旧面板", tiles = listOf(oldTile))),
                    rules = listOf(rule, rule.copy(id = newId(), pointId = retired.id)),
                )
            store.load()
            val login = Credentials("user", "local-password")
            store.saveSource(original, real.id, login)
            val reading = Reading("23", System.currentTimeMillis())
            store.append(mapOf(point.id to reading, retired.id to reading), 30, 50)
            val json = Json.encodeToString(original).replaceFirst("\"protocol\":\"MQTT\"", "\"protocol\":\"DEMO\"")
            db.store().save(WorkspaceRow(json.encodeToByteArray()))

            hub.start()
            withTimeout(10000) { hub.ready.first { it } }
            val current = hub.config.value
            assertEquals(listOf(real), current.sources)
            assertEquals(listOf(device), current.devices)
            assertEquals(listOf(point), current.points)
            assertEquals(listOf(empty, mixed.copy(tiles = listOf(tile, video))), current.boards)
            assertEquals(listOf(rule), current.rules)
            assertEquals(mapOf(point.id to reading.copy(cached = true)), hub.readings.value)
            assertEquals(listOf(reading), hub.history(point.id).first())
            assertTrue(hub.history(retired.id).first().isEmpty())
            val reopened = AndroidStore(isolated, db, CredentialVault(prefix))
            assertEquals(current, reopened.load().workspace)
            assertEquals(login, reopened.credentials(real.id))
        }

    @Test
    fun importRejectsStalePreviewsAndPersistsExactlyOnce() =
        runBlocking {
            hub.start()
            withTimeout(10000) { hub.ready.first { it } }
            val incoming = Workspace(boards = listOf(Board(name = "客厅", tiles = listOf(Tile(pointId = "", control = Control.VIDEO)))))
            val file = decodeConfig(exportConfig(incoming, null))
            val stale = planImport(hub.config.value, file, emptyMap())
            val plan =
                withContext(Dispatchers.Main) {
                    hub.edit { it.copy(boards = listOf(Board(name = "书房"))) }
                    assertFalse(hub.commitImport(stale))
                    val current = planImport(hub.config.value, file, emptyMap())
                    assertTrue(hub.commitImport(current))
                    assertFalse(hub.commitImport(current))
                    current
                }
            val restored = AndroidStore(isolated, db, CredentialVault(prefix)).load().workspace
            assertEquals(listOf("书房", "客厅"), restored.boards.map { it.name })
            assertEquals(plan.after, restored)
        }

    @Test
    fun videoCredentialsAreMigratedOutOfPreferencesAndRemainLocal() =
        runBlocking {
            val old = isolated.getSharedPreferences("video_stream_prefs", Context.MODE_PRIVATE)
            old
                .edit()
                .putString("server_url", "example.org")
                .putString("username", "operator")
                .putString("password", "video-secret")
                .putBoolean("is_secure", true)
                .commit()
            store.load()
            VideoSettings(store).load(isolated)
            assertTrue(old.all.isEmpty())
            val restarted = AndroidStore(isolated, db, CredentialVault(prefix))
            restarted.load()
            val video = VideoSettings(restarted)
            video.load(isolated)
            val request = video.config.value.request()
            assertTrue(request.isHttps)
            assertNotNull(request.header("Authorization"))
            assertFalse(request.url.toString().contains("video-secret"))
        }
}

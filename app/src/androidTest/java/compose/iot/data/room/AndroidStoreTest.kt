package compose.iot.data.room

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import compose.iot.core.Credentials
import compose.iot.core.Device
import compose.iot.core.Point
import compose.iot.core.Protocol
import compose.iot.core.Reading
import compose.iot.core.Source
import compose.iot.core.Workspace
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AndroidStoreTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "store-test-${UUID.randomUUID()}"
    private val prefFiles = mutableSetOf<String>()
    private val context =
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
    private lateinit var db: AppDatabase

    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun reopen(): AndroidStore {
        if (::db.isInitialized) db.close()
        db = AppDatabase.open(app, prefix)
        return AndroidStore(context, db, CredentialVault(prefix))
    }

    @After
    fun cleanUp() {
        if (::db.isInitialized) db.close()
        app.deleteDatabase(prefix)
        prefFiles.forEach { app.deleteSharedPreferences(it) }
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(prefix)
    }

    private fun seedVersionOne() {
        app.openOrCreateDatabase(prefix, Context.MODE_PRIVATE, null).use { old ->
            old.execSQL(
                """CREATE TABLE subscription_cards (
                    topic TEXT NOT NULL, displayName TEXT NOT NULL, jsonParam TEXT NOT NULL,
                    unitSuffix TEXT NOT NULL, cardStyle TEXT NOT NULL, deviceType TEXT NOT NULL,
                    serverType TEXT NOT NULL, isButtonStyle INTEGER NOT NULL, switchOnValue TEXT NOT NULL,
                    switchOffValue TEXT NOT NULL, isSliderStyle INTEGER NOT NULL, sliderMin REAL NOT NULL,
                    sliderMax REAL NOT NULL, sliderStep REAL NOT NULL, isPushButtonStyle INTEGER NOT NULL,
                    buttonValue TEXT NOT NULL, PRIMARY KEY(topic, jsonParam))""",
            )
            old.execSQL(
                """CREATE TABLE sensor_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cardId TEXT NOT NULL,
                    value TEXT NOT NULL, timestamp INTEGER NOT NULL, unitSuffix TEXT NOT NULL)""",
            )
            old.execSQL(
                """INSERT INTO subscription_cards VALUES
                    ('env','温度','t','°C','FILLED','SENSOR','EMQX',0,'1','0',0,0,100,1,0,'1'),
                    ('env','灯','lamp','','MINIMAL','ACTUATOR','EMQX',1,'lit','dark',0,0,100,1,0,'1')""",
            )
            old.execSQL("INSERT INTO sensor_history VALUES (1,'env:t','16',10,'°C'),(2,'env:t','18',20,'°C')")
            old.version = 1
        }
        prefs("subscription_cards")
            .edit()
            .putString(
                "cards",
                """[
                {"topic":"env","displayName":"同键旧名","jsonParam":"t"},
                {"topic":"homeassistant/number.fan/state","jsonParam":"state","displayName":"风扇",
                 "deviceType":"ACTUATOR","isSliderStyle":true,"serverType":"HomeAssistant"}
            ]""",
            ).commit()
        prefs("mqtt_settings")
            .edit()
            .putString("server_ip", "broker.local")
            .putString("server_port", "1884")
            .putBoolean("auto_connect", true)
            .putString("client_id", "test-client")
            .putString("username", "test-user")
            .putString("password", "test-password")
            .commit()
        prefs("homeassistant_config")
            .edit()
            .putString("server_url", "https://host.local/")
            .putInt("polling_interval", 7)
            .putString("access_token", "test-token")
            .commit()
        prefs("switch_states").edit().putBoolean("env:lamp", false).commit()
        prefs("slider_states").edit().putFloat("homeassistant/number.fan/state:state", 4.5f).commit()
    }

    @Test
    fun migrationSurvivesBothInterruptionWindowsAndKeepsTheOriginalTables() =
        runBlocking {
            seedVersionOne()
            val store = reopen()
            val sqlite = db.openHelper.writableDatabase
            sqlite.execSQL("CREATE TRIGGER interrupt BEFORE INSERT ON workspace BEGIN SELECT RAISE(ABORT,'interrupted'); END")
            try {
                store.load()
                fail("An aborted workspace import must not publish migrated state")
            } catch (_: SQLiteConstraintException) {
                assertTrue(db.store().cache().isEmpty())
                assertTrue(db.store().credentials().isEmpty())
                assertTrue(prefs("mqtt_settings").contains("password"))
                assertTrue(prefs("homeassistant_config").contains("access_token"))
            }
            sqlite.execSQL("DROP TRIGGER interrupt")
            val snapshot = store.load()
            val config = snapshot.workspace
            val mqtt = config.sources.single { it.protocol == Protocol.MQTT }
            val ha = config.sources.single { it.protocol == Protocol.HA }
            assertTrue(snapshot.notices.any { "冲突" in it })
            assertEquals("tcp://broker.local:1884", mqtt.url)
            assertEquals("test-client", mqtt.clientId)
            assertTrue(mqtt.enabled)
            assertEquals("https://host.local", ha.url)
            assertEquals(7, ha.pollSeconds)
            assertEquals(listOf("温度", "灯", "风扇"), config.points.map { it.name })
            val (temp, lamp, fan) = config.points
            assertEquals(Reading("18", 20, cached = true), snapshot.latest[temp.id])
            assertEquals(Reading("dark", 0, cached = true), snapshot.latest[lamp.id])
            assertEquals(Reading("4.5", 0, cached = true), snapshot.latest[fan.id])
            assertFalse(prefs("mqtt_settings").contains("username"))
            assertFalse(prefs("mqtt_settings").contains("password"))
            assertFalse(prefs("homeassistant_config").contains("access_token"))
            assertTrue(prefs("subscription_cards").contains("cards"))
            val payload = requireNotNull(db.store().workspace(1)).bytes.decodeToString()
            assertFalse(payload.contains("test-password") || payload.contains("test-user") || payload.contains("test-token"))

            // Simulate a process death after the DB commit, before prefs cleanup.
            prefs("mqtt_settings").edit().putString("password", "test-password").commit()
            prefs("homeassistant_config").edit().putString("access_token", "test-token").commit()
            val restarted = reopen()
            val second = restarted.load()
            assertEquals(config, second.workspace)
            assertEquals(snapshot.latest, second.latest)
            assertTrue(second.notices.isEmpty())
            assertEquals(listOf("18", "16"), restarted.history(temp.id).first().map { it.value })
            assertEquals(Credentials("test-user", "test-password"), restarted.credentials(mqtt.id))
            assertEquals(Credentials(password = "test-token"), restarted.credentials(ha.id))
            assertFalse(prefs("mqtt_settings").contains("password"))
            assertFalse(prefs("homeassistant_config").contains("access_token"))
            assertEquals(listOf("温度", "灯"), db.store().legacyCards().map { it.displayName })
            assertEquals(listOf("16", "18"), db.store().legacyHistory().map { it.value })
        }

    @Test
    fun retentionIsPerPointAndClearingDoesNotEvictTheCurrentReading() =
        runBlocking {
            val store = reopen()
            store.load()
            val source = Source(name = "MQTT", protocol = Protocol.MQTT, url = "tcp://host:1883")
            val device = Device(sourceId = source.id, name = "env")
            val temp = Point(deviceId = device.id, name = "temp", topic = "env", path = "temp")
            val hum = temp.copy(id = "humidity", name = "humidity", path = "humidity")
            val config = Workspace(sources = listOf(source), devices = listOf(device), points = listOf(temp, hum))
            val video = Credentials("local-url", "video-data")
            store.saveSource(config, source.id, Credentials("local-user", "local-password"))
            store.saveCredentials("@video", video)
            val now = System.currentTimeMillis()
            val expired = now - TimeUnit.DAYS.toMillis(2)
            store.append(mapOf(temp.id to Reading("1", now), hum.id to Reading("20", expired)), 30, 2)
            store.append(mapOf(temp.id to Reading("2", now), hum.id to Reading("25", now)), 30, 2)
            store.append(mapOf(temp.id to Reading("3", now)), 30, 2)
            store.append(mapOf(temp.id to Reading("late", now - 500)), 30, 2)
            assertEquals(listOf("3", "2"), store.history(temp.id).first().map { it.value })
            assertEquals(
                "3",
                store
                    .history(temp.id, limit = 1)
                    .first()
                    .single()
                    .value,
            )
            assertEquals(listOf("25", "20"), store.history(hum.id).first().map { it.value })
            store.trim(1, 2)
            assertEquals(listOf("25"), store.history(hum.id).first().map { it.value })
            store.clearHistory(temp.id)
            val next = reopen()
            assertEquals(Reading("3", now, cached = true), next.load().latest[temp.id])
            assertTrue(next.history(temp.id).first().isEmpty())
            next.save(config.copy(points = listOf(temp)))
            next.append(mapOf(hum.id to Reading("delayed", now + 1)), 30, 2)
            assertTrue(next.history(hum.id).first().isEmpty())
            assertNull(next.load().latest[hum.id])
            next.save(Workspace())
            val fresh = reopen()
            assertTrue(fresh.load().latest.isEmpty())
            assertEquals(Credentials(), fresh.credentials(source.id))
            assertEquals(video, fresh.credentials("@video"))
            fresh.saveCredentials("@video", null)
            assertEquals(Credentials(), fresh.credentials("@video"))
            assertTrue(db.store().credentials().isEmpty())
        }

    @Test
    fun abortedCredentialChangeCannotRetargetSecrets() =
        runBlocking {
            val store = reopen()
            store.load()
            val source = Source(name = "MQTT", protocol = Protocol.MQTT, url = "ssl://first.local:8883")
            val config = Workspace(sources = listOf(source))
            val auth = Credentials("sensor", "first-only")
            store.saveSource(config, source.id, auth)
            val sqlite = db.openHelper.writableDatabase
            sqlite.execSQL("CREATE TRIGGER interrupt BEFORE INSERT ON encrypted_credentials BEGIN SELECT RAISE(ABORT,'interrupted'); END")
            try {
                val changed = config.copy(sources = listOf(source.copy(url = "ssl://second.local:8883")))
                store.saveSource(changed, source.id, Credentials("sensor", "second-only"))
                fail("A failed credential update must roll back the workspace")
            } catch (_: SQLiteConstraintException) {
                assertEquals(auth, store.credentials(source.id))
            }
            val restarted = reopen()
            assertEquals(config, restarted.load().workspace)
            assertEquals(auth, restarted.credentials(source.id))
        }
}

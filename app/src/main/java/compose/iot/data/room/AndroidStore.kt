package compose.iot.data.room

import android.content.Context
import compose.iot.core.Credentials
import compose.iot.core.Reading
import compose.iot.core.Snapshot
import compose.iot.core.Store
import compose.iot.core.Workspace
import compose.iot.core.cleanReferences
import compose.iot.core.removeRetiredSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.security.GeneralSecurityException
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit

class AndroidStore internal constructor(
    private val context: Context,
    private val database: AppDatabase,
    private val vault: CredentialVault,
) : Store {
    constructor(context: Context) : this(
        context.applicationContext,
        AppDatabase.open(context),
        CredentialVault("compose.iot.credentials.v1"),
    )

    private val dao = database.store()
    private val format = Json { encodeDefaults = true }
    private val mutex = Mutex()
    private lateinit var points: MutableMap<String, PointCache>
    private lateinit var sourceIds: Set<String>

    @Volatile
    private var unlocked: Map<String, Credentials> = emptyMap()

    // Synchronous DAOs keep transaction work on one IO thread. Publish the
    // matching in-memory state only after SQLite commits, before releasing the lock.
    private suspend fun <T> serialized(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private fun <T> transaction(block: () -> T): T = database.runInTransaction(Callable(block))

    private fun preferences(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun writeWorkspace(config: Workspace) {
        dao.save(WorkspaceRow(format.encodeToString(config).encodeToByteArray()))
    }

    private fun readWorkspace(): Workspace? {
        val first = dao.workspace(1) ?: return null
        val bytes = if (first.bytes.size == first.size) first.bytes else first.bytes.copyOf(first.size)
        var offset = first.bytes.size
        while (offset < bytes.size) {
            val page = checkNotNull(dao.workspace(offset + 1))
            page.bytes.copyInto(bytes, offset)
            offset += page.bytes.size
        }
        val text = bytes.decodeToString()
        val cleanup = removeRetiredSources(text) ?: return format.decodeFromString<Workspace>(text)
        val workspace = format.decodeFromJsonElement<Workspace>(cleanup.document).cleanReferences()
        // readWorkspace runs inside load's transaction. The foreign key removes only the retired samples.
        dao.removePoints(cleanup.pointIds.map { PointCache(it) })
        cleanup.sourceIds.forEach(dao::removeCredentials)
        writeWorkspace(workspace)
        return workspace
    }

    private fun migrate(notices: MutableList<String>): Workspace {
        val legacy =
            importLegacy(
                dao.legacyCards(),
                dao.legacyHistory(),
                preferences("subscription_cards").getString("cards", null),
                preferences("mqtt_settings").all,
                preferences("homeassistant_config").all,
                preferences("switch_states").all,
                preferences("slider_states").all,
            )
        legacy.credentials.forEach { (id, credentials) -> dao.putCredentials(vault.seal(id, credentials)) }
        dao.addPoints(legacy.points)
        dao.append(legacy.samples)
        writeWorkspace(legacy.workspace)
        notices += legacy.notices
        return legacy.workspace
    }

    private fun removePlaintext(
        name: String,
        vararg keys: String,
    ): Boolean {
        val prefs = preferences(name)
        if (keys.none(prefs::contains)) return true
        val editor = prefs.edit()
        keys.forEach { editor.remove(it) }
        return editor.commit()
    }

    override suspend fun load(): Snapshot =
        serialized {
            val notices = mutableListOf<String>()
            // The workspace is the durable import marker. A crash before commit
            // rolls back everything; one after commit can only repeat key removal.
            var config = transaction { readWorkspace() ?: migrate(notices) }
            val secrets = mutableMapOf<String, Credentials>()
            val unreadable = mutableSetOf<String>()
            for (row in dao.credentials()) {
                try {
                    secrets[row.sourceId] = vault.open(row)
                } catch (_: GeneralSecurityException) {
                    unreadable += row.sourceId
                }
            }
            if (unreadable.isNotEmpty()) {
                notices += "部分本机凭据无法解密，相关连接已停用，请重新填写凭据。"
                config = config.copy(sources = config.sources.map { if (it.id in unreadable) it.copy(enabled = false) else it })
            }
            if (unreadable.all { it == "@video" }) {
                val mqtt = removePlaintext("mqtt_settings", "username", "password")
                val ha = removePlaintext("homeassistant_config", "access_token")
                if (!mqtt || !ha) notices += "旧凭据清理未完成，下次启动将重试。"
            }

            val latest = mutableMapOf<String, Reading>()
            points = dao.cache().associateByTo(mutableMapOf()) { it.pointId }
            for (point in points.values) {
                if (point.value != null) latest[point.pointId] = Reading(point.value, point.time, cached = true)
            }
            sourceIds = config.sources.mapTo(hashSetOf()) { it.id }
            unlocked = secrets
            Snapshot(config, latest, notices)
        }

    override fun credentials(sourceId: String): Credentials = unlocked[sourceId] ?: Credentials()

    override suspend fun saveCredentials(
        sourceId: String,
        credentials: Credentials?,
    ) {
        serialized {
            if (credentials == null) {
                dao.removeCredentials(sourceId)
                unlocked = unlocked - sourceId
            } else {
                dao.putCredentials(vault.seal(sourceId, credentials))
                unlocked = unlocked + (sourceId to credentials)
            }
        }
    }

    override suspend fun save(config: Workspace) = serialized { persist(config, null) }

    override suspend fun saveSource(
        config: Workspace,
        sourceId: String,
        credentials: Credentials,
    ) = serialized { persist(config, sourceId to credentials) }

    // A changed URL must never be committed separately from the credentials
    // meant for that URL. Non-source keys such as @video are outside this diff.
    private fun persist(
        config: Workspace,
        auth: Pair<String, Credentials>?,
    ) {
        val sources = config.sources.mapTo(hashSetOf()) { it.id }
        require(sources.none { it.startsWith('@') } && (auth == null || auth.first in sources))
        val deletedSources = sourceIds - sources
        val encrypted = auth?.let { vault.seal(it.first, it.second) }
        val ids = config.points.mapTo(hashSetOf()) { it.id }
        val added = ids.mapNotNull { if (it in points) null else PointCache(it) }
        val removed = points.values.filterNot { it.pointId in ids }
        transaction {
            writeWorkspace(config)
            if (removed.isNotEmpty()) dao.removePoints(removed)
            if (added.isNotEmpty()) dao.addPoints(added)
            deletedSources.forEach(dao::removeCredentials)
            if (encrypted != null) dao.putCredentials(encrypted)
        }
        removed.forEach { points.remove(it.pointId) }
        added.forEach { points[it.pointId] = it }
        sourceIds = sources
        if (deletedSources.isNotEmpty()) unlocked = unlocked - deletedSources
        if (auth != null) unlocked = unlocked + auth
    }

    // Counts share the samples' transaction. This avoids rescanning up to
    // 100,000 indexed rows per point on every message just to evict one row.
    private fun retain(
        id: String,
        count: Int,
        cutoff: Long,
        limit: Int,
    ): Int {
        val remaining = count - dao.expire(id, cutoff)
        if (remaining > limit) dao.evict(id, remaining - limit)
        return minOf(remaining, limit)
    }

    private fun updatePoints(change: () -> List<PointCache>) {
        val updated =
            transaction {
                val rows = change()
                if (rows.isNotEmpty()) dao.updatePoints(rows)
                rows
            }
        updated.forEach { points[it.pointId] = it }
    }

    override suspend fun append(
        samples: Map<String, Reading>,
        days: Int,
        limit: Int,
    ) {
        serialized {
            // A queued frame may arrive after the user removed its point.
            val rows = samples.mapNotNull { (id, r) -> if (id in points) Sample(id, r.value, r.time) else null }
            if (rows.isEmpty()) return@serialized
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
            updatePoints {
                dao.append(rows)
                rows.map { sample ->
                    val old = points.getValue(sample.pointId)
                    val count = retain(old.pointId, old.sampleCount + 1, cutoff, limit)
                    if (old.value != null && sample.time < old.time) {
                        old.copy(sampleCount = count)
                    } else {
                        PointCache(sample.pointId, sample.value, sample.time, count)
                    }
                }
            }
        }
    }

    override suspend fun trim(
        days: Int,
        limit: Int,
    ) {
        serialized {
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
            updatePoints {
                points.values.mapNotNull { point ->
                    if (point.sampleCount == 0) return@mapNotNull null
                    val count = retain(point.pointId, point.sampleCount, cutoff, limit)
                    if (count == point.sampleCount) null else point.copy(sampleCount = count)
                }
            }
        }
    }

    override fun history(
        pointId: String,
        limit: Int,
    ): Flow<List<Reading>> = dao.history(pointId, limit)

    override suspend fun clearHistory(pointId: String) {
        serialized {
            val point = points[pointId] ?: return@serialized
            if (point.sampleCount == 0) return@serialized
            updatePoints {
                dao.clearHistory(pointId)
                listOf(point.copy(sampleCount = 0))
            }
        }
    }
}

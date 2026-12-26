package compose.iot.core

import kotlinx.coroutines.flow.Flow

/** One connection per enabled source. Topics include HA entity IDs, not pseudo MQTT paths. */
interface Transport {
    fun reconcile(
        source: Source,
        credentials: Credentials,
        topics: Set<String>,
        monitor: String?,
    )

    fun remove(sourceId: String)

    suspend fun publish(
        sourceId: String,
        topic: String,
        payload: String,
        qos: Int,
        retain: Boolean,
    )

    suspend fun call(
        sourceId: String,
        entityId: String,
        value: String,
        point: Point,
    )

    suspend fun entities(sourceId: String): List<Entity>
}

interface TransportEvents {
    fun link(
        sourceId: String,
        link: Link,
    )

    fun received(
        sourceId: String,
        topic: String,
        payload: String,
    )

    fun diagnostic(
        sourceId: String,
        message: String,
    )
}

data class Snapshot(
    val workspace: Workspace,
    val latest: Map<String, Reading>,
    val notices: List<String> = emptyList(),
)

interface Store {
    suspend fun load(): Snapshot

    suspend fun save(config: Workspace)

    suspend fun saveSource(
        config: Workspace,
        sourceId: String,
        credentials: Credentials,
    )

    fun credentials(sourceId: String): Credentials

    suspend fun saveCredentials(
        sourceId: String,
        credentials: Credentials?,
    )

    suspend fun append(
        samples: Map<String, Reading>,
        days: Int,
        limit: Int,
    )

    suspend fun trim(
        days: Int,
        limit: Int,
    )

    fun history(
        pointId: String,
        limit: Int = 100000,
    ): Flow<List<Reading>>

    suspend fun clearHistory(pointId: String)
}

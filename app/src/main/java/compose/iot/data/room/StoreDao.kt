package compose.iot.data.room

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import compose.iot.core.Reading
import kotlinx.coroutines.flow.Flow

internal class WorkspacePage(
    val bytes: ByteArray,
    val size: Int,
)

@Dao
internal interface StoreDao {
    @Query("SELECT * FROM subscription_cards ORDER BY rowid")
    fun legacyCards(): List<LegacyCard>

    @Query("SELECT * FROM sensor_history ORDER BY id")
    fun legacyHistory(): List<LegacyHistory>

    // Bound each CursorWindow row, including for large imported dashboards.
    @Query("SELECT substr(body, :offset, 524288) AS bytes, length(body) AS size FROM workspace WHERE id = 1")
    fun workspace(offset: Int): WorkspacePage?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(row: WorkspaceRow)

    @Query("SELECT * FROM point_cache")
    fun cache(): List<PointCache>

    @Insert
    fun addPoints(points: List<PointCache>)

    @Update
    fun updatePoints(points: List<PointCache>)

    @Delete
    fun removePoints(points: List<PointCache>)

    @Insert
    fun append(samples: List<Sample>)

    @Query("SELECT value, time, 0 AS cached FROM readings WHERE pointId = :pointId ORDER BY time DESC, id DESC LIMIT :limit")
    fun history(
        pointId: String,
        limit: Int,
    ): Flow<List<Reading>>

    @Query("DELETE FROM readings WHERE pointId = :pointId AND time < :cutoff")
    fun expire(
        pointId: String,
        cutoff: Long,
    ): Int

    @Query("DELETE FROM readings WHERE id IN (SELECT id FROM readings WHERE pointId = :pointId ORDER BY time, id LIMIT :count)")
    fun evict(
        pointId: String,
        count: Int,
    )

    @Query("DELETE FROM readings WHERE pointId = :pointId")
    fun clearHistory(pointId: String)

    @Query("SELECT * FROM encrypted_credentials")
    fun credentials(): List<SealedCredentials>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putCredentials(row: SealedCredentials)

    @Query("DELETE FROM encrypted_credentials WHERE sourceId = :id")
    fun removeCredentials(id: String)
}

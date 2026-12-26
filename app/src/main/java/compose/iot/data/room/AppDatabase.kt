package compose.iot.data.room

import android.content.Context
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "workspace")
internal class WorkspaceRow(
    val body: ByteArray,
    @PrimaryKey val id: Int = 1,
)

// One parent per configured point, even before the first sample. History retention
// never evicts this row; deleting the point removes its history in the same transaction.
@Entity(tableName = "point_cache")
internal data class PointCache(
    @PrimaryKey val pointId: String,
    val value: String? = null,
    val time: Long = 0,
    val sampleCount: Int = 0,
)

@Entity(
    tableName = "readings",
    indices = [Index(value = ["pointId", "time"])],
    foreignKeys = [
        ForeignKey(
            entity = PointCache::class,
            parentColumns = ["pointId"],
            childColumns = ["pointId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal class Sample(
    val pointId: String,
    val value: String,
    val time: Long,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

@Entity(tableName = "encrypted_credentials")
internal class SealedCredentials(
    @PrimaryKey val sourceId: String,
    val iv: ByteArray,
    val ciphertext: ByteArray,
)

@Database(
    entities = [
        LegacyCard::class, LegacyHistory::class,
        WorkspaceRow::class, PointCache::class, Sample::class, SealedCredentials::class,
    ],
    version = 2,
    exportSchema = false,
)
internal abstract class AppDatabase : RoomDatabase() {
    abstract fun store(): StoreDao

    companion object {
        // Preserve both 1.5 tables, including records that cannot be matched to a
        // current card. The first workspace transaction also imports preferences.
        private val upgrade =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE workspace (id INTEGER NOT NULL PRIMARY KEY, body BLOB NOT NULL)")
                    db.execSQL(
                        """CREATE TABLE point_cache (
                            pointId TEXT NOT NULL PRIMARY KEY, value TEXT,
                            time INTEGER NOT NULL, sampleCount INTEGER NOT NULL)""",
                    )
                    db.execSQL(
                        """CREATE TABLE readings (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            pointId TEXT NOT NULL, value TEXT NOT NULL, time INTEGER NOT NULL,
                            FOREIGN KEY(pointId) REFERENCES point_cache(pointId) ON DELETE CASCADE)""",
                    )
                    db.execSQL("CREATE INDEX index_readings_pointId_time ON readings(pointId, time)")
                    db.execSQL(
                        """CREATE TABLE encrypted_credentials (
                            sourceId TEXT NOT NULL PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL)""",
                    )
                }
            }

        fun open(
            context: Context,
            name: String = "aiot_app_database",
        ): AppDatabase =
            Room
                .databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(upgrade)
                .build()
    }
}

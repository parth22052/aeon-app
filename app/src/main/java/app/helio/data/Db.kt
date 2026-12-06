package app.helio.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** One row per local day. Null = the source did not provide it (never store 0 as a stand-in). */
@Entity(tableName = "daily_metrics")
data class DailyMetrics(
    @PrimaryKey val day: String, // yyyy-MM-dd
    val restingHr: Int?, val hrvMs: Double?, val sleepMinutes: Int?,
    val steps: Int?, val spo2Pct: Double?, val skinTempDeltaC: Double?, val respRate: Double?,
    val strain: Double? = null, // 0-21 from heart-rate minutes; null = not enough heart-rate data
    val bedMinute: Int? = null, // main sleep start, minutes since midnight (evening times shifted +1440)
    val wakeMinute: Int? = null, // main sleep end, minutes since midnight
)

@Entity(tableName = "sync_status")
data class SyncStatus(
    @PrimaryKey val id: Int = 1,
    val state: String,            // IDLE, SYNCING, ERROR, NO_PERMISSION, HC_UNAVAILABLE
    val lastGoodSyncMs: Long?, val lastError: String?, val changesToken: String?,
)

@Dao interface MetricsDao {
    @Query("SELECT * FROM daily_metrics ORDER BY day DESC LIMIT :n") fun recent(n: Int): Flow<List<DailyMetrics>>
    @Query("SELECT * FROM daily_metrics ORDER BY day DESC LIMIT :n") suspend fun recentOnce(n: Int): List<DailyMetrics>
    @Upsert suspend fun upsert(rows: List<DailyMetrics>)
    @Query("SELECT * FROM sync_status WHERE id=1") fun status(): Flow<SyncStatus?>
    @Query("SELECT * FROM sync_status WHERE id=1") suspend fun statusOnce(): SyncStatus?
    @Upsert suspend fun setStatus(s: SyncStatus)
}

@Database(entities = [DailyMetrics::class, SyncStatus::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): MetricsDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "helio.db").fallbackToDestructiveMigration().build().also { inst = it }
        }
    }
}

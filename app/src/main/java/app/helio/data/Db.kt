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
    // Distance and energy. Distance can come from the phone's GPS during an outdoor session, not
    // from the strap (it has no GPS), so the UI must say which it is rather than comparing them.
    val distanceM: Double? = null,
    // The package of the app whose distance records made distanceM. The strap has no GPS, so an
    // outdoor session's distance can come from the phone, and the UI names it when it does.
    val distanceOrigin: String? = null,
    val activeKcal: Double? = null,
    val totalKcal: Double? = null,
    // Sleep stages for the main sleep session, in minutes. Null = Zepp sent no stage detail for that
    // night, which is different from a night with no deep sleep and must not read as zero.
    val deepMin: Int? = null,
    val lightMin: Int? = null,
    val remMin: Int? = null,
    val awakeMin: Int? = null,
    // The package of the app each value came from. One app per value, never a blend. Null means the
    // value is absent; a package that is not Zepp is what the screen marks as not the strap's.
    val restingHrSrc: String? = null,
    val hrvSrc: String? = null,
    val sleepSrc: String? = null,
    val stepsSrc: String? = null,
    val spo2Src: String? = null,
    val respSrc: String? = null,
    val strainSrc: String? = null,
    val activeKcalSrc: String? = null,
    val totalKcalSrc: String? = null,
    val skinTempSrc: String? = null,
    @field:TypeConverters(SleepTimelineConverter::class)
    val sleepTimeline: SleepTimeline? = null,
)

/** One Health Connect exercise session. typeId is the Health Connect exercise type, unresolved. */
@Entity(tableName = "exercise_sessions")
data class ExerciseSession(
    @PrimaryKey val id: String,
    val typeId: Int,
    val startMs: Long,
    val endMs: Long,
    val title: String?,
    /** The app that wrote it, so the screen can name anything that is not the strap. */
    val origin: String? = null,
)

/** One minute of heart rate, averaged from one app's samples for that minute. */
@Entity(tableName = "hr_samples", primaryKeys = ["day", "minute"])
data class HrSample(val day: String, val minute: Int, val bpm: Double, val origin: String? = null)

/** One oxygen saturation reading, at the minute it was recorded, from one app. */
@Entity(tableName = "spo2_samples", primaryKeys = ["day", "minute"])
data class Spo2Sample(val day: String, val minute: Int, val pct: Double, val origin: String? = null)

/**
 * One minute of live heart rate from the strap over the standard Bluetooth heart rate service.
 * Keyed by epoch minute so it can be lined up against a Health Connect minute without a zone.
 */
@Entity(tableName = "ble_hr_minutes")
data class BleHrMinute(@PrimaryKey val epochMinute: Long, val bpm: Double)

@Entity(tableName = "sync_status")
data class SyncStatus(
    @PrimaryKey val id: Int = 1,
    val state: String,            // IDLE, SYNCING, ERROR, NO_PERMISSION, HC_UNAVAILABLE
    val lastGoodSyncMs: Long?, val lastError: String?, val changesToken: String?,
)

@Dao interface MetricsDao {
    @Query("SELECT sleepTimeline FROM daily_metrics WHERE day = :day")
    @TypeConverters(SleepTimelineConverter::class)
    suspend fun timeline(day: String): SleepTimeline?
    @Query("SELECT * FROM daily_metrics ORDER BY day DESC LIMIT :n") fun recent(n: Int): Flow<List<DailyMetrics>>
    @Query("SELECT * FROM daily_metrics ORDER BY day DESC LIMIT :n") suspend fun recentOnce(n: Int): List<DailyMetrics>
    @Upsert suspend fun upsert(rows: List<DailyMetrics>)
    @Query("SELECT * FROM daily_metrics WHERE day IN (:dates)")
    suspend fun daysForSync(dates: List<String>): List<DailyMetrics>
    @Query("SELECT * FROM exercise_sessions ORDER BY startMs DESC LIMIT :n") fun recentSessions(n: Int): Flow<List<ExerciseSession>>
    @Upsert suspend fun upsertSessions(rows: List<ExerciseSession>)
    @Query("DELETE FROM exercise_sessions") suspend fun clearSessions()
    @Query("SELECT * FROM hr_samples WHERE day = :day ORDER BY minute")
    fun heartOn(day: String): Flow<List<HrSample>>
    @Query("DELETE FROM hr_samples WHERE day IN (:days) OR day < :cutoff")
    suspend fun clearHr(days: List<String>, cutoff: String)
    @Upsert suspend fun upsertHr(rows: List<HrSample>)
    @Query("SELECT * FROM spo2_samples WHERE day = :day ORDER BY minute")
    fun oxygenOn(day: String): Flow<List<Spo2Sample>>
    @Query("DELETE FROM spo2_samples WHERE day IN (:days) OR day < :cutoff")
    suspend fun clearSpo2(days: List<String>, cutoff: String)
    @Upsert suspend fun upsertSpo2(rows: List<Spo2Sample>)

    // Replace only dates that came back. A missed read must not erase previously saved days.
    @Transaction
    suspend fun saveCharts(heart: List<HrSample>, oxygen: List<Spo2Sample>, cutoff: String) {
        clearHr(heart.map { it.day }.distinct(), cutoff)
        upsertHr(heart)
        clearSpo2(oxygen.map { it.day }.distinct(), cutoff)
        upsertSpo2(oxygen)
    }

    @Query("SELECT * FROM ble_hr_minutes WHERE epochMinute >= :from") suspend fun bleSince(from: Long): List<BleHrMinute>
    @Upsert suspend fun upsertBle(rows: List<BleHrMinute>)
    @Query("DELETE FROM ble_hr_minutes WHERE epochMinute < :before") suspend fun pruneBle(before: Long)
    @Query("SELECT * FROM sync_status WHERE id=1") fun status(): Flow<SyncStatus?>
    @Query("SELECT * FROM sync_status WHERE id=1") suspend fun statusOnce(): SyncStatus?
    @Upsert suspend fun setStatus(s: SyncStatus)
}

@Database(entities = [DailyMetrics::class, SyncStatus::class, ExerciseSession::class, HrSample::class, Spo2Sample::class, BleHrMinute::class, MovementCorrection::class], version = 12, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): MetricsDao
    companion object {
        // The previous cache counted the whole session, including reported awake time.
        // Preserve the existing days and BLE history until the next sync fills the timeline.
        internal val sleepMigration = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_metrics ADD COLUMN sleepTimeline TEXT")
                db.execSQL("UPDATE daily_metrics SET sleepMinutes = MAX(0, sleepMinutes - awakeMin) " +
                    "WHERE sleepMinutes IS NOT NULL AND awakeMin > 0")
            }
        }
        internal val movementMigration = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS movement_corrections (" +
                    "day TEXT NOT NULL, metric TEXT NOT NULL, units INTEGER NOT NULL, PRIMARY KEY(day, metric))")
            }
        }
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "helio.db")
                .addMigrations(sleepMigration, movementMigration).fallbackToDestructiveMigration().build().also { inst = it }
        }
    }
}

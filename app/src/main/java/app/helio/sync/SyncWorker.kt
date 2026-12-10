package app.helio.sync

import android.content.Context
import androidx.work.*
import app.helio.AppLog
import app.helio.data.*

/** One-time sync (app open or manual refresh). Reads Health Connect, writes Room and a status row. No background schedule. */
// Health Connect caps how far back an app can read before its first permission grant: 30 days
// unless it declares READ_HEALTH_DATA_HISTORY. Aeon does not declare it, so it must not ask for
// more than 30. Thirty days still covers the 14-night illness baseline and the 21-day RHR trend.
private const val FIRST_SYNC_DAYS = 30

class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    private class HcSource(val r: HealthConnectReader, val profile: app.helio.domain.Profile) : DaysSource {
        override fun available() = r.available()
        override suspend fun hasPermissions() = r.hasPermissions()
        override suspend fun readDays(days: Int) = r.readDays(days, profile = profile)
    }

    override suspend fun doWork(): Result {
        val dao = AppDb.get(applicationContext).dao()
        val prev = dao.statusOnce()
        fun st(state: String, err: String? = null, ok: Long? = prev?.lastGoodSyncMs) =
            SyncStatus(state = state, lastGoodSyncMs = ok, lastError = err, changesToken = prev?.changesToken)
        dao.setStatus(st("SYNCING"))
        // Live strap minutes from the Bluetooth link, last three days, merged into the Health Connect
        // history by the reader: one value per minute, the live strap's where it has one.
        val bleCutoff = System.currentTimeMillis() / 60_000 - 3 * 24 * 60
        val bleMinutes = runCatching { dao.bleSince(bleCutoff).associate { it.epochMinute to it.bpm } }
            .getOrElse { AppLog.e("sync", "Live heart rate read failed", it); emptyMap() }
        val reader = HealthConnectReader(applicationContext, bleMinutes)
        val span = if (prev?.lastGoodSyncMs == null) FIRST_SYNC_DAYS else 14
        when (val f = SyncRepository.fetch(HcSource(reader, ProfileStore(applicationContext).load()), span)) {
            is Fetch.Found -> {
                runCatching { reader.permissionReport() }.getOrNull()
                    ?.let { AppLog.i("sync", "Permissions: " + it.joinToString("; ")) }
                dao.upsert(f.rows)
                // Sessions are separate records, not daily rows. A failure here must not fail the
                // day data that already landed, so it is logged and the days stay.
                runCatching { reader.readSessions(span) }
                    .onSuccess { if (it.isNotEmpty()) { dao.clearSessions(); dao.upsertSessions(it) } }
                    .onFailure { AppLog.e("sync", "Exercise session read failed", it) }
                // Per-minute heart rate for the day chart. Separate from the daily rows for the same
                // reason as sessions: a failure here must not cost the days that already landed.
                runCatching { reader.readHrSamples(3) }
                    .onSuccess { if (it.isNotEmpty()) { dao.clearHr(); dao.upsertHr(it) } }
                    .onFailure { AppLog.e("sync", "Heart rate sample read failed", it) }
                runCatching { reader.readSpo2Samples(3) }
                    .onSuccess { if (it.isNotEmpty()) { dao.clearSpo2(); dao.upsertSpo2(it) } }
                    .onFailure { AppLog.e("sync", "Oxygen sample read failed", it) }
                runCatching { dao.pruneBle(bleCutoff) }
                    .onFailure { AppLog.e("sync", "Live heart rate prune failed", it) }
                dao.setStatus(st("IDLE", null, System.currentTimeMillis()))
            }
            Fetch.Empty -> dao.setStatus(st("HC_EMPTY"))
            Fetch.Unavailable -> dao.setStatus(st("HC_UNAVAILABLE"))
            Fetch.NoPermission -> {
                // Say which permission is missing, not just that one is. Without this the log said
                // "no access" while the device held most of what Aeon asks for.
                val report = runCatching { reader.permissionReport().joinToString("; ") }.getOrNull()
                AppLog.e("sync", "No permission. ${report ?: "permission report unavailable"}", null)
                dao.setStatus(st("NO_PERMISSION"))
            }
            is Fetch.Failed -> { AppLog.e("sync", "Health Connect read failed", f.error); dao.setStatus(st("ERROR", f.error.message?.take(200))) }
        }
        return Result.success()
    }

    companion object {
        /** KEEP: a tap while a sync runs does not queue a second one. */
        fun syncNow(c: Context) = WorkManager.getInstance(c).enqueueUniqueWork(
            "hc-sync-now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<SyncWorker>().build())
    }
}

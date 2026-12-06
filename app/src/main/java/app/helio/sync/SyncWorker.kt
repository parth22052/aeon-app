package app.helio.sync

import android.content.Context
import androidx.work.*
import app.helio.AppLog
import app.helio.data.*

/** One-time sync (app open or manual refresh). Reads Health Connect, writes Room and a status row. No background schedule. */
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
        when (val f = SyncRepository.fetch(HcSource(HealthConnectReader(applicationContext), ProfileStore(applicationContext).load()), if (prev?.lastGoodSyncMs == null) 180 else 14)) {
            is Fetch.Found -> { dao.upsert(f.rows); dao.setStatus(st("IDLE", null, System.currentTimeMillis())) }
            Fetch.Empty -> dao.setStatus(st("HC_EMPTY"))
            Fetch.Unavailable -> dao.setStatus(st("HC_UNAVAILABLE"))
            Fetch.NoPermission -> dao.setStatus(st("NO_PERMISSION"))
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

package app.helio.sync

import android.content.Context
import androidx.work.*
import app.helio.data.*
import java.util.concurrent.TimeUnit

/** Pulls from Health Connect into Room and records status. UI only ever reads Room. */
class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val dao = AppDb.get(applicationContext).dao()
        val prev = dao.statusOnce()
        val reader = HealthConnectReader(applicationContext)
        fun st(state: String, err: String? = null, ok: Long? = prev?.lastGoodSyncMs) =
            SyncStatus(state = state, lastGoodSyncMs = ok, lastError = err, changesToken = prev?.changesToken)
        if (!reader.available()) { dao.setStatus(st("HC_UNAVAILABLE")); return Result.success() }
        return try {
            if (!reader.hasPermissions()) { dao.setStatus(st("NO_PERMISSION")); return Result.success() }
            dao.setStatus(st("SYNCING"))
            dao.upsert(reader.readDays(if (prev?.lastGoodSyncMs == null) 180 else 14))
            dao.setStatus(st("IDLE", null, System.currentTimeMillis()))
            Result.success()
        } catch (e: Exception) {
            app.helio.AppLog.e("sync", "Health Connect read failed", e)
            dao.setStatus(st("ERROR", e.message?.take(200)))
            Result.retry()
        }
    }
    companion object {
        fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork(
            "hc-sync", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES).build())
    }
}

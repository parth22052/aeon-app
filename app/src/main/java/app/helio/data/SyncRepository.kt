package app.helio.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** What the sync needs from a data source. Health Connect in the app, a fake in tests. */
interface DaysSource {
    fun available(): Boolean
    suspend fun hasPermissions(): Boolean
    suspend fun readDays(days: Int): List<DailyMetrics>
}

/** Result of one fetch. A failed read is never turned into rows of zeros or nulls. */
sealed interface Fetch {
    data class Found(val rows: List<DailyMetrics>) : Fetch
    data object Empty : Fetch
    data object Unavailable : Fetch
    data object NoPermission : Fetch
    data class Failed(val error: Throwable) : Fetch
}

object SyncRepository {
    internal suspend fun fetchForSync(
        src: DaysSource, days: Int, running: SyncStatus, setStatus: suspend (SyncStatus) -> Unit,
    ): Fetch {
        setStatus(running)
        return try {
            fetch(src, days)
        } catch (cancel: CancellationException) {
            // A cancelled page never reaches the daily upsert. Clear the running indicator
            // even if WorkManager has cancelled this coroutine, keeping the last good time.
            try {
                withContext(NonCancellable) { setStatus(running.copy(state = "CANCELLED")) }
            } catch (statusFailure: Exception) {
                cancel.addSuppressed(statusFailure)
            }
            throw cancel
        }
    }

    fun hasAnyMetric(d: DailyMetrics) = listOf<Any?>(d.restingHr, d.hrvMs, d.sleepMinutes, d.steps, d.spo2Pct, d.skinTempDeltaC, d.respRate, d.strain, d.distanceM, d.activeKcal, d.totalKcal).any { it != null }

    /** Reads from the source. Rows with no metric at all are dropped, so an empty read cannot overwrite stored days. */
    suspend fun fetch(src: DaysSource, days: Int): Fetch {
        if (!src.available()) return Fetch.Unavailable
        return try {
            if (!src.hasPermissions()) return Fetch.NoPermission
            val rows = src.readDays(days).filter(::hasAnyMetric)
            if (rows.isEmpty()) Fetch.Empty else Fetch.Found(rows)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { Fetch.Failed(e) }
    }
}

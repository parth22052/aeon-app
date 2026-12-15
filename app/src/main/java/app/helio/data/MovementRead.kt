package app.helio.data

import kotlinx.coroutines.CancellationException

internal enum class ReadState { Complete, Denied, Failed }
internal data class MovementPage<T>(val records: List<T>, val next: String?)
internal data class MovementRead<T>(val records: List<T>, val state: ReadState)

/** A broken page invalidates the entire series. Never expose a partial total to aggregation. */
internal suspend fun <T> readMovementPages(fetch: suspend (String?) -> MovementPage<T>): MovementRead<T> {
    val records = mutableListOf<T>()
    var token: String? = null
    do {
        val page = try {
            fetch(token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            return MovementRead(emptyList(), ReadState.Denied)
        } catch (_: Exception) {
            return MovementRead(emptyList(), ReadState.Failed)
        }
        records.addAll(page.records)
        token = page.next
    } while (!token.isNullOrEmpty())
    return MovementRead(records, ReadState.Complete)
}

internal data class MovementReads(val steps: ReadState, val distance: ReadState) {
    val incomplete get() = steps != ReadState.Complete || distance != ReadState.Complete
    val failed get() = steps == ReadState.Failed || distance == ReadState.Failed

    /** Keep each failed value together with its origin. If steps failed, the preferred distance
     * provider is unknown. Don't silently switch an existing distance to another app. */
    fun merge(fresh: DailyMetrics, stored: DailyMetrics?): DailyMetrics {
        if (stored == null || !incomplete) return fresh
        require(fresh.day == stored.day)
        val keepSteps = steps != ReadState.Complete
        val changedProvider = keepSteps && stored.distanceM != null && fresh.distanceM != null &&
            fresh.distanceOrigin != stored.distanceOrigin
        val keepDistance = distance != ReadState.Complete || changedProvider
        return fresh.copy(
            steps = if (keepSteps) stored.steps else fresh.steps,
            stepsSrc = if (keepSteps) stored.stepsSrc else fresh.stepsSrc,
            distanceM = if (keepDistance) stored.distanceM else fresh.distanceM,
            distanceOrigin = if (keepDistance) stored.distanceOrigin else fresh.distanceOrigin,
        )
    }
}

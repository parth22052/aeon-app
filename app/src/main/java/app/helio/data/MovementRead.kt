package app.helio.data

import java.time.LocalDate
import java.time.ZoneId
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

internal data class MovementDays(
    val reads: MovementReads,
    val steps: Map<LocalDate, Pair<String, Long>>,
    val distance: Map<LocalDate, Pair<String, Long>>,
)

/** Run provider selection on complete pages only. Prefer the step provider for distance. */
internal suspend fun movementDays(
    steps: MovementRead<MovementInterval>, distance: MovementRead<MovementInterval>,
    start: LocalDate, end: LocalDate, zone: ZoneId,
    totals: suspend (MovementMetric, String) -> Map<LocalDate, Long?>?,
): MovementDays {
    val counts = dailyMovement(steps.records, start, end, zone) { totals(MovementMetric.Steps, it) }
    val lengths = dailyMovement(distance.records, start, end, zone, counts.mapValues { it.value.first }) {
        totals(MovementMetric.Distance, it)
    }
    return MovementDays(MovementReads(steps.state, distance.state), counts, lengths)
}

internal data class MovementReads(val steps: ReadState, val distance: ReadState) {
    val incomplete get() = steps != ReadState.Complete || distance != ReadState.Complete
    val failed get() = steps == ReadState.Failed || distance == ReadState.Failed

    private val permissionMessage: String? get() = when {
        steps == ReadState.Denied && distance == ReadState.Denied -> "Steps and distance permissions are off."
        steps == ReadState.Denied -> "Steps permission is off."
        distance == ReadState.Denied -> "Distance permission is off."
        else -> null
    }

    /** Return the partial-sync message for SyncStatus, or null for a complete refresh.
     * Called inside the worker's Room transaction. A failed lookup must abort the upsert. */
    suspend fun save(
        rows: List<DailyMetrics>,
        load: suspend (List<String>) -> List<DailyMetrics>,
        upsert: suspend (List<DailyMetrics>) -> Unit,
    ): String? {
        val saved = if (incomplete) load(rows.map { it.day }).associateBy { it.day } else emptyMap()
        val merged = rows.map { merge(it, saved[it.day]) }
        upsert(merged)
        // Optional access that was never granted should not block an otherwise fresh sync.
        if (!failed && merged == rows) return null
        return permissionMessage ?: "Movement refresh incomplete."
    }

    /** Keep each failed value together with its origin. If steps failed, the preferred distance
     * provider is unknown. Don't silently switch an existing distance to another app.
     * A complete empty distance read spans all providers before selection, so it still
     * clears the old distance and origin when another metric makes the day writable. */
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

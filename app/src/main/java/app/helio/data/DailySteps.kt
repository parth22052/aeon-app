package app.helio.data

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.helio.AppLog
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException

/** Units are whole steps or millimetres. Retain sub-metre distances until the UI rounds them. */
internal enum class MovementMetric { Steps, Distance }

internal fun Double.millimetres() = (this * 1000.0).roundToLong()

internal data class MovementInterval(val app: String, val start: Instant, val end: Instant, val units: Long,
    val modified: Instant? = null,
)

internal fun StepsRecord.asMovementInterval() =
    MovementInterval(metadata.dataOrigin.packageName, startTime, endTime, count, metadata.lastModifiedTime)

internal fun DistanceRecord.asMovementInterval() =
    MovementInterval(metadata.dataOrigin.packageName, startTime, endTime, distance.inMeters.millimetres(), metadata.lastModifiedTime)

internal fun movementSource(providers: Map<String, RawMovement>): String? =
    if (ZEPP_PACKAGE in providers) ZEPP_PACKAGE else Origins.pick(providers.mapValues { it.value.records })

/** Never combine apps. Prefer the step provider for distance when it also wrote distance. */
internal suspend fun dailyMovement(
    records: List<MovementInterval>, start: LocalDate, end: LocalDate, zone: ZoneId,
    preferred: Map<LocalDate, String> = emptyMap(),
    totals: suspend (String) -> Map<LocalDate, Long?>?,
): Map<LocalDate, Pair<String, Long>> {
    val days = rawMovementDays(records, start, end, zone)
    val chosen = days.mapValues { (date, providers) ->
        val app = preferred[date]?.takeIf { it in providers } ?: requireNotNull(movementSource(providers))
        app to providers.getValue(app).units
    }
    val byApp = chosen.values.map { it.first }.distinct().associateWith { totals(it) }
    return chosen.mapValues { (date, source) ->
        val (app, fallback) = source
        app to (byApp.getValue(app)?.get(date) ?: fallback)
    }
}

internal data class RawMovement(val units: Long, val records: Int, val lastEnd: Instant, val crossesMidnight: Boolean)

/** Use exactly the same local-day split in Settings and in the sync fallback. */
internal fun rawMovementDays(
    records: List<MovementInterval>, start: LocalDate, end: LocalDate, zone: ZoneId,
): Map<LocalDate, Map<String, RawMovement>> {
    val days = mutableMapOf<LocalDate, MutableMap<String, RawMovement>>()
    for (record in records) {
        val crossing = record.start.atZone(zone).toLocalDate() != record.end.minusNanos(1).atZone(zone).toLocalDate()
        splitMovement(record.start, record.end, record.units, zone) { date, count ->
            if (date in start..end) {
                val providers = days.getOrPut(date) { mutableMapOf() }
                val old = providers[record.app]
                providers[record.app] = RawMovement(
                    (old?.units ?: 0L) + count, (old?.records ?: 0) + 1,
                    maxOf(old?.lastEnd ?: record.end, record.end), crossing || old?.crossesMidnight == true,
                )
            }
        }
    }
    return days
}

/** Null means the query failed. An empty result means no total was provided. */
internal suspend fun movementTotals(
    hc: HealthConnectClient, metric: MovementMetric, app: String, start: LocalDate, end: LocalDate,
): Map<LocalDate, Long?>? = try {
    hc.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(
        metrics = when (metric) {
            MovementMetric.Steps -> setOf(StepsRecord.COUNT_TOTAL)
            MovementMetric.Distance -> setOf(DistanceRecord.DISTANCE_TOTAL)
        },
        timeRangeFilter = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay()),
        timeRangeSlicer = Period.ofDays(1),
        dataOriginFilter = setOf(DataOrigin(app)),
    )).associate { bucket ->
        bucket.startTime.toLocalDate() to when (metric) {
            MovementMetric.Steps -> bucket.result[StepsRecord.COUNT_TOTAL]
            MovementMetric.Distance -> bucket.result[DistanceRecord.DISTANCE_TOTAL]?.inMeters?.millimetres()
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppLog.i("hc", "Daily $metric aggregation unavailable: ${e.javaClass.simpleName}")
    null
}

/** Fallback when a provider supplies intervals but no aggregate. Apportion
 * crossings by elapsed time, rounding cumulative totals so no units disappear at midnight. */
internal inline fun splitMovement(
    start: Instant, end: Instant, count: Long, zone: ZoneId, emit: (LocalDate, Long) -> Unit,
) {
    var day = start.atZone(zone).toLocalDate()
    var used = 0L
    while (true) {
        val next = day.plusDays(1)
        val boundary = next.atStartOfDay(zone).toInstant()
        if (boundary >= end) {
            emit(day, count - used)
            break
        }
        val share = (boundary.toEpochMilli() - start.toEpochMilli()).toDouble() /
            (end.toEpochMilli() - start.toEpochMilli()).coerceAtLeast(1)
        val cumulative = (count * share).roundToLong()
        emit(day, cumulative - used)
        used = cumulative
        day = next
    }
}

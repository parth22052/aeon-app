package app.helio.data

import androidx.health.connect.client.HealthConnectClient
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

/** Raw records identify the provider for each day. Ask Health Connect for its daily total
 * filtered to that provider, so phone steps cannot be added to a strap's count. */
internal suspend fun dailySteps(
    hc: HealthConnectClient, records: List<StepsRecord>, start: LocalDate, end: LocalDate, zone: ZoneId,
): Map<LocalDate, Pair<String, Int>> {
    val days = rawStepDays(records.map { it.asStepInterval() }, start, end, zone)
    val chosen = days.mapValues { (_, providers) ->
        val app = requireNotNull(Origins.pick(providers.mapValues { it.value.records }))
        app to providers.getValue(app).count
    }
    val totals = chosen.values.map { it.first }.distinct().associateWith { app ->
        stepTotals(hc, app, start, end)
    }
    return chosen.mapValues { (date, source) ->
        val (app, fallback) = source
        app to (totals.getValue(app)?.get(date) ?: fallback).toInt()
    }
}

internal data class StepInterval(val app: String, val start: Instant, val end: Instant, val count: Long)

internal fun StepsRecord.asStepInterval() =
    StepInterval(metadata.dataOrigin.packageName, startTime, endTime, count)

internal data class RawSteps(val count: Long, val records: Int, val lastEnd: Instant, val crossesMidnight: Boolean)

/** Use exactly the same local-day split in Settings and in the sync fallback. */
internal fun rawStepDays(
    records: List<StepInterval>, start: LocalDate, end: LocalDate, zone: ZoneId,
): Map<LocalDate, Map<String, RawSteps>> {
    val days = mutableMapOf<LocalDate, MutableMap<String, RawSteps>>()
    for (record in records) {
        val crossing = record.start.atZone(zone).toLocalDate() != record.end.minusNanos(1).atZone(zone).toLocalDate()
        splitSteps(record.start, record.end, record.count, zone) { date, count ->
            if (date in start..end) {
                val providers = days.getOrPut(date) { mutableMapOf() }
                val old = providers[record.app]
                providers[record.app] = RawSteps(
                    (old?.count ?: 0L) + count, (old?.records ?: 0) + 1,
                    maxOf(old?.lastEnd ?: record.end, record.end), crossing || old?.crossesMidnight == true,
                )
            }
        }
    }
    return days
}

/** Null means the query failed. An empty result means no total was provided. */
internal suspend fun stepTotals(
    hc: HealthConnectClient, app: String, start: LocalDate, end: LocalDate,
): Map<LocalDate, Long?>? = try {
    hc.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(
        metrics = setOf(StepsRecord.COUNT_TOTAL),
        timeRangeFilter = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay()),
        timeRangeSlicer = Period.ofDays(1),
        dataOriginFilter = setOf(DataOrigin(app)),
    )).associate { it.startTime.toLocalDate() to it.result[StepsRecord.COUNT_TOTAL] }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppLog.i("hc", "Daily step aggregation unavailable: ${e.javaClass.simpleName}")
    null
}

/** Fallback for older providers. A record has no individual step timestamps. Apportion
 * crossings by elapsed time, rounding cumulative totals so no steps disappear at midnight. */
internal inline fun splitSteps(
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

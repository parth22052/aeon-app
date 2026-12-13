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
    val days = mutableMapOf<LocalDate, MutableMap<String, MutableList<Long>>>()
    for (record in records) {
        val app = record.metadata.dataOrigin.packageName
        splitSteps(record.startTime, record.endTime, record.count, zone) { date, count ->
            if (date in start..end) days.getOrPut(date) { mutableMapOf() }.getOrPut(app) { mutableListOf() }.add(count)
        }
    }
    val chosen = days.mapValues { (_, providers) ->
        val app = requireNotNull(Origins.pick(providers.mapValues { it.value.size }))
        app to providers.getValue(app).sum()
    }
    val totals = chosen.values.map { it.first }.distinct().associateWith { app ->
        try {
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
            emptyMap()
        }
    }
    return chosen.mapValues { (date, source) ->
        val (app, fallback) = source
        app to (totals.getValue(app)[date] ?: fallback).toInt()
    }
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

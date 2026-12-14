package app.helio.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val ZEPP_PACKAGE = "com.huami.watch.hmwatchmanager"

/** Optional reference typed from Zepp. Never written to Room or included in the activity totals. */
internal fun parseZeppValue(text: String, metric: MovementMetric): Long? {
    val number = text.trim()
    return when (metric) {
        MovementMetric.Steps -> number.takeIf { it.matches(Regex("[0-9]{1,9}")) }?.toLongOrNull()
        MovementMetric.Distance -> number.replace(',', '.')
            .takeIf { it.matches(Regex("[0-9]{1,6}([.][0-9]{1,3})?")) }
            ?.toBigDecimalOrNull()?.movePointRight(6)?.longValueExact()
    }
}

// Zepp shows hundredths of a km. Compare the same displayed precision on both sides.
internal fun displayedUnits(value: Long, metric: MovementMetric): Long = when (metric) {
    MovementMetric.Steps -> value
    MovementMetric.Distance -> ((value + 5000L) / 10000L) * 10000L
}

/** A shared interval can cover more than one hour. Never invent its hourly breakdown.
 * Separate missing hours from explicit zeroes, and keep DST repeats in elapsed order. */
internal data class SharedHour(val start: Instant, val end: Instant, val count: Int, val exactUnits: Long?)
internal data class RecordCoverage(val hours: List<SharedHour>, val lastModified: Instant?)

internal fun recordCoverage(
    records: List<MovementInterval>, source: String, date: LocalDate, zone: ZoneId,
): RecordCoverage {
    val start = date.atStartOfDay(zone).toInstant()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    val rows = records.filter { it.app == source && it.start < end && it.end > start }
    val hours = buildList {
        var from = start
        while (from < end) {
            val until = minOf(from.plusSeconds(3600), end)
            val shared = rows.filter { it.start < until && it.end > from }
            val exact = shared.isNotEmpty() && shared.all { it.start >= from && it.end <= until }
            add(SharedHour(from, until, shared.size, if (exact) shared.sumOf { it.units } else null))
            from = until
        }
    }
    return RecordCoverage(hours, rows.mapNotNull { it.modified }.filter { it > Instant.EPOCH }.maxOrNull())
}

internal sealed interface MovementCheck {
    object NoAccess : MovementCheck
    object Unavailable : MovementCheck
    object Failed : MovementCheck
    data class Result(
        val source: String?,
        val raw: RawMovement?,
        val total: Long?,
        val aggregateFailed: Boolean,
        val coverage: RecordCoverage? = null,
    ) : MovementCheck {
        fun difference(saved: Long?, savedSource: String?, metric: MovementMetric = MovementMetric.Steps): Long? =
            if (saved != null && total != null && source != null && source == savedSource)
                displayedUnits(total, metric) - displayedUnits(saved, metric)
            else null

        fun exportGap(zepp: Long, metric: MovementMetric): Long? =
            if (source == ZEPP_PACKAGE && raw != null)
                displayedUnits(zepp, metric) - displayedUnits(raw.units, metric)
            else null
    }
}

// Keep Zepp visible even if Aeon's last successful sync used a different source.
internal fun diagnosticSource(providers: Map<String, RawMovement>, saved: String?): String? = when {
    ZEPP_PACKAGE in providers -> ZEPP_PACKAGE
    saved != null && saved in providers -> saved
    else -> movementSource(providers) ?: saved
}

/** A fresh, read-only snapshot. Never log records, persist a second copy or trigger a sync. */
internal suspend fun checkMovement(context: Context, date: LocalDate, metric: MovementMetric, savedSource: String?): MovementCheck =
    withContext(Dispatchers.IO) {
        try {
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE)
                return@withContext MovementCheck.Unavailable
            val hc = HealthConnectClient.getOrCreate(context)
            val type = when (metric) {
                MovementMetric.Steps -> StepsRecord::class
                MovementMetric.Distance -> DistanceRecord::class
            }
            val permission = HealthPermission.getReadPermission(type)
            if (permission !in hc.permissionController.getGrantedPermissions())
                return@withContext MovementCheck.NoAccess

            val zone = ZoneId.systemDefault()
            // Include records beginning the previous day that run past local midnight.
            val range = TimeRangeFilter.between(date.minusDays(1).atStartOfDay(), date.plusDays(1).atStartOfDay())
            val records = mutableListOf<MovementInterval>()
            var token: String? = null
            do {
                // A failed page invalidates the comparison. Never show a partial total.
                val page = hc.readRecords(ReadRecordsRequest(
                    recordType = type, timeRangeFilter = range, pageToken = token,
                ))
                page.records.mapTo(records) {
                    when (it) {
                        is StepsRecord -> it.asMovementInterval()
                        is DistanceRecord -> it.asMovementInterval()
                        else -> error("Unexpected movement record")
                    }
                }
                token = page.pageToken
            } while (!token.isNullOrEmpty())
            val providers = rawMovementDays(records, date, date, zone)[date].orEmpty()
            val source = diagnosticSource(providers, savedSource)
                ?: return@withContext MovementCheck.Result(null, null, null, false)
            val totals = movementTotals(hc, metric, source, date, date)
            MovementCheck.Result(source, providers[source], totals?.get(date), totals == null,
                recordCoverage(records, source, date, zone))
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            MovementCheck.NoAccess
        } catch (_: Exception) {
            MovementCheck.Failed
        }
    }

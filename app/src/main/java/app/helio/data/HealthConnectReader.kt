package app.helio.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.*

/**
 * Reads what Zepp wrote into Health Connect. Every metric is optional: if a type has no
 * records (e.g. HRV may not arrive from Zepp), the field stays null.
 */
class HealthConnectReader(private val ctx: Context) {
    val permissions = setOf(
        HeartRateRecord::class, HeartRateVariabilityRmssdRecord::class, RestingHeartRateRecord::class,
        SleepSessionRecord::class, StepsRecord::class, OxygenSaturationRecord::class,
        RespiratoryRateRecord::class,
    ).map { HealthPermission.getReadPermission(it) }.toSet()

    fun available() = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE

    suspend fun hasPermissions(): Boolean =
        HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions().containsAll(permissions)

    private suspend fun <T : Record> all(hc: HealthConnectClient, cls: kotlin.reflect.KClass<T>, range: TimeRangeFilter): List<T> {
        val out = mutableListOf<T>(); var tok: String? = null
        do {
            val r = hc.readRecords(ReadRecordsRequest(recordType = cls, timeRangeFilter = range, pageToken = tok))
            out += r.records; tok = r.pageToken
        } while (!tok.isNullOrEmpty())
        return out
    }

    suspend fun readDays(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<DailyMetrics> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())

        val rhr = all(hc, RestingHeartRateRecord::class, range)
            .groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { e -> e.value.map { it.beatsPerMinute }.average() }
        val hrv = all(hc, HeartRateVariabilityRmssdRecord::class, range)
            .groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { e -> e.value.map { it.heartRateVariabilityMillis }.average() }
        val spo2 = all(hc, OxygenSaturationRecord::class, range)
            .groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { e -> e.value.map { it.percentage.value }.average() }
        val resp = all(hc, RespiratoryRateRecord::class, range)
            .groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { e -> e.value.map { it.rate }.average() }
        // Sleep is attributed to the day the session ends.
        val sleep = all(hc, SleepSessionRecord::class, range)
            .groupBy { it.endTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }.toInt() }
        val steps = hc.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(
            setOf(StepsRecord.COUNT_TOTAL), range,
            Period.ofDays(1))).associate { it.startTime.toLocalDate() to it.result[StepsRecord.COUNT_TOTAL]?.toInt() }

        return (0 until days).map { i ->
            val d = start.plusDays(i.toLong())
            DailyMetrics(d.toString(), rhr[d]?.toInt(), hrv[d], sleep[d], steps[d], spo2[d],
                null /* skin temp: read later once verified on a real Helio */, resp[d])
        }
    }
}

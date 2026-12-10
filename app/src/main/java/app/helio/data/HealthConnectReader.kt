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
    /** Every read permission Aeon would like, before asking the device what it knows about. */
    private val wantedReadPermissions = setOf(
        HeartRateRecord::class, HeartRateVariabilityRmssdRecord::class, RestingHeartRateRecord::class,
        SleepSessionRecord::class, StepsRecord::class, OxygenSaturationRecord::class,
        RespiratoryRateRecord::class, ExerciseSessionRecord::class, DistanceRecord::class,
        TotalCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord::class,
    ).map { HealthPermission.getReadPermission(it) }

    /** What Aeon asks for at runtime: the wanted set, minus anything this device cannot define. */
    val permissions: Set<String> = wantedReadPermissions
        // A permission the device does not know can never be granted, which would leave
        // hasPermissions() false forever and the app stuck on "no access" while everything else works.
        // checkPermission answers UNKNOWN for a permission this platform cannot resolve, which is the
        // exact question. getPermissionInfo found the two calorie permissions because Health Connect's
        // own manifest declares them, but the platform can never grant them, so asking for them left
        // hasPermissions() false forever and the app stuck on "no access" with the data sitting there.
        .filter { name ->
            ctx.packageManager.checkPermission(name, ctx.packageName) != android.content.pm.PackageManager.PERMISSION_UNKNOWN
        }
        .toSet()

    /** What the manifest declares, which is not the same thing as what the app asks for. */
    private fun declared(): Set<String> = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions?.toSet().orEmpty()
    }.getOrDefault(emptySet())

    /**
     * One line per permission with the four stages that can each fail on their own: declared in the
     * manifest, requested at runtime, granted by the system, and counted by the app's own check. A
     * single boolean cannot tell a manifest gap from a request gap from a check bug.
     */
    suspend fun permissionReport(): List<String> {
        val granted = HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions()
        val declared = declared()
        return wantedReadPermissions.sorted().map { p ->
            val short = p.substringAfterLast('.')
            "$short declared=${declared.contains(p)} requested=${permissions.contains(p)} granted=${granted.contains(p)}"
        }
    }

    fun available() = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE

    suspend fun hasPermissions(): Boolean = missingPermissions().isEmpty()

    /**
     * The permissions Aeon asks for that this device has not granted. Naming them is the difference
     * between "no access" and knowing which one, which is the whole difficulty of a Health Connect
     * permission problem.
     */
    suspend fun missingPermissions(): Set<String> =
        permissions - HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions()

    private suspend fun <T : Record> all(hc: HealthConnectClient, cls: kotlin.reflect.KClass<T>, range: TimeRangeFilter): List<T> {
        val out = mutableListOf<T>(); var tok: String? = null
        do {
            val r = hc.readRecords(ReadRecordsRequest(recordType = cls, timeRangeFilter = range, pageToken = tok))
            out += r.records; tok = r.pageToken
        } while (!tok.isNullOrEmpty())
        return out
    }

    suspend fun readDays(days: Int, zone: ZoneId = ZoneId.systemDefault(), profile: app.helio.domain.Profile = app.helio.domain.Profile()): List<DailyMetrics> {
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
        val mainSleep = all(hc, SleepSessionRecord::class, range)
            .groupBy { it.endTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.maxByOrNull { Duration.between(it.startTime, it.endTime).toMinutes() }!! }
        val steps = hc.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(
            setOf(StepsRecord.COUNT_TOTAL), range,
            Period.ofDays(1))).associate { it.startTime.toLocalDate() to it.result[StepsRecord.COUNT_TOTAL]?.toInt() }
        // Separate requests per metric rather than one mixed request: a single unsupported metric
        // in a combined request fails the whole read, and a missing type must not cost us the rest.
        // Distance is summed from the records rather than aggregated, because each record carries the
        // app that wrote it. The strap has no GPS, so an outdoor session's distance can come from the
        // phone instead, and the screen has to be able to say which number it is showing.
        val distanceRows = all(hc, DistanceRecord::class, range)
        val distance = distanceRows.groupBy { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.sumOf { it.distance.inMeters } }
        val distanceOrigin = distanceRows.groupBy { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.map { it.metadata.dataOrigin.packageName }.distinct() }
        // Calories are summed from the records rather than aggregated: the aggregate metric
        // constants differ between Health Connect client versions, and the record's own energy
        // field is the stable way in.
        val activeKcal = all(hc, ActiveCaloriesBurnedRecord::class, range)
            .groupBy { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.sumOf { it.energy.inKilocalories } }
        val totalKcal = all(hc, TotalCaloriesBurnedRecord::class, range)
            .groupBy { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.sumOf { it.energy.inKilocalories } }

        val hrByDay = HashMap<LocalDate, HashMap<Long, MutableList<Long>>>()
        for (r in all(hc, HeartRateRecord::class, range)) for (smp in r.samples) {
            hrByDay.getOrPut(smp.time.atZone(zone).toLocalDate()) { HashMap() }
                .getOrPut(smp.time.epochSecond / 60) { mutableListOf() }.add(smp.beatsPerMinute)
        }
        val recentRhr = rhr.entries.sortedByDescending { it.key }.take(14).map { it.value }
        val dayResting = if (recentRhr.isNotEmpty()) app.helio.domain.Stats.median(recentRhr) else 60.0
        val maxHr = profile.maxHrOrEstimate()

        return (0 until days).map { i ->
            val d = start.plusDays(i.toLong())
            DailyMetrics(d.toString(), rhr[d]?.toInt(), hrv[d], sleep[d], steps[d], spo2[d],
                null /* skin temp: read later once verified on a real Helio */, resp[d],
                bedMinute = mainSleep[d]?.let { s -> s.startTime.atZone(zone).let { z -> z.hour * 60 + z.minute }.let { m -> if (m < 720) m + 1440 else m } },
                wakeMinute = mainSleep[d]?.let { s -> s.endTime.atZone(zone).let { z -> z.hour * 60 + z.minute } },
                strain = hrByDay[d]?.let { m -> app.helio.domain.Load.strainForDay(m.mapValues { it.value.average() }, dayResting, maxHr, profile.male, d == end) },
                distanceM = distance[d],
                distanceOrigin = distanceOrigin[d]?.let { origins -> origins.joinToString(",") },
                activeKcal = activeKcal[d],
                totalKcal = totalKcal[d],
                deepMin = stageMin(mainSleep[d], SleepSessionRecord.STAGE_TYPE_DEEP),
                lightMin = stageMin(mainSleep[d], SleepSessionRecord.STAGE_TYPE_LIGHT),
                remMin = stageMin(mainSleep[d], SleepSessionRecord.STAGE_TYPE_REM),
                awakeMin = stageMin(mainSleep[d], SleepSessionRecord.STAGE_TYPE_AWAKE),
            )
        }
    }

    /**
     * Heart rate per minute for the last few days, averaged within each minute. This is what the day
     * chart draws. A day with no samples produces no rows at all, so the chart can say it has nothing
     * rather than draw a flat line at zero.
     */
    suspend fun readHrSamples(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<HrSample> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())
        val out = HashMap<Pair<String, Int>, MutableList<Long>>()
        for (r in all(hc, HeartRateRecord::class, range)) for (smp in r.samples) {
            val z = smp.time.atZone(zone)
            out.getOrPut(z.toLocalDate().toString() to (z.hour * 60 + z.minute)) { mutableListOf() }.add(smp.beatsPerMinute)
        }
        return out.map { (k, v) -> HrSample(k.first, k.second, v.average()) }.sortedWith(compareBy({ it.day }, { it.minute }))
    }

    /**
     * Oxygen saturation readings over the last few days, at the minute they were recorded. A night
     * with no readings produces no rows, so the trend can say it has nothing instead of drawing a
     * flat line at a number nobody measured.
     */
    suspend fun readSpo2Samples(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<Spo2Sample> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())
        return all(hc, OxygenSaturationRecord::class, range).map { r ->
            val z = r.time.atZone(zone)
            Spo2Sample(z.toLocalDate().toString(), z.hour * 60 + z.minute, r.percentage.value)
        }.sortedWith(compareBy({ it.day }, { it.minute }))
    }

    /**
     * Minutes in one sleep stage for a session, or null when the session carries no stages at all.
     * Null and zero mean different things here: Zepp sending no stage detail is not a night with no
     * deep sleep, and the screen must be able to say which.
     */
    private fun stageMin(s: SleepSessionRecord?, type: Int): Int? {
        val stages = s?.stages ?: return null
        if (stages.isEmpty()) return null
        val mins = stages.filter { it.stage == type }
            .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
        return mins.toInt()
    }

    /**
     * Exercise sessions as Health Connect holds them. typeId is left unresolved on purpose: the
     * label mapping belongs with the screen that shows it, so a wrong constant cannot silently
     * relabel a workout here.
     */
    suspend fun readSessions(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<ExerciseSession> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())
        return all(hc, ExerciseSessionRecord::class, range).map { r ->
            ExerciseSession(
                id = r.metadata.id,
                typeId = r.exerciseType,
                startMs = r.startTime.toEpochMilli(),
                endMs = r.endTime.toEpochMilli(),
                title = r.title?.takeIf { it.isNotBlank() },
            )
        }
    }
}

package app.helio.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.helio.AppLog
import app.helio.ble.HrMinutes
import java.time.*

/**
 * Reads what Zepp wrote into Health Connect. Every metric is optional: if a type has no records
 * (e.g. HRV may not arrive from Zepp), the field stays null.
 *
 * One value, one source. Records are grouped by the app that wrote them, and each metric for each
 * day is taken from a single app: the strap when it wrote anything for that day, otherwise one
 * other app. Two apps' numbers are never averaged and never added together, because a blend is a
 * number neither app measured. Which app a value came from is stored with it, so the screen can
 * say when something is not the strap's.
 */
class HealthConnectReader(
    private val ctx: Context,
    /**
     * Live strap minutes from the Bluetooth heart rate link, epoch minute to bpm. Empty when the link
     * has not been used. Health Connect stays the history store; this only fills the minutes the strap
     * measured live.
     */
    private val bleMinutes: Map<Long, Double> = emptyMap(),
) {
    /** Every read permission Aeon would like, before asking the device what it knows about. */
    private val wantedReadPermissions = setOf(
        HeartRateRecord::class, HeartRateVariabilityRmssdRecord::class, RestingHeartRateRecord::class,
        SleepSessionRecord::class, StepsRecord::class, OxygenSaturationRecord::class,
        RespiratoryRateRecord::class, ExerciseSessionRecord::class, DistanceRecord::class,
        TotalCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord::class, SkinTemperatureRecord::class,
    ).map { HealthPermission.getReadPermission(it) }

    /**
     * What Aeon asks for at runtime. It asks for everything it wants, and then judges access by what
     * it actually got.
     *
     * An earlier version tried to pre-filter the ask down to permissions the device can grant, and
     * both filters failed: getPermissionInfo reports a permission as defined when some installed app
     * declares it, and checkPermission answers DENIED for a defined permission that has not been
     * granted yet, so it cannot tell "cannot be granted" from "not granted yet". The result was a
     * device that granted nine of eleven and a hasPermissions() that stayed false forever, which read
     * as "no access" while the data sat there. A permission the platform cannot grant simply never
     * appears in the granted set, so it is the granted set that decides, not the ask.
     */
    val permissions: Set<String> = wantedReadPermissions.toSet()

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
        val granted = granted()
        val declared = declared()
        // Lower-case, prefix stripped: AppLog scrubs any ALL_CAPS run of 24 characters or more into
        // "<token>", which is how the first version of this report lost the names it existed to show.
        val label = { p: String -> p.substringAfterLast('.').removePrefix("READ_").removePrefix("WRITE_").lowercase() }
        val rows = wantedReadPermissions.sorted().map { p ->
            "${label(p)} declared=${declared.contains(p)} requested=${permissions.contains(p)} granted=${granted.contains(p)}"
        }
        // A requested permission that never turns up granted is the case worth spelling out: the user
        // refused it, or this platform cannot grant it at all. Either way its metric reads empty while
        // the rest of the app works, and the log should say which one it is.
        val unreachable = permissions - granted
        return rows + ("access=${hasPermissions()}" +
            if (unreachable.isEmpty()) "" else " unreachable=" + unreachable.map(label).sorted().joinToString(","))
    }

    fun available() = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE

    /**
     * True once Aeon holds any of the permissions it asks for. A device that can grant nine of eleven
     * still has to read: the types it cannot reach come back empty and their cards say so, which is
     * the honest answer, and far better than calling a phone with nine permissions "no access".
     */
    suspend fun hasPermissions(): Boolean = (granted() intersect permissions).isNotEmpty()

    suspend fun granted(): Set<String> =
        HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions()

    /**
     * The permissions Aeon asks for that this device has not granted. Naming them is the difference
     * between "no access" and knowing which one, which is the whole difficulty of a Health Connect
     * permission problem.
     */
    suspend fun missingPermissions(): Set<String> = permissions - granted()

    /**
     * Every read goes through here, and a read that is refused comes back empty rather than throwing.
     * One ungranted type must cost only its own card: without this a device holding nine of eleven
     * permissions fails the whole sync on the first type it cannot read and shows nothing at all.
     */
    private suspend fun <T : Record> all(hc: HealthConnectClient, cls: kotlin.reflect.KClass<T>, range: TimeRangeFilter): List<T> {
        val out = mutableListOf<T>(); var tok: String? = null
        do {
            val r = runCatching {
                hc.readRecords(ReadRecordsRequest(recordType = cls, timeRangeFilter = range, pageToken = tok))
            }.getOrElse { e ->
                if (out.isEmpty()) AppLog.i("hc", "Read of ${cls.java.simpleName} skipped: ${e.javaClass.simpleName}")
                return out
            }
            out += r.records; tok = r.pageToken
        } while (!tok.isNullOrEmpty())
        return out
    }

    /** Records of one type, grouped by local day and then by the package of the app that wrote them. */
    private fun <T : Record> byDayThenOrigin(recs: List<T>, day: (T) -> LocalDate): Map<LocalDate, Map<String, List<T>>> =
        recs.groupBy(day).mapValues { (_, v) -> v.groupBy { it.metadata.dataOrigin.packageName } }

    /** Heart-rate samples, grouped by the local day of the sample and then by the app that wrote it. */
    private fun samplesByDayThenOrigin(
        recs: List<HeartRateRecord>,
        zone: ZoneId,
    ): Map<LocalDate, Map<String, List<HeartRateRecord.Sample>>> {
        val out = HashMap<LocalDate, HashMap<String, MutableList<HeartRateRecord.Sample>>>()
        for (r in recs) {
            val origin = r.metadata.dataOrigin.packageName
            for (s in r.samples) {
                out.getOrPut(s.time.atZone(zone).toLocalDate()) { HashMap() }
                    .getOrPut(origin) { mutableListOf() }.add(s)
            }
        }
        return out
    }

    /**
     * The one app a day's value comes from, and only that app's records. Null when the day has none,
     * which is what makes an absent value absent instead of a blend or a zero.
     */
    private fun <T> oneSource(byOrigin: Map<String, List<T>>?): Pair<String, List<T>>? {
        if (byOrigin.isNullOrEmpty()) return null
        val origin = Origins.pick(byOrigin.mapValues { it.value.size }) ?: return null
        val recs = byOrigin[origin] ?: return null
        return origin to recs
    }

    /**
     * True when this Health Connect cannot serve skin temperature at all, which is a device state and
     * not an empty dataset. The client library carries the record class on every API level, so a
     * platform without the feature fails the read instead of failing to compile, and the screen has to
     * be able to say "not available here" rather than "not provided" for a strap that was never read.
     */
    @Volatile
    var skinTempUnsupported: Boolean = false
        private set

    suspend fun readDays(days: Int, zone: ZoneId = ZoneId.systemDefault(), profile: app.helio.domain.Profile = app.helio.domain.Profile()): List<DailyMetrics> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())

        val rhrDay = byDayThenOrigin(all(hc, RestingHeartRateRecord::class, range)) { it.time.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        val hrvDay = byDayThenOrigin(all(hc, HeartRateVariabilityRmssdRecord::class, range)) { it.time.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        val spo2Day = byDayThenOrigin(all(hc, OxygenSaturationRecord::class, range)) { it.time.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        // Skin temperature is a series, not one reading per record: the record covers an interval and
        // carries its readings inside it as deltas from a baseline, and the reading time lives on each
        // delta. That shape is why the first two attempts (record.time, record.samples) did not
        // compile. Attributed to the day the series ends, like sleep.
        val skinRead = runCatching {
            byDayThenOrigin(all(hc, SkinTemperatureRecord::class, range)) { it.endTime.atZone(zone).toLocalDate() }
                .mapValues { oneSource(it.value) }
        }
        skinTempUnsupported = skinRead.isFailure
        val skinDay: Map<LocalDate, Pair<String, List<SkinTemperatureRecord>>?> = skinRead.getOrElse { emptyMap() }
        val respDay = byDayThenOrigin(all(hc, RespiratoryRateRecord::class, range)) { it.time.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        // Sleep is attributed to the day the session ends.
        val sleepDay = byDayThenOrigin(all(hc, SleepSessionRecord::class, range)) { it.endTime.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        val stepsDay = dailySteps(hc, all(hc, StepsRecord::class, range), start, end, zone)
        // Distance and energy are summed from the records rather than aggregated, because each record
        // carries the app that wrote it: an aggregate over every origin would add the phone's number
        // to the strap's. Summed within one origin, they are that origin's total.
        val distanceDay = byDayThenOrigin(all(hc, DistanceRecord::class, range)) { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        val activeDay = byDayThenOrigin(all(hc, ActiveCaloriesBurnedRecord::class, range)) { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        val totalDay = byDayThenOrigin(all(hc, TotalCaloriesBurnedRecord::class, range)) { it.startTime.atZone(zone).toLocalDate() }
            .mapValues { oneSource(it.value) }
        val hrDay = samplesByDayThenOrigin(all(hc, HeartRateRecord::class, range), zone)
            .mapValues { oneSource(it.value) }
        // The live strap's minutes, by local day, so they can be merged minute by minute below.
        val bleByDay: Map<LocalDate, Map<Long, Double>> = bleMinutes.entries
            .groupBy { Instant.ofEpochSecond(it.key * 60).atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.associate { it.key to it.value } }

        // The strain baseline is the median of the last 14 days that have a resting HR, each day
        // already reduced to one app's number.
        val recentRhr = rhrDay.entries.sortedByDescending { it.key }.take(14)
            .mapNotNull { it.value?.second?.map { r -> r.beatsPerMinute }?.average() }
        // No resting HR anywhere in the window means no strain. A 60.0 stand-in turned a missing
        // input into a bar reading 0.0, which is a number nothing measured: a day with no resting HR
        // shows a dash instead, and so does a day whose own resting HR is missing.
        val dayResting = recentRhr.takeIf { it.isNotEmpty() }?.let { app.helio.domain.Stats.median(it) }
        val maxHr = profile.maxHrOrEstimate()

        return (0 until days).map { i ->
            val d = start.plusDays(i.toLong())
            val sleep = sleepDay[d]
            // Match the headline, bed/wake times, scores and stage breakdown to the same night.
            val main = sleep?.second?.maxByOrNull { Duration.between(it.startTime, it.endTime) }
            val night = main?.let { session ->
                val timeline = SleepTimeline.from(session)
                if (timeline.intervals.isEmpty() || d.isBefore(end.minusDays(6))) timeline
                else {
                    // A night can span two calendar days. Only use samples from the sleep provider.
                    val dates = listOf(session.startTime.atZone(zone).toLocalDate(), d).distinct()
                    val pulse = dates.mapNotNull { hrDay[it] }.filter { it.first == sleep.first }
                        .flatMap { it.second }.filter { it.time >= session.startTime && it.time < session.endTime }
                        .map { it.time.toEpochMilli() to it.beatsPerMinute.toDouble() }
                    val breathing = dates.mapNotNull { respDay[it] }.filter { it.first == sleep.first }
                        .flatMap { it.second }.filter { it.time >= session.startTime && it.time < session.endTime }
                        .map { it.time.toEpochMilli() to it.rate }
                    timeline.withVitals(pulse, breathing)
                }
            }
            // Strain from one app's samples only: a minute is that app's reading, not the mean of two.
            // A minute the live strap measured replaces the Health Connect minute outright.
            val hcMinuteHr = hrDay[d]?.second
                ?.groupBy { it.time.epochSecond / 60 }
                ?.mapValues { e -> e.value.map { it.beatsPerMinute }.average() }
                .orEmpty()
            val bleToday = bleByDay[d].orEmpty()
            val minuteHr = HrMinutes.merge(hcMinuteHr, bleToday)
            val ownRhr = rhrDay[d]?.second?.map { r -> r.beatsPerMinute }?.average()
            val strainToday = if (dayResting == null || ownRhr == null) null
            else minuteHr.takeIf { it.isNotEmpty() }
                ?.let { app.helio.domain.Load.strainForDay(it, dayResting, maxHr, profile.male, d == end) }
            // Energy: a total has to include the active figure, so the pair is only usable when one
            // app wrote both. Zepp writes activity energy and not always a total, and the phone writes
            // a total that covers only what the phone itself tracked. Taking the strap's active next
            // to the phone's total is what put "Active energy 117 kcal" above "Total energy 32 kcal"
            // on the same card, which cannot be true. Where the two do not come from one app, or the
            // total is below active, the total is stored as absent rather than as a wrong number.
            val activeKcalToday = activeDay[d]?.second?.sumOf { it.energy.inKilocalories }
            val rawTotalKcal = totalDay[d]?.second?.sumOf { it.energy.inKilocalories }
            val totalUsable = rawTotalKcal != null && when {
                activeDay[d] == null -> true
                totalDay[d]?.first != activeDay[d]?.first -> false
                activeKcalToday == null -> true
                else -> rawTotalKcal >= activeKcalToday
            }
            DailyMetrics(
                day = d.toString(),
                restingHr = rhrDay[d]?.second?.map { it.beatsPerMinute }?.average()?.toInt(),
                hrvMs = hrvDay[d]?.second?.map { it.heartRateVariabilityMillis }?.average(),
                sleepMinutes = night?.asleepMinutes,
                sleepTimeline = night,
                steps = stepsDay[d]?.second,
                spo2Pct = spo2Day[d]?.second?.map { it.percentage.value }?.average(),
                skinTempDeltaC = skinDay[d]?.second?.flatMap { it.deltas }?.map { it.delta.inCelsius }
                    ?.takeIf { it.isNotEmpty() }?.average(),
                respRate = respDay[d]?.second?.map { it.rate }?.average(),
                strain = strainToday,
                bedMinute = main?.let { s -> s.startTime.atZone(zone).let { z -> z.hour * 60 + z.minute }.let { m -> if (m < 720) m + 1440 else m } },
                wakeMinute = main?.let { s -> s.endTime.atZone(zone).let { z -> z.hour * 60 + z.minute } },
                distanceM = distanceDay[d]?.second?.sumOf { it.distance.inMeters },
                distanceOrigin = distanceDay[d]?.first,
                activeKcal = activeKcalToday,
                totalKcal = if (totalUsable) rawTotalKcal else null,
                deepMin = night?.minutes(SleepPhase.Deep),
                lightMin = night?.minutes(SleepPhase.Light),
                remMin = night?.minutes(SleepPhase.Rem),
                awakeMin = night?.minutes(SleepPhase.Awake),
                restingHrSrc = rhrDay[d]?.first,
                hrvSrc = hrvDay[d]?.first,
                sleepSrc = sleep?.first,
                stepsSrc = stepsDay[d]?.first,
                spo2Src = spo2Day[d]?.first,
                respSrc = respDay[d]?.first,
                strainSrc = if (strainToday == null) null else if (bleToday.isNotEmpty()) Origins.BLE else hrDay[d]?.first,
                activeKcalSrc = activeDay[d]?.first,
                totalKcalSrc = if (totalUsable) totalDay[d]?.first else null,
                skinTempSrc = skinDay[d]?.first,
            )
        }
    }

    /**
     * Heart rate per minute for the last few days, averaged within each minute and taken from one
     * app per day. This is what the day chart draws. A day with no samples produces no rows at all,
     * so the chart can say it has nothing rather than draw a flat line at zero.
     */
    suspend fun readHrSamples(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<HrSample> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())
        val out = LinkedHashMap<Pair<String, Int>, HrSample>()
        for ((day, byOrigin) in samplesByDayThenOrigin(all(hc, HeartRateRecord::class, range), zone)) {
            val pick = oneSource(byOrigin) ?: continue
            pick.second.groupBy { s -> s.time.atZone(zone).let { z -> z.hour * 60 + z.minute } }
                .forEach { (minute, v) -> out[day.toString() to minute] = HrSample(day.toString(), minute, v.map { it.beatsPerMinute }.average(), pick.first) }
        }
        // A minute the live strap measured replaces the Health Connect minute for that minute, and
        // is marked as the strap's: it carries no marker on screen because it is the same strap.
        for ((epochMinute, bpm) in bleMinutes) {
            val z = Instant.ofEpochSecond(epochMinute * 60).atZone(zone)
            val day = z.toLocalDate().toString()
            val minute = z.hour * 60 + z.minute
            out[day to minute] = HrSample(day, minute, bpm, Origins.BLE)
        }
        return out.values.sortedWith(compareBy({ it.day }, { it.minute }))
    }

    /**
     * Oxygen saturation readings over the last few days, at the minute they were recorded, from one
     * app per day. A night with no readings produces no rows, so the trend can say it has nothing
     * instead of drawing a flat line at a number nobody measured.
     */
    suspend fun readSpo2Samples(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<Spo2Sample> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())
        val out = mutableListOf<Spo2Sample>()
        for ((day, byOrigin) in byDayThenOrigin(all(hc, OxygenSaturationRecord::class, range)) { it.time.atZone(zone).toLocalDate() }) {
            val pick = oneSource(byOrigin) ?: continue
            for (r in pick.second) {
                val z = r.time.atZone(zone)
                out += Spo2Sample(day.toString(), z.hour * 60 + z.minute, r.percentage.value, pick.first)
            }
        }
        return out.sortedWith(compareBy({ it.day }, { it.minute }))
    }

    /**
     * Exercise sessions as Health Connect holds them. typeId is left unresolved on purpose: the
     * label mapping belongs with the screen that shows it, so a wrong constant cannot silently
     * relabel a workout here.
     *
     * The same workout written by two apps is one workout: the strap's copy wins, and the app that
     * wrote it is kept so the screen can name it.
     */
    suspend fun readSessions(days: Int, zone: ZoneId = ZoneId.systemDefault()): List<ExerciseSession> {
        val hc = HealthConnectClient.getOrCreate(ctx)
        val end = LocalDate.now(zone); val start = end.minusDays(days - 1L)
        val range = TimeRangeFilter.between(start.atStartOfDay(), end.plusDays(1).atStartOfDay())
        return all(hc, ExerciseSessionRecord::class, range)
            .groupBy { Triple(it.exerciseType, it.startTime.toEpochMilli(), it.endTime.toEpochMilli()) }
            .map { (_, group) ->
                val r = group.firstOrNull { Origins.isStrap(it.metadata.dataOrigin.packageName) }
                    ?: group.minByOrNull { it.metadata.id }
                    ?: group.first()
                ExerciseSession(
                    id = r.metadata.id,
                    typeId = r.exerciseType,
                    startMs = r.startTime.toEpochMilli(),
                    endMs = r.endTime.toEpochMilli(),
                    title = r.title?.takeIf { it.isNotBlank() },
                    origin = r.metadata.dataOrigin.packageName,
                )
            }
            .sortedByDescending { it.startMs }
    }
}

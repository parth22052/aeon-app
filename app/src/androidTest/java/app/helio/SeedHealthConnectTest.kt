package app.helio

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.*
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Percentage
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.*

/**
 * CI only: writes 21 days of sample data into the emulator's Health Connect. Never part of the phone APK.
 *
 * -e mode full    every type the app reads, including three kinds of workout (default)
 * -e mode partial sleep, resting HR and heart rate only: no HRV, SpO2, breathing rate or steps
 *
 * Partial exists because that is the shape of data if Zepp shares only some types, and the app has
 * to look honest in that state, not just in the full one.
 */
class SeedHealthConnectTest {
    @Test fun seed() { runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("mode") ?: "full"
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val hc = HealthConnectClient.getOrCreate(ctx)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val recs = mutableListOf<Record>()
        // Health Connect rejects any record dated in the future, and a CI run starts around midnight,
        // so today's 06:30 sleep and 09:00 steps were being rejected and today came back empty.
        val cap = Instant.now().minusSeconds(600)
        fun at(d: LocalDate, h: Int, m: Int): Instant = minOf(d.atTime(h, m).atZone(zone).toInstant(), cap)
        for (i in 0..20) {
            val d = today.minusDays(i.toLong())
            val off = zone.rules.getOffset(d.atStartOfDay(zone).toInstant())
            val wiggle = (i * 7 % 5)
            val end = at(d, 6, 30)
            val start = end.minus(Duration.ofMinutes(430L + wiggle * 6))
            fun stage(a: Long, b: Long, t: Int) = SleepSessionRecord.Stage(start.plus(Duration.ofMinutes(a)), start.plus(Duration.ofMinutes(b)), t)
            val total = Duration.between(start, end).toMinutes()
            recs += SleepSessionRecord(start, off, end, off, stages = listOf(
                stage(0, 200, SleepSessionRecord.STAGE_TYPE_LIGHT), stage(200, 280, SleepSessionRecord.STAGE_TYPE_DEEP),
                stage(280, 360, SleepSessionRecord.STAGE_TYPE_REM), stage(360, total, SleepSessionRecord.STAGE_TYPE_LIGHT)))
            recs += RestingHeartRateRecord(end, off, (56 + wiggle).toLong())
            if (mode != "partial") {
                recs += HeartRateVariabilityRmssdRecord(end.minusSeconds(3600), off, 58.0 - wiggle * 2)
                recs += OxygenSaturationRecord(end.minusSeconds(7200), off, Percentage(96.0 + wiggle % 2))
                recs += RespiratoryRateRecord(end.minusSeconds(7200), off, 14.0 + wiggle * 0.2)
            }
            val ds = at(d, 9, 0)
            if (i > 0 && mode != "partial") recs += StepsRecord(ds, off, ds.plus(Duration.ofHours(10)), off, 6000L + wiggle * 900)
            val hr = (0 until 500).map { HeartRateRecord.Sample(d.atTime(9, 0).atZone(zone).toInstant().plusSeconds(60L * it), (70 + (it % 60) + wiggle).toLong()) }
            if (i == 0) {
                val now = Instant.now()
                val s = (1..100).map { HeartRateRecord.Sample(now.minus(Duration.ofMinutes(110L - it)), (118 + it % 20).toLong()) }
                recs += HeartRateRecord(s.first().time, off, s.last().time.plusSeconds(60), off, s)
                if (mode != "partial") recs += StepsRecord(now.minus(Duration.ofHours(6)), off, now.minus(Duration.ofMinutes(10)), off, 4200)
            }
            if (i > 0) recs += HeartRateRecord(hr.first().time, off, hr.last().time.plusSeconds(60), off, hr)
            if (i > 0 && mode != "partial") {
                // Workouts on the recent days, of three kinds so the screen has more than one label
                // to show. Partial mode leaves them out: it models Zepp sharing only some types.
                val s0 = at(d, 18, 30)
                val (type, mins, title) = when (i % 3) {
                    0 -> Triple(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, 38L + wiggle * 3, "Evening run")
                    1 -> Triple(ExerciseSessionRecord.EXERCISE_TYPE_WALKING, 26L + wiggle * 2, "Walk")
                    else -> Triple(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, 45L, "Strength")
                }
                // Distance written by the seed app, not Zepp: on the phone that is what an outdoor
                // session's distance looks like, which is the case the screen has to label honestly.
                recs += DistanceRecord(s0, off, s0.plus(Duration.ofMinutes(mins)), off, Length.meters(3200.0 + wiggle * 220))
                recs += ExerciseSessionRecord(
                    startTime = s0, startZoneOffset = off,
                    endTime = s0.plus(Duration.ofMinutes(mins)), endZoneOffset = off,
                    exerciseType = type, title = title,
                )
            }
        }
        // Insert one record type at a time. A single missing permission fails the whole batch, and
        // that cost a full CI run: every frame came back empty because WRITE_EXERCISE was absent.
        recs.groupBy { it::class.java.simpleName }.forEach { (type, rows) ->
            runCatching { hc.insertRecords(rows) }
                .onSuccess { Log.i("AeonSeed", "seeded ${rows.size} x $type") }
                .onFailure { Log.e("AeonSeed", "SEED FAILED for $type: ${it.message}") }
        }
        }
    }
}

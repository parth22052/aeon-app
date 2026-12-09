package app.helio

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.*
import androidx.health.connect.client.units.Percentage
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.*

/**
 * CI only: writes 21 days of sample data into the emulator's Health Connect. Never part of the phone APK.
 *
 * -e mode full    every type the app reads (default)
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
        for (i in 0..20) {
            val d = today.minusDays(i.toLong())
            val off = zone.rules.getOffset(d.atStartOfDay(zone).toInstant())
            val wiggle = (i * 7 % 5)
            val end = d.atTime(6, 30).atZone(zone).toInstant()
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
            val ds = d.atTime(9, 0).atZone(zone).toInstant()
            if (i > 0 && mode != "partial") recs += StepsRecord(ds, off, ds.plus(Duration.ofHours(10)), off, 6000L + wiggle * 900)
            val hr = (0 until 500).map { HeartRateRecord.Sample(d.atTime(9, 0).atZone(zone).toInstant().plusSeconds(60L * it), (70 + (it % 60) + wiggle).toLong()) }
            if (i == 0) {
                val now = Instant.now()
                val s = (1..100).map { HeartRateRecord.Sample(now.minus(Duration.ofMinutes(110L - it)), (118 + it % 20).toLong()) }
                recs += HeartRateRecord(s.first().time, off, s.last().time.plusSeconds(60), off, s)
                if (mode != "partial") recs += StepsRecord(now.minus(Duration.ofHours(6)), off, now.minus(Duration.ofMinutes(10)), off, 4200)
            }
            if (i > 0) recs += HeartRateRecord(hr.first().time, off, hr.last().time.plusSeconds(60), off, hr)
        }
        hc.insertRecords(recs)
        }
    }
}

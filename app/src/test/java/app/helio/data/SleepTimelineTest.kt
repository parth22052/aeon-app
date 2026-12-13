package app.helio.data

import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_AWAKE
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_AWAKE_IN_BED
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_DEEP
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_LIGHT
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_OUT_OF_BED
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_REM
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_SLEEPING
import androidx.health.connect.client.records.SleepSessionRecord.Companion.STAGE_TYPE_UNKNOWN
import app.helio.ui.Vital
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SleepTimelineTest {
    private val start = Instant.parse("2025-03-20T22:00:00Z")

    private fun night(vararg stages: Pair<Int, Int>): SleepTimeline {
        var cursor = start
        val segments = stages.map { (type, seconds) ->
            val end = cursor.plusSeconds(seconds.toLong())
            SleepSessionRecord.Stage(cursor, end, type).also { cursor = end }
        }
        return SleepTimeline.from(SleepSessionRecord(start, null, start.plusSeconds(8 * 3600L), null, stages = segments))
    }

    @Test fun awakeIsExcludedFromTheNightAndEveryStageShare() {
        val result = night(STAGE_TYPE_LIGHT to 268 * 60, STAGE_TYPE_DEEP to 68 * 60,
            STAGE_TYPE_AWAKE to 54 * 60, STAGE_TYPE_REM to 90 * 60)
        assertEquals(426, result.asleepMinutes)
        assertEquals(54, result.minutes(SleepPhase.Awake))
        assertEquals(68, result.minutes(SleepPhase.Deep))
        assertEquals(90, result.minutes(SleepPhase.Rem))
        assertEquals(268, result.minutes(SleepPhase.Light))
        assertEquals(4, result.intervals.size)
    }

    @Test fun combineWakeTypesAndAccumulateSecondsBeforeRounding() {
        val result = night(STAGE_TYPE_AWAKE_IN_BED to 20, STAGE_TYPE_OUT_OF_BED to 20,
            STAGE_TYPE_SLEEPING to 120, STAGE_TYPE_AWAKE to 20)
        assertEquals(479, result.asleepMinutes)
        assertEquals(1, result.minutes(SleepPhase.Awake))
        assertEquals(3, result.intervals.size)
        assertNull(result.minutes(SleepPhase.Rem))
    }

    @Test fun noStageDetailDoesNotMeanZeroAwake() {
        val result = night()
        assertTrue(result.intervals.isEmpty())
        assertNull(result.minutes(SleepPhase.Awake))
        assertEquals(480, result.asleepMinutes)
    }

    @Test fun preserveGapsAndAverageOnlyWithinAnInterval() {
        val result = night(STAGE_TYPE_LIGHT to 60, STAGE_TYPE_UNKNOWN to 60, STAGE_TYPE_REM to 60)
        val t = start.toEpochMilli()
        val enriched = result.withVitals(listOf(t + 60_000 to 99.0, t to 60.0, t + 30_000 to 62.0),
            listOf(t + 120_000 to 14.0))
        assertEquals(2, enriched.intervals.size)
        assertEquals(61.0, enriched.intervals.first().heartRate!!, 0.0)
        assertNull(enriched.intervals.last().heartRate)
        assertNull(enriched.intervals.first().breathing)
        assertEquals(14.0, enriched.intervals.last().breathing!!, 0.0)
        val converter = SleepTimelineConverter()
        assertEquals(enriched, converter.decode(converter.encode(enriched)))
        assertEquals(night(), converter.decode(converter.encode(night())))
    }

    @Test fun pointerHonorsStageBoundariesAndGaps() {
        val result = night(STAGE_TYPE_LIGHT to 7200, STAGE_TYPE_AWAKE to 7200,
            STAGE_TYPE_UNKNOWN to 7200, STAGE_TYPE_REM to 7200)
        assertEquals(0, result.intervalAt(result.timeAt(-0.1f)))
        assertEquals(1, result.intervalAt(result.timeAt(0.25f)))
        assertEquals(-1, result.intervalAt(result.timeAt(0.6f)))
        assertEquals(2, result.intervalAt(result.timeAt(1f)))
        assertEquals(result.end - 1, result.timeAt(1.1f))
    }

    @Test fun chartHeightsMatchTheVisiblePrecision() {
        val oxygen = Vital.Oxygen
        assertEquals(listOf(98.0, 98.0, 98.0, 99.0), listOf(97.7, 98.0, 98.28, 98.5).map(oxygen::displayed))
        assertEquals(14.9, Vital.Respiration.displayed(14.91), 0.0)
        assertEquals(15.0, Vital.Respiration.displayed(14.95), 0.0)
    }
}

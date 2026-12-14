package app.helio.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailyStepsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2025, 4, 1)
    private val midnight = day.atStartOfDay(zone).toInstant()

    private fun parts(begin: Long, end: Long, count: Long) = buildMap {
        splitSteps(midnight.plusSeconds(begin), midnight.plusSeconds(end), count, zone) { d, n -> put(d, n) }
    }

    @Test fun splitAtLocalMidnightWithoutLosingRoundingRemainder() {
        assertEquals(mapOf(day.minusDays(1) to 51L, day to 50L), parts(-60, 60, 101))
        assertEquals(mapOf(day.minusDays(1) to 10L, day to 30L), parts(-60, 180, 40))
    }

    @Test fun halfOpenIntervalsDoNotCreateExtraDays() {
        assertEquals(mapOf(day.minusDays(1) to 83L), parts(-3600, 0, 83))
        assertEquals(mapOf(day to 83L), parts(0, 3600, 83))
        assertEquals(mapOf(day to 0L), parts(0, 3600, 0))
    }

    private fun record(start: Long, end: Long, steps: Long, app: String = ZEPP_PACKAGE) =
        StepInterval(app, midnight.plusSeconds(start), midnight.plusSeconds(end), steps)

    @Test fun diagnosticsSeparateSourcesAndUseLatestIntervalEvenIfOutOfOrder() {
        val rows = rawStepDays(listOf(
            record(3600, 7200, 7185), record(60, 80, 54), record(50, 90, 8000, "phone"),
        ), day, day, zone).getValue(day)
        assertEquals(RawSteps(7239L, 2, midnight.plusSeconds(7200), false), rows[ZEPP_PACKAGE])
        assertEquals(8000L, rows["phone"]?.count)
        assertEquals(ZEPP_PACKAGE, diagnosticSource(rows, "phone"))
    }

    @Test fun rawComparisonIncludesOnlyTheSelectedShareAcrossMidnight() {
        val rows = rawStepDays(listOf(
            record(-600, 0, 77), record(-60, 60, 101), record(86340, 86460, 40),
        ), day, day, zone)
        assertEquals(setOf(day), rows.keys)
        assertEquals(RawSteps(70, 2, midnight.plusSeconds(86460), true), rows[day]?.get(ZEPP_PACKAGE))
    }

    @Test fun emptyIsDistinctFromZeroAndMissingSourceIsNotZepp() {
        assertNull(diagnosticSource(emptyMap(), null))
        val rows = rawStepDays(listOf(record(0, 60, 0, "phone")), day, day, zone).getValue(day)
        assertEquals("phone", diagnosticSource(rows, null))
        assertEquals(0L, rows["phone"]?.count)
        assertNull(rows[ZEPP_PACKAGE])
    }

    @Test fun compareOnlyMatchingSourcesWithAnActualAggregate() {
        val result = StepCheck.Result(ZEPP_PACKAGE, null, 7239L, false)
        assertEquals(54L, result.difference(7185, ZEPP_PACKAGE))
        assertEquals(-1L, result.difference(7240, ZEPP_PACKAGE))
        assertEquals(0L, result.difference(7239, ZEPP_PACKAGE))
        assertNull(result.difference(null, ZEPP_PACKAGE))
        assertNull(result.difference(7185, "phone"))
        assertNull(result.difference(7185, null))
        assertNull(result.copy(total = null, aggregateFailed = true).difference(7185, ZEPP_PACKAGE))
    }
}

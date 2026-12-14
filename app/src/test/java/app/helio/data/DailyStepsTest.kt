package app.helio.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.coroutines.test.runTest

class DailyStepsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2025, 4, 1)
    private val midnight = day.atStartOfDay(zone).toInstant()

    private fun parts(begin: Long, end: Long, count: Long) = buildMap {
        splitMovement(midnight.plusSeconds(begin), midnight.plusSeconds(end), count, zone) { d, n -> put(d, n) }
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
        MovementInterval(app, midnight.plusSeconds(start), midnight.plusSeconds(end), steps)

    @Test fun diagnosticsSeparateSourcesAndUseLatestIntervalEvenIfOutOfOrder() {
        val rows = rawMovementDays(listOf(
            record(3600, 7200, 7185), record(60, 80, 54), record(50, 90, 8000, "phone"),
        ), day, day, zone).getValue(day)
        assertEquals(RawMovement(7239L, 2, midnight.plusSeconds(7200), false), rows[ZEPP_PACKAGE])
        assertEquals(8000L, rows["phone"]?.units)
        assertEquals(ZEPP_PACKAGE, diagnosticSource(rows, "phone"))
    }

    @Test fun rawComparisonIncludesOnlyTheSelectedShareAcrossMidnight() {
        val rows = rawMovementDays(listOf(
            record(-600, 0, 77), record(-60, 60, 101), record(86340, 86460, 40),
        ), day, day, zone)
        assertEquals(setOf(day), rows.keys)
        assertEquals(RawMovement(70, 2, midnight.plusSeconds(86460), true), rows[day]?.get(ZEPP_PACKAGE))
    }

    @Test fun emptyIsDistinctFromZeroAndMissingSourceIsNotZepp() {
        assertNull(diagnosticSource(emptyMap(), null))
        val rows = rawMovementDays(listOf(record(0, 60, 0, "phone")), day, day, zone).getValue(day)
        assertEquals("phone", diagnosticSource(rows, null))
        assertEquals(0L, rows["phone"]?.units)
        assertNull(rows[ZEPP_PACKAGE])
    }

    @Test fun compareOnlyMatchingSourcesWithAnActualAggregate() {
        val result = MovementCheck.Result(ZEPP_PACKAGE, null, 7239L, false)
        assertEquals(54L, result.difference(7185, ZEPP_PACKAGE))
        assertEquals(-1L, result.difference(7240, ZEPP_PACKAGE))
        assertEquals(0L, result.difference(7239, ZEPP_PACKAGE))
        assertNull(result.difference(null, ZEPP_PACKAGE))
        assertNull(result.difference(7185, "phone"))
        assertNull(result.difference(7185, null))
        assertNull(result.copy(total = null, aggregateFailed = true).difference(7185, ZEPP_PACKAGE))
    }

    @Test fun zeppScreenCanDifferEvenWhenSavedAndSharedStepsAgree() {
        val raw = RawMovement(7185, 84, midnight.plusSeconds(86400), false)
        val check = MovementCheck.Result(ZEPP_PACKAGE, raw, 7185, false)
        assertEquals(0L, check.difference(7185, ZEPP_PACKAGE))
        assertEquals(54L, check.exportGap(7239, MovementMetric.Steps))
        assertNull(check.copy(source = "phone").exportGap(7239, MovementMetric.Steps))
        assertNull(check.copy(raw = null).exportGap(7239, MovementMetric.Steps))
    }

    @Test fun distinguishStaleSavedValuesFromExportGaps() {
        val raw = RawMovement(6675, 12, midnight.plusSeconds(600), false)
        val check = MovementCheck.Result(ZEPP_PACKAGE, raw, 6675, false)
        assertEquals(486L, check.difference(6189, ZEPP_PACKAGE))
        assertEquals(0L, check.exportGap(6675, MovementMetric.Steps))
    }

    @Test fun compareDistanceUsingDisplayedKilometres() {
        val metric = MovementMetric.Distance
        val raw = RawMovement(2813.56.millimetres(), 3, midnight.plusSeconds(600), false)
        val check = MovementCheck.Result(ZEPP_PACKAGE, raw, 2810.0.millimetres(), false)
        assertEquals(2120000L, check.exportGap(requireNotNull(parseZeppValue("4.93", metric)), metric))
        assertEquals(0L, check.difference(raw.units, ZEPP_PACKAGE, metric))
        assertEquals(0L, check.exportGap(requireNotNull(parseZeppValue("2,81", metric)), metric))
        assertNull(parseZeppValue("-1", metric))
        assertNull(parseZeppValue("4.93", MovementMetric.Steps))
        assertNull(parseZeppValue("", MovementMetric.Steps))
        assertEquals(0L, parseZeppValue("0", MovementMetric.Steps))
    }

    @Test fun useOneSourceAndPreferAggregateIncludingRealZero() = runTest {
        val rows = listOf(record(0, 20, 400, "phone"), record(0, 20, 350, "xiaomi"), record(0, 20, 150))
        val totals = dailyMovement(rows, day, day, zone) { app ->
            assertEquals(ZEPP_PACKAGE, app)
            mapOf(day to 0L)
        }
        assertEquals(ZEPP_PACKAGE to 0L, totals[day])
        val preferred = dailyMovement(rows, day, day, zone, mapOf(day to "phone")) { null }
        assertEquals("phone" to 400L, preferred[day])
    }

    @Test fun fallbackDistanceSplitsAtMidnightWithoutDroppingMillimetres() = runTest {
        val rows = listOf(record(-60, 180, 82.001.millimetres()))
        val totals = dailyMovement(rows, day.minusDays(1), day, zone) { emptyMap() }
        assertEquals(20500L, totals[day.minusDays(1)]?.second)
        assertEquals(61501L, totals[day]?.second)
    }

    @Test fun hourlyCoverageDoesNotConfuseMissingWithZeroOrInventSplits() {
        val changed = midnight.plusSeconds(4800)
        val coverage = recordCoverage(listOf(
            record(0, 3600, 0).copy(modified = changed), record(3660, 3900, 100), record(3900, 4100, 30),
            record(10700, 10900, 17), record(15600, 15900, 180, "phone").copy(modified = changed.plusSeconds(1)),
            record(-600, 0, 54).copy(modified = changed.plusSeconds(5)),
        ), ZEPP_PACKAGE, day, zone)
        assertEquals(changed, coverage.lastModified)
        assertEquals(24, coverage.hours.size)
        assertEquals(listOf(1, 2, 1, 1, 0), coverage.hours.take(5).map { it.count })
        assertEquals(listOf(0L, 130L, null, null, null), coverage.hours.take(5).map { it.exactUnits })
    }

    @Test fun hourlyCoverageRespectsShortAndLongLocalDays() {
        val berlin = ZoneId.of("Europe/Berlin")
        fun hours(date: String) = recordCoverage(emptyList(), ZEPP_PACKAGE, LocalDate.parse(date), berlin).hours.size
        assertEquals(23, hours("2025-03-30"))
        assertEquals(25, hours("2025-10-26"))
    }
}

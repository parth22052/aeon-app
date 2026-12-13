package app.helio.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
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
}

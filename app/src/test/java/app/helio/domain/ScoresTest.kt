package app.helio.domain

import app.helio.data.DailyMetrics
import org.junit.Assert.*
import org.junit.Test

class ScoresTest {
    private fun d(i: Int, hrv: Double?, rhr: Int?, sleep: Int? = 450) =
        DailyMetrics("2026-01-%02d".format(30 - i), rhr, hrv, sleep, 5000, null, null, null)

    @Test fun missingHrvIsNotZero() {
        val days = (0..9).map { d(it, null, 55) }
        assertTrue(Scores.recovery(days) is Score.NotEnoughData)
    }
    @Test fun needsBaseline() { assertTrue(Scores.recovery(listOf(d(0, 60.0, 55))) is Score.NotEnoughData) }
    @Test fun averageDayIsAround50() {
        val days = (0..9).map { d(it, 60.0, 55) }
        assertEquals(50, (Scores.recovery(days) as Score.Value).v)
    }
    @Test fun illnessFlagsRaisedHrAndLowHrv() {
        val days = listOf(d(0, 40.0, 64)) + (1..8).map { d(it, 60.0, 55) }
        assertEquals(2, Scores.illnessSignals(days)!!.first)
    }
    @Test fun sleepDebtNullWhenSparse() { assertNull(Scores.sleepDebtMinutes(listOf(d(0, 1.0, 1)))) }
}

class BodyAgeTest {
    private fun d(i: Int, hrv: Double?) = DailyMetrics("2026-01-%02d".format(i + 1), 55, hrv, 450, 5000, null, null, null)
    @Test fun missingHrvGivesNoEstimate() { assertNull(BodyAge.estimate((0..9).map { d(it, null) }, 24.0).first) }
    @Test fun goodNumbersGiveYounger() { assertTrue(BodyAge.estimate((0..9).map { d(it, 80.0) }, 24.0).first!!.yearsDiff < 0) }
}

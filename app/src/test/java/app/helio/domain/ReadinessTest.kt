package app.helio.domain

import org.junit.Assert.*
import org.junit.Test

class ReadinessTest {
    private fun newestFirst(n: Int, rhr: (Int) -> Int? = { 55 + (it % 3) - 1 }, hrv: (Int) -> Double? = { 60.0 + (it % 4) }) =
        series(n, rhr, hrv).reversed()

    @Test fun noScoreWithoutHrv() {
        assertTrue(ReadinessModel.compute(newestFirst(30, hrv = { null })) is Readiness.NotEnoughData)
    }
    @Test fun noScoreWithoutRestingHr() {
        assertTrue(ReadinessModel.compute(newestFirst(30, rhr = { null })) is Readiness.NotEnoughData)
    }
    @Test fun needsBaseline() {
        assertTrue(ReadinessModel.compute(newestFirst(4)) is Readiness.NotEnoughData)
    }
    @Test fun normalNightScoresHigh() {
        val r = ReadinessModel.compute(newestFirst(30)) as Readiness.Scored
        assertTrue(r.score in 70..100)
        assertEquals("scored", r.phase)
    }
    @Test fun learningPhaseUnder14() {
        assertEquals("learning", (ReadinessModel.compute(newestFirst(10)) as Readiness.Scored).phase)
    }
    @Test fun badNightIsLowerAndRedFlagCaps() {
        val good = (ReadinessModel.compute(newestFirst(40)) as Readiness.Scored).score
        val bad = ReadinessModel.compute(series(40, rhr = { if (it == 39) 75 else 55 + (it % 3) - 1 }, hrv = { if (it == 39) 20.0 else 60.0 + (it % 4) }).reversed()) as Readiness.Scored
        assertTrue(bad.score < good)
        assertTrue(bad.score <= 54)
    }
    @Test fun missingSleepDoesNotCountAsZero() {
        val a = ReadinessModel.compute(series(30, sleep = { null }, rhr = { 55 + (it % 3) - 1 }, hrv = { 60.0 + (it % 4) }).reversed()) as Readiness.Scored
        assertTrue(a.contributors.keys.none { it == "Sleep" })
        assertTrue(a.score > 60)
    }
}

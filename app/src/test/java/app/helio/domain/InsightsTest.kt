package app.helio.domain

import app.helio.data.DailyMetrics
import org.junit.Assert.*
import org.junit.Test

class InsightsTest {
    private fun d(i: Int, bed: Int?, wake: Int?, rhr: Int? = 55, strain: Double? = null, sleep: Int? = 450) =
        DailyMetrics("d%03d".format(i), rhr, 60.0 + (i % 4), sleep, 5000, null, null, null, strain, bed, wake)

    @Test fun steadyScheduleIsConsistent() {
        val c = Insights.sleepConsistency((0..6).map { d(it, 1380 + (it % 2) * 10, 420) })!!
        assertTrue(c.good)
    }
    @Test fun driftingScheduleIsNot() {
        val c = Insights.sleepConsistency((0..6).map { d(it, 1380 + it * 40, 420 + it * 30) })!!
        assertFalse(c.good)
    }
    @Test fun consistencyNeedsFiveNights() { assertNull(Insights.sleepConsistency((0..3).map { d(it, 1380, 420) })) }
    @Test fun rhrTrendUp() {
        val days = (0..29).map { d(it, 1380, 420, rhr = if (it < 7) 60 else 55) }
        assertEquals(5.0, Insights.rhrTrendBpm(days)!!, 1e-9)
    }
    @Test fun rhrTrendNeedsHistory() { assertNull(Insights.rhrTrendBpm((0..8).map { d(it, 1, 1) })) }
    @Test fun sleepDebtInsight() {
        val days = (0..29).map { d(it, 1380, 420, sleep = if (it < 7) 300 else 450) }
        assertTrue(Insights.insightLine(days)!!.contains("short on sleep"))
    }
    @Test fun quietWhenNothingStandsOut() {
        val days = (0..29).map { d(it, 1380 + (it % 2), 420, sleep = 500) }
        assertNull(Insights.insightLine(days))
    }
    @Test fun illnessBeatsOtherInsights() {
        val days = (0..40).map { d(it, 1380, 420, rhr = if (it < 2) 64 else 55 + (it % 3) - 1, sleep = 300) }
        assertTrue(Insights.insightLine(days)!!.startsWith("Alert") || Insights.insightLine(days)!!.startsWith("Watch"))
    }
}

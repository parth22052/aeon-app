package app.helio.domain

import app.helio.data.DailyMetrics

object Scores {
    /** Minutes of sleep missed against the need over the last 7 nights. Null if fewer than 4 nights have data. */
    fun sleepDebtMinutes(daysNewestFirst: List<DailyMetrics>, needMin: Int = 480): Int? {
        val s = daysNewestFirst.take(7).mapNotNull { it.sleepMinutes }
        return if (s.size < 4) null else s.sumOf { (needMin - it).coerceAtLeast(0) }
    }
}

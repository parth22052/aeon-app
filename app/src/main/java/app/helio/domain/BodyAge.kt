package app.helio.domain

import app.helio.data.DailyMetrics

/**
 * Body age ESTIMATE from resting HR, HRV and sleep duration, 14-day averages vs. simple reference bands.
 * Heuristic, not clinical. Returns NotEnoughData if any input is missing for most days.
 * Pace of aging is not computed yet (needs history of body age) and is left out of the UI until real.
 */
object BodyAge {
    data class Result(val years: Double, val yearsDiff: Double)

    fun estimate(days: List<DailyMetrics>, chronoAge: Double): Pair<Result?, String?> {
        val w = days.take(14)
        val rhr = w.mapNotNull { it.restingHr?.toDouble() }
        val hrv = w.mapNotNull { it.hrvMs }
        val sleep = w.mapNotNull { it.sleepMinutes?.toDouble() }
        if (rhr.size < 7 || hrv.size < 7 || sleep.size < 7) return null to "Need 7+ days of resting HR, HRV and sleep"
        var d = 0.0
        d += ((rhr.average() - 60) / 5).coerceIn(-3.0, 3.0) * 0.8   // lower RHR = younger
        d += ((60 - hrv.average()) / 10).coerceIn(-3.0, 3.0) * 0.8  // higher HRV = younger
        d += ((450 - sleep.average()) / 30).coerceIn(-2.0, 2.0) * 0.5
        return Result(chronoAge + d, d) to null
    }
}

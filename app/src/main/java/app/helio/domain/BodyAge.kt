package app.helio.domain

import app.helio.data.DailyMetrics
import kotlin.math.ln
import kotlin.math.roundToInt

data class Profile(val age: Int = 24, val male: Boolean = true, val maxHr: Int? = null, val sleepNeedMin: Int = 480) {
    /** Tested max if the user set one, else the Tanaka estimate. */
    fun maxHrOrEstimate(): Double = maxHr?.toDouble() ?: (208.0 - 0.7 * age)
}

/**
 * Body age ESTIMATE in whole years, from habits with published mortality links (method ideas from public
 * healthspan docs, code is our own). Terms: resting HR, short sleep. Terms we cannot measure yet
 * (steps, sleep regularity, strength, VO2max) count as "typical", i.e. zero. Shown with a range, never as clinical.
 * Resting HR from Health Connect is used as-is (no +10 bpm night-to-seated step, since it is not a sleeping minimum).
 */
object BodyAge {
    private const val G = 0.09165
    private const val S = 0.6

    data class Term(val name: String, val years: Double, val detail: String)
    data class Result(val years: Int, val low: Int, val high: Int, val early: Boolean, val offset: Double, val terms: List<Term>)
    sealed interface Out { data class Ok(val r: Result) : Out; data class Withheld(val reason: String) : Out }

    private fun refRhr(p: Profile): Double {
        val pts = if (p.male) listOf(30.0 to 69.0, 50.0 to 68.0, 70.0 to 67.0) else listOf(30.0 to 74.0, 50.0 to 71.0, 70.0 to 70.0)
        val a = p.age.toDouble()
        if (a <= pts.first().first) return pts.first().second
        if (a >= pts.last().first) return pts.last().second
        val i = pts.indexOfLast { it.first <= a }
        val (x0, y0) = pts[i]; val (x1, y1) = pts[i + 1]
        return y0 + (y1 - y0) * (a - x0) / (x1 - x0)
    }

    fun rhrTerm(rhr: Double, p: Profile) = (0.1713 * (maxOf(rhr, 45.0) - refRhr(p))).coerceIn(-4.0, 4.0)

    /** Short sleep only: zero from 7 h, penalty rising below. Linear between published points. */
    fun sleepTerm(mins: Double): Double {
        val pts = listOf(270.0 to 3.98, 300.0 to 2.78, 330.0 to 1.62, 360.0 to 0.64, 390.0 to 0.11, 420.0 to 0.0)
        if (mins >= 420) return 0.0
        if (mins <= 270) return 3.98
        val i = pts.indexOfLast { it.first <= mins }
        val (x0, y0) = pts[i]; val (x1, y1) = pts[i + 1]
        return (y0 + (y1 - y0) * (mins - x0) / (x1 - x0)).coerceIn(0.0, 4.0)
    }

    fun estimate(daysNewestFirst: List<DailyMetrics>, p: Profile = Profile()): Out {
        if (p.age !in 20..79) return Out.Withheld("Body age needs age 20 to 79")
        val w180 = daysNewestFirst.take(180)
        val full = w180.count { it.restingHr != null } >= 90 && w180.count { it.sleepMinutes != null } >= 90
        val w30 = daysNewestFirst.take(30)
        val early = !full && w30.count { it.restingHr != null } >= 21 && w30.count { it.sleepMinutes != null } >= 21
        if (!full && !early) return Out.Withheld("Needs about 30 days of resting HR and sleep (90 for a firm estimate)")
        val w = if (full) w180 else w30
        val rhr = Stats.median(w.mapNotNull { it.restingHr?.toDouble() })
        val sleep = w.mapNotNull { it.sleepMinutes?.toDouble() }.average()
        val cRhr = rhrTerm(rhr, p); val cSleep = sleepTerm(sleep)
        val offset = (S * (cRhr + cSleep)).coerceIn(-5.0, 5.0)
        val half = if (early) 4 else 2
        val years = (p.age + offset).roundToInt()
        return Out.Ok(Result(years, years - half, years + half, early, offset, listOf(
            Term("Resting HR", S * cRhr, "%.0f bpm".format(rhr)),
            Term("Time asleep", S * cSleep, "%dh %02d".format(sleep.toInt() / 60, sleep.toInt() % 60)),
        )))
    }
    @Suppress("unused") private fun unusedLn(x: Double) = ln(x)
}

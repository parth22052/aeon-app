package app.helio.domain

import kotlin.math.exp

/**
 * Strain 0-21 from per-minute heart rate (Health Connect only, no step data per minute).
 * A minute counts when heart-rate reserve is at least 35% and at least 3 of the last 5 minutes pass too,
 * so single spikes add nothing. Banister TRIMP per minute, then 21 x (1 - e^(-TRIMP/180)).
 */
object Load {
    const val MIN_MINUTES_PAST_DAY = 480
    const val MIN_MINUTES_TODAY = 60

    fun hrr(hr: Double, resting: Double, max: Double): Double = ((hr - resting) / (max - resting)).coerceIn(0.0, 1.2)

    fun trimpMinute(x: Double, male: Boolean): Double = if (male) x * 0.64 * exp(1.92 * x) else x * 0.86 * exp(1.67 * x)

    /** [minuteHr]: epoch-minute -> average bpm. Returns null if there is too little heart-rate data. */
    fun strainForDay(minuteHr: Map<Long, Double>, resting: Double, max: Double, male: Boolean, isToday: Boolean): Double? {
        val need = if (isToday) MIN_MINUTES_TODAY else MIN_MINUTES_PAST_DAY
        if (minuteHr.size < need || max <= resting) return null
        val pass = minuteHr.mapValues { hrr(it.value, resting, max) >= 0.35 }
        var trimp = 0.0
        for ((m, ok) in pass) {
            if (!ok) continue
            val recent = (0L..4L).count { pass[m - it] == true }
            if (recent >= 3) trimp += trimpMinute(hrr(minuteHr.getValue(m), resting, max), male)
        }
        return strain(trimp)
    }

    fun strain(trimp: Double): Double = 21.0 * (1 - exp(-trimp / 180.0))
}

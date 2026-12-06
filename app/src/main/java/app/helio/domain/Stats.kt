package app.helio.domain

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

/** A personal "usual": median centre and a robust spread with a floor so steady history cannot blow up small changes. */
data class Baseline(val centre: Double, val spread: Double)

object Stats {
    const val MIN_BASELINE = 7
    const val FLOOR_HRV_LOG = 0.05
    const val FLOOR_RHR = 2.0
    const val FLOOR_BREATH = 0.5
    const val FLOOR_TEMP = 0.15

    fun median(xs: List<Double>): Double {
        require(xs.isNotEmpty())
        val s = xs.sorted(); val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
    }

    /** Median / scaled-MAD baseline. Needs at least 7 values; uses the last 60 at most (list is oldest to newest). */
    fun baseline(values: List<Double>, floor: Double): Baseline? {
        val v = values.takeLast(60)
        if (v.size < MIN_BASELINE) return null
        val c = median(v)
        val mad = median(v.map { abs(it - c) }) * 1.4826
        return Baseline(c, maxOf(mad, floor))
    }

    fun z(x: Double, b: Baseline, lowerIsBetter: Boolean = false): Double {
        val raw = (x - b.centre) / b.spread
        return if (lowerIsBetter) -raw else raw
    }

    /** Changes smaller than half a spread count as noise. */
    fun deadZone(z: Double): Double = sign(z) * maxOf(0.0, abs(z) - 0.5)

    /** Maps z to 0..100 with a normal night near 80. */
    fun zToScore(z: Double): Double = 100.0 / (1.0 + exp(-(1.19 * z + ln(4.0))))
}

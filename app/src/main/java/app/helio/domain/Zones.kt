package app.helio.domain

import app.helio.data.HrSample

/**
 * Heart rate zones, as Aeon's own arithmetic.
 *
 * The strap does not report zones. Its profile payload has no zone field, which is why custom zones
 * set in Zepp never change what the strap does, and why it keeps using 220 minus age whatever you
 * tell it. So this is Aeon's calculation from the heart rate it already has, and every screen that
 * shows it has to say so: a zone is a band on a chart, not a measurement the strap made.
 *
 * Bands are the usual five as a share of maximum heart rate. Maximum heart rate is the wearer's own
 * figure when they entered one, and the Tanaka estimate otherwise, the same rule the rest of the app
 * uses, so the app cannot hold two different maximums in two places.
 */
object Zones {
    /** name, low percent, high percent (exclusive). 90 to 100 is the last band. */
    val bands: List<Triple<String, Int, Int>> = listOf(
        Triple("Z1", 50, 60),
        Triple("Z2", 60, 70),
        Triple("Z3", 70, 80),
        Triple("Z4", 80, 90),
        Triple("Z5", 90, 101),
    )

    /** Which band a heart rate falls in, or null below the first band. */
    fun bandOf(bpm: Double, maxHr: Double): Int? {
        if (maxHr <= 0.0 || bpm <= 0.0) return null
        val pct = bpm / maxHr * 100.0
        if (pct < bands.first().second) return null
        bands.forEachIndexed { i, b -> if (pct >= b.second && pct < b.third) return i }
        return bands.lastIndex
    }

    /**
     * Minutes in each band for one day, from one-minute heart rate samples. A minute is one minute:
     * the samples are already one value per minute from one app, so the count is time in band.
     */
    fun minutes(samples: List<HrSample>, day: String, maxHr: Double): List<Int> {
        val out = MutableList(bands.size) { 0 }
        samples.forEach { s ->
            if (s.day == day) bandOf(s.bpm, maxHr)?.let { out[it] = out[it] + 1 }
        }
        return out
    }

    fun maxHr(profile: Profile): Double = profile.maxHrOrEstimate()

    /** Where the maximum came from, so a number nobody typed is never presented as one they did. */
    fun maxHrSource(profile: Profile): String =
        if (profile.maxHr != null) "the value you entered" else "Tanaka estimate from age ${profile.age}"
}

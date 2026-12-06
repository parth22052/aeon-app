package app.helio.domain

import app.helio.data.DailyMetrics
import kotlin.math.ln

enum class IllnessState { Learning, Normal, Recovering, Watch, Alert }

data class Night(val day: String, val state: IllnessState, val flags: List<String>, val hasData: Boolean, val baselineNights: Int)

/**
 * Night-by-night body-signal check: signs of strain, not a diagnosis.
 * Baseline = last 28 earlier nights that were not Watch/Alert, skipping the 5 most recent nights.
 * No Watch or Alert before 14 nights of resting HR. Skin temperature and breathing are used only when provided.
 */
object Illness {
    private const val MIN_RHR_NIGHTS = 14   // full warnings from here
    private const val SOFT_RHR_NIGHTS = 7    // Watch only from here, no Alert yet
    private val RHR_SANE = 35.0..110.0        // guardrail: values outside are sensor noise, not baseline

    /** [chrono] is oldest to newest, one row per day (missing values are null). */
    fun evaluate(chrono: List<DailyMetrics>): List<Night> {
        val out = ArrayList<Night>()
        val coreHist = ArrayList<Boolean>()
        val rhrHist = ArrayList<Boolean>()
        var missingRun = 0
        var inAlert = false
        var clean = 0
        for (i in chrono.indices) {
            val d = chrono[i]
            val poolEnd = maxOf(0, i - 5)
            val eligible = (0 until poolEnd).filter { out[it].state != IllnessState.Watch && out[it].state != IllnessState.Alert }
                .map { chrono[it] }
            // Narrower window right after a recovery, so the baseline follows the healthy level sooner.
            val window = if (out.lastOrNull()?.state == IllnessState.Recovering) 14 else 28
            val pool = eligible.takeLast(window)
            val rhrVals = pool.mapNotNull { it.restingHr?.toDouble() }.filter { it in RHR_SANE }
            val rhrCount = rhrVals.size
            val rhr = d.restingHr
            if (rhr == null) {
                missingRun++
                if (missingRun >= 2) { coreHist.clear(); rhrHist.clear(); inAlert = false; clean = 0 }
                out += Night(d.day, if (inAlert) IllnessState.Alert else IllnessState.Normal, emptyList(), false, rhrCount)
                continue
            }
            missingRun = 0
            val shortB = Stats.baseline(rhrVals, Stats.FLOOR_RHR)
            val longB = Stats.baseline(eligible.takeLast(90).mapNotNull { it.restingHr?.toDouble() }.filter { it in RHR_SANE }, Stats.FLOOR_RHR)
            // Slow-moving centre: it may not drift more than 1.5 long-run spreads from the long-run median.
            val rhrB = if (shortB != null && longB != null)
                Baseline(shortB.centre.coerceIn(longB.centre - 1.5 * longB.spread, longB.centre + 1.5 * longB.spread), shortB.spread)
            else shortB
            if (rhrCount < SOFT_RHR_NIGHTS || rhrB == null || rhr.toDouble() !in RHR_SANE) {
                coreHist += false; rhrHist += false
                out += Night(d.day, IllnessState.Learning, emptyList(), true, rhrCount)
                continue
            }
            val rhrDiff = rhr - rhrB.centre
            val rhrFlag = rhrDiff >= 4 && rhrDiff / rhrB.spread >= 2
            val rhrWatch = rhrDiff >= 3
            val tB = Stats.baseline(pool.mapNotNull { it.skinTempDeltaC }, Stats.FLOOR_TEMP)
            val tempFlag = d.skinTempDeltaC != null && tB != null &&
                d.skinTempDeltaC - tB.centre >= 0.5 && (d.skinTempDeltaC - tB.centre) / tB.spread >= 2
            val bB = Stats.baseline(pool.mapNotNull { it.respRate }, Stats.FLOOR_BREATH)
            val bDiff = if (d.respRate != null && bB != null) d.respRate - bB.centre else null
            val breathFlag = bDiff != null && bB != null && bDiff >= 2 && bDiff / bB.spread >= 2
            val breathAlert = bDiff != null && bB != null && bDiff >= 3 && bDiff / bB.spread >= 2
            val hB = Stats.baseline(pool.mapNotNull { it.hrvMs?.let { h -> ln(h) } }, Stats.FLOOR_HRV_LOG)
            val hrvSupport = d.hrvMs != null && hB != null && (ln(d.hrvMs) - hB.centre) / hB.spread <= -2

            val families = listOf(rhrFlag, tempFlag, breathFlag).count { it }
            val core = families > 0
            val prevRhr = rhrHist.lastOrNull() == true
            val last7 = coreHist.takeLast(7).count { it }
            val soft = rhrCount < MIN_RHR_NIGHTS
            val alertRaw = (rhrFlag && prevRhr) || families >= 2 || (core && last7 >= 3) || breathAlert
            val alertNow = alertRaw && !soft
            // Sustained move back toward healthy (last 7 nights' median resting HR at least 3 bpm under the baseline).
            val recent = chrono.subList(maxOf(0, i - 6), i + 1).mapNotNull { it.restingHr?.toDouble() }
            val recovering = recent.size >= 5 && rhrB.centre - Stats.median(recent) >= 3
            val base = when {
                core || (rhrWatch && hrvSupport) -> IllnessState.Watch
                recovering -> IllnessState.Recovering
                else -> IllnessState.Normal
            }
            val state = when {
                alertNow -> { inAlert = true; clean = 0; IllnessState.Alert }
                inAlert -> {
                    if (core) clean = 0 else clean++
                    if (clean >= 2) { inAlert = false; clean = 0; base } else IllnessState.Alert
                }
                else -> base
            }
            val flags = buildList {
                if (rhrFlag) add("Resting HR up %.0f bpm".format(rhrDiff))
                else if (rhrWatch) add("Resting HR a little high")
                if (tempFlag) add("Skin temperature up")
                if (breathFlag) add("Breathing rate up")
                if (hrvSupport) add("HRV well below usual")
            }
            coreHist += core; rhrHist += rhrFlag
            out += Night(d.day, state, flags, true, rhrCount)
        }
        return out
    }
}

package app.helio.domain

import app.helio.data.DailyMetrics
import kotlin.math.ln

sealed interface Readiness {
    data class Scored(val score: Int, val phase: String, val contributors: Map<String, Int>, val capped: Boolean) : Readiness
    data class NotEnoughData(val reason: String) : Readiness
}

/**
 * Readiness 0-100: how far last night sat from your own normal. Weighted contributors, rescaled over those present.
 * No score without HRV and resting HR. Baselines leave out earlier Watch/Alert nights so a sick week is not "normal".
 */
object ReadinessModel {
    private val W = mapOf("HRV" to 0.30, "Resting HR" to 0.22, "Sleep" to 0.16, "Sleep balance" to 0.12, "Skin temp" to 0.06, "Breathing" to 0.04)

    /** Design choice: 100 at 7.5 h or more, falling to 0 at 4 h. */
    fun sleepScore(minutes: Int): Double = ((minutes - 240) / 210.0 * 100).coerceIn(0.0, 100.0)

    /** 100 up to 1 h of debt, falling linearly to 0 at 6 h. */
    fun balanceScore(debtMin: Int): Double = (100 - (debtMin / 60.0 - 1) * 20).coerceIn(0.0, 100.0)

    fun compute(daysNewestFirst: List<DailyMetrics>, profile: Profile = Profile()): Readiness {
        val chrono = daysNewestFirst.reversed()
        if (chrono.isEmpty()) return Readiness.NotEnoughData("No data yet")
        val t = chrono.last()
        if (t.hrvMs == null || t.restingHr == null) return Readiness.NotEnoughData("HRV or resting HR not provided")
        val nights = Illness.evaluate(chrono)
        val prior = chrono.indices.filter { it < chrono.size - 1 && nights[it].state != IllnessState.Watch && nights[it].state != IllnessState.Alert }
            .map { chrono[it] }
        val hrvB = Stats.baseline(prior.mapNotNull { it.hrvMs?.let { h -> ln(h) } }, Stats.FLOOR_HRV_LOG)
        val rhrB = Stats.baseline(prior.mapNotNull { it.restingHr?.toDouble() }, Stats.FLOOR_RHR)
        if (hrvB == null || rhrB == null) return Readiness.NotEnoughData("Needs about 7 nights of HRV and resting HR")
        val baseNights = maxOf(prior.count { it.hrvMs != null }, prior.count { it.restingHr != null })
        val phase = when { baseNights < 14 -> "learning"; baseNights < 28 -> "scored"; else -> "calibrated" }

        val sc = linkedMapOf<String, Double>()
        // HRV: 0.4 tonight + 0.6 of the 7-night average z (log scale), if at least 3 nights exist in the week.
        val zTonight = Stats.z(ln(t.hrvMs), hrvB)
        val week = chrono.takeLast(7).mapNotNull { it.hrvMs?.let { h -> Stats.z(ln(h), hrvB) } }
        val zHrv = if (week.size >= 3) 0.4 * zTonight + 0.6 * week.average() else zTonight
        sc["HRV"] = Stats.zToScore(Stats.deadZone(zHrv))
        sc["Resting HR"] = Stats.zToScore(Stats.deadZone(Stats.z(t.restingHr.toDouble(), rhrB, lowerIsBetter = true)))
        t.sleepMinutes?.let { sc["Sleep"] = sleepScore(it) }
        Scores.sleepDebtMinutes(daysNewestFirst, profile.sleepNeedMin)?.let { sc["Sleep balance"] = balanceScore(it) }
        val tB = Stats.baseline(prior.mapNotNull { it.skinTempDeltaC }, Stats.FLOOR_TEMP)
        if (t.skinTempDeltaC != null && tB != null) sc["Skin temp"] = Stats.zToScore(Stats.deadZone(-kotlin.math.abs(Stats.z(t.skinTempDeltaC, tB))))
        val bB = Stats.baseline(prior.mapNotNull { it.respRate }, Stats.FLOOR_BREATH)
        if (t.respRate != null && bB != null) sc["Breathing"] = Stats.zToScore(Stats.deadZone(-kotlin.math.abs(Stats.z(t.respRate, bB))))

        val wsum = sc.keys.sumOf { W.getValue(it) }
        var score = sc.entries.sumOf { it.value * W.getValue(it.key) } / wsum
        var capped = false
        val bodyMin = listOf("HRV", "Resting HR", "Skin temp", "Breathing").mapNotNull { sc[it] }.minOrNull()
        if (bodyMin != null && bodyMin < 40 && score > bodyMin + 30) { score = bodyMin + 30; capped = true }
        if (nights.last().state == IllnessState.Alert && score > 54) { score = 54.0; capped = true }
        return Readiness.Scored(score.toInt().coerceIn(0, 100), phase, sc.mapValues { it.value.toInt() }, capped)
    }
}

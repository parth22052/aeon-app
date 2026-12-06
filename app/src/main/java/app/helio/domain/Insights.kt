package app.helio.domain

import app.helio.data.DailyMetrics
import kotlin.math.sqrt

/** Cheap, explainable metrics derived from Health Connect rows. Lists are newest first. Null = not enough data. */
object Insights {
    private fun sd(xs: List<Double>): Double { val m = xs.average(); return sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size) }

    data class Consistency(val bedDriftMin: Int, val wakeDriftMin: Int, val good: Boolean)

    /** Spread (standard deviation, minutes) of bedtime and wake time over the last 7 nights. Needs 5 nights. Good = under 45 min each. */
    fun sleepConsistency(days: List<DailyMetrics>): Consistency? {
        val w = days.take(7)
        val bed = w.mapNotNull { it.bedMinute?.toDouble() }; val wake = w.mapNotNull { it.wakeMinute?.toDouble() }
        if (bed.size < 5 || wake.size < 5) return null
        val b = sd(bed).toInt(); val k = sd(wake).toInt()
        return Consistency(b, k, b < 45 && k < 45)
    }

    enum class Balance { PushingOnLowRecovery, RoomToPush, Balanced }

    /** Last 3 days: average readiness (each day against its own history) vs average strain. Needs 2 of each. */
    fun balance(days: List<DailyMetrics>, profile: Profile = Profile()): Balance? {
        val rec = (0..2).mapNotNull { (ReadinessModel.compute(days.drop(it), profile) as? Readiness.Scored)?.score?.toDouble() }
        val str = days.take(3).mapNotNull { it.strain }
        if (rec.size < 2 || str.size < 2) return null
        val r = rec.average(); val s = str.average()
        return when {
            r < 50 && s > 12 -> Balance.PushingOnLowRecovery
            r >= 70 && s < 8 -> Balance.RoomToPush
            else -> Balance.Balanced
        }
    }

    /** Resting HR: median of the last 7 days minus median of the 21 days before. Needs 5 recent and 10 earlier days. */
    fun rhrTrendBpm(days: List<DailyMetrics>): Double? {
        val recent = days.take(7).mapNotNull { it.restingHr?.toDouble() }
        val earlier = days.drop(7).take(21).mapNotNull { it.restingHr?.toDouble() }
        if (recent.size < 5 || earlier.size < 10) return null
        return Stats.median(recent) - Stats.median(earlier)
    }

    /** One line for the Today screen. First rule that applies wins. Null = nothing stands out. */
    fun insightLine(days: List<DailyMetrics>, profile: Profile = Profile()): String? {
        val n = Illness.evaluate(days.reversed()).lastOrNull()
        if (n != null && n.hasData) {
            if (n.state == IllnessState.Alert) return "Alert: signs of strain (${n.flags.joinToString(", ").ifEmpty { "several signals" }}). Take it easy. Not a diagnosis."
            if (n.state == IllnessState.Watch) return "Watch: ${n.flags.joinToString(", ").ifEmpty { "a signal is off" }}. Not a diagnosis."
            if (n.state == IllnessState.Recovering) return "Recovering: resting HR is settling back down."
        }
        Scores.sleepDebtMinutes(days, profile.sleepNeedMin)?.let { if (it >= 180) return "You are about ${it / 60}h short on sleep this week." }
        when (balance(days, profile)) {
            Balance.PushingOnLowRecovery -> return "Hard days on low recovery. An easy day would help."
            Balance.RoomToPush -> return "Well recovered and a light load lately. Room to push."
            else -> {}
        }
        rhrTrendBpm(days)?.let {
            if (it >= 3) return "Resting HR is %.0f bpm above your recent usual.".format(it)
            if (it <= -3) return "Resting HR is %.0f bpm below your recent usual.".format(-it)
        }
        sleepConsistency(days)?.let { if (!it.good) return "Your sleep times drift about ${maxOf(it.bedDriftMin, it.wakeDriftMin)} min. A steadier schedule helps." }
        return null
    }
}

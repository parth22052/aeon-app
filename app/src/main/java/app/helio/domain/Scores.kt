package app.helio.domain

import app.helio.data.DailyMetrics
import kotlin.math.abs

/** Result is either a value or an explicit reason it is not available. Never a fake zero. */
sealed interface Score { data class Value(val v: Int) : Score; data class NotEnoughData(val reason: String) : Score }

object Scores {
    /** Recovery 0-100 from HRV and resting HR vs. the user's own baseline (all days except the latest). */
    fun recovery(days: List<DailyMetrics>): Score {
        val today = days.firstOrNull() ?: return Score.NotEnoughData("No data yet")
        val base = days.drop(1)
        val hrvB = base.mapNotNull { it.hrvMs }; val rhrB = base.mapNotNull { it.restingHr?.toDouble() }
        if (today.hrvMs == null || today.restingHr == null) return Score.NotEnoughData("HRV or resting HR not provided")
        if (hrvB.size < 5 || rhrB.size < 5) return Score.NotEnoughData("Need 5+ baseline days")
        val hrvRatio = today.hrvMs / hrvB.average()
        val rhrDelta = (today.restingHr - rhrB.average()) / rhrB.average()
        val raw = 50 + (hrvRatio - 1) * 100 - rhrDelta * 150
        return Score.Value(raw.toInt().coerceIn(0, 100))
    }

    /** Illness warning: resting HR up AND HRV down vs baseline (and temp up if provided). */
    fun illnessSignals(days: List<DailyMetrics>): Pair<Int, List<String>>? {
        val t = days.firstOrNull() ?: return null
        val base = days.drop(1)
        val hrvB = base.mapNotNull { it.hrvMs }; val rhrB = base.mapNotNull { it.restingHr?.toDouble() }
        if (t.hrvMs == null || t.restingHr == null || hrvB.size < 7 || rhrB.size < 7) return null
        val flags = mutableListOf<String>()
        if (t.restingHr - rhrB.average() >= 5) flags += "Resting HR elevated"
        if (t.hrvMs < hrvB.average() * 0.8) flags += "HRV below baseline"
        val temp = t.skinTempDeltaC
        if (temp != null && temp >= 0.5) flags += "Skin temperature elevated"
        return flags.size to flags
    }

    fun sleepDebtMinutes(days: List<DailyMetrics>, needMin: Int = 480): Int? {
        val s = days.take(7).mapNotNull { it.sleepMinutes }
        return if (s.size < 4) null else s.sumOf { (needMin - it).coerceAtLeast(0) }
    }
    @Suppress("unused") private fun unused(x: Double) = abs(x)
}

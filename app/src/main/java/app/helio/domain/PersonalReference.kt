package app.helio.domain

import app.helio.data.DailyMetrics
import java.time.LocalDate

/** Descriptive comparison only. A new writer starts a new reference. */
data class PersonalReference(val median: Double, val low: Double, val high: Double, val count: Int) {
    companion object {
        fun before(
            date: LocalDate, days: List<DailyMetrics>, source: String?,
            read: (DailyMetrics) -> Double?, origin: (DailyMetrics) -> String?,
        ): PersonalReference? {
            if (source == null) return null
            val start = date.minusDays(14).toString()
            val end = date.toString()
            val values = days.filter { it.day >= start && it.day < end && origin(it) == source }
                .mapNotNull(read)
            if (values.size < 4) return null
            return PersonalReference(Stats.median(values), values.min(), values.max(), values.size)
        }
    }
}

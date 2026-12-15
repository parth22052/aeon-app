package app.helio.domain

import app.helio.data.DailyMetrics
import app.helio.data.SampleData
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalReferenceTest {
    private val today = LocalDate.of(2026, 12, 12)
    private fun record(daysAgo: Long, pulse: Int?, origin: String = "zepp") =
        SampleData.days(1, today.minusDays(daysAgo)).single().copy(restingHr = pulse, restingHrSrc = origin)
    private fun reference(days: List<DailyMetrics>, origin: String? = "zepp") =
        PersonalReference.before(today, days, origin, { it.restingHr?.toDouble() }, { it.restingHrSrc })

    @Test fun comparesOnlyPriorReadingsFromTheSameWriterWithinFourteenDays() {
        val days = listOf(record(-1, 99), record(0, 99), record(1, 50), record(2, 60),
            record(4, 70), record(11, null), record(13, 99, "phone"), record(14, 80), record(15, 99))
        assertEquals(PersonalReference(65.0, 50.0, 80.0, 4), reference(days))
    }

    @Test fun withholdsReferenceWhenHistoryIsSparseOrTheWriterIsUnknown() {
        assertNull(reference(listOf(record(1, 60), record(2, 60), record(4, 61))))
        assertNull(reference((1L..7L).map { record(it, 60) }, null))
    }
}

package app.helio.ui

import app.helio.data.SampleData
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    private val today = LocalDate.of(2026, 1, 2)
    private val days = SampleData.days(16, today)

    @Test fun stepSelectionCarriesDistanceEnergyAndSourceAcrossYearBoundary() {
        val prior = days[3].copy(steps = 823, distanceM = 600.0, activeKcal = 33.0, stepsSrc = "phone")
        val w = StepHistory(today, 0, 3, listOf(days.first(), prior))
        assertEquals(LocalDate.of(2025, 12, 30), w.selected)
        assertEquals(prior, w.record)
        assertEquals(823.0, w.counts[3])
        assertNull(w.counts[4])
    }

    @Test fun recordedZeroAndNoReadingStayDistinct() {
        val w = StepHistory(today, 0, 6, listOf(days[0].copy(steps = 0)))
        assertEquals(0.0, w.counts.last())
        assertNull(w.counts.first())
        assertNull(StepHistory(today, 0, 2, days.take(2)).record)
    }

    @Test fun weeklyPagingKeepsWeekdayAndStopsAtLastAvailableReading() {
        val week = StepHistory(today, 1, 6, days)
        assertEquals(today.minusWeeks(1), week.selected)
        assertEquals(days[7], week.record)
        assertTrue(week.hasEarlier)
        assertFalse(StepHistory(today, 2, 6, days).hasEarlier)
        assertFalse(StepHistory(today, 0, 6, days.map { it.copy(steps = null) }).hasEarlier)
    }

    @Test fun draggingAcrossTabsRespectsDirectionAndBounds() {
        assertEquals(0f, tabPosition(-10f, 500f, false), 0f)
        assertEquals(3f, tabPosition(535f, 500f, false), 0f)
        assertEquals(1.5f, tabPosition(250f, 500f, true), 0f)
        assertEquals(2f, tabPosition(187.5f, 500f, true), 0f)
    }

    @Test fun guidanceRequiresSameSourceHistoryAndIgnoresMissingValues() {
        val history = days.map { it.copy(restingHrSrc = "strap", hrvMs = null, spo2Pct = null, respRate = null) }
        val high = history.first().copy(restingHr = 80)
        assertEquals("rhr_check", signals(high, history).single().practice)
        assertFalse(signals(high, history.take(7)).single().outside)
        assertFalse(signals(high.copy(restingHrSrc = "phone"), history).single().outside)
        assertTrue(signals(high.copy(restingHr = null), history).isEmpty())
    }

    @Test fun oxygenAndHrvUseTheLowerSideOfTheReference() {
        val history = days.map { it.copy(hrvSrc = "strap", spo2Src = "strap") }
        val low = history.first().copy(hrvMs = 35.0, spo2Pct = 94.0)
        assertEquals(listOf("hrv", "spo2"), signals(low, history).filter { it.outside }.map { it.practice })
    }
}

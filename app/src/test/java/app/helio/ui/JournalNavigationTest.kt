package app.helio.ui

import app.helio.data.SyncStatus
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class JournalNavigationTest {
    private val today = LocalDate.of(2026, 1, 3)
    private val recorded = setOf(today, today.minusDays(18), today.minusDays(68))

    @Test fun allChartsShareOneCalendarSlotAcrossWeeksAndYears() {
        for (back in 0L..68L) {
            val target = today.minusDays(back)
            val dates = JournalDates(today, recorded, target)
            val movement = StepHistory(today, dates.weeksBack, dates.index, emptyList())
            assertEquals(target, dates.week[dates.index])
            assertEquals(target, movement.selected)
            assertEquals(movement.dates, dates.week)
            assertEquals(back == 0L, dates.isToday)
        }
    }

    @Test fun missingDaysRemainSelectableButFutureDaysAreBlocked() {
        val gap = JournalDates(today, recorded, today.minusDays(3))
        assertEquals(today.minusDays(3), gap.selected)
        assertFalse(gap.selected in gap.recordedDays)
        assertTrue(JournalDates(today, recorded, today.plusDays(1)).isToday)
        val past = JournalDates(today, recorded, today.minusYears(5))
        assertEquals(past.earliest, past.selected)
        assertTrue(past.earliest <= recorded.min())
        assertEquals(0, past.index)
        assertTrue(JournalDates(today, emptySet(), null).isToday)
    }

    @Test fun calendarUsesLocalFirstWeekdayAndHandlesLeapDay() {
        val feb = YearMonth.of(2024, 2)
        val us = monthCells(feb, Locale.US)
        val uk = monthCells(feb, Locale.UK)
        assertEquals(4, us.indexOf(feb.atDay(1)))
        assertEquals(3, uk.indexOf(feb.atDay(1)))
        assertEquals(0, uk.size % 7)
        assertEquals((1..29).map(feb::atDay), us.filterNotNull())
        assertEquals(42, monthCells(YearMonth.of(2025, 3), Locale.US).size)
    }

    private fun status(state: String, stamp: Long? = 10L) = SyncStatus(
        state = state, lastGoodSyncMs = stamp, lastError = null, changesToken = null,
    )

    @Test fun tickRequiresNewlySavedDataEvenWhenSyncCompletesBetweenFrames() {
        val idle = status("IDLE")
        val running = status("SYNCING")
        assertEquals(SyncCue.Date, syncTransition(null, idle, false))
        assertEquals(SyncCue.Running, syncTransition(idle, running, false))
        assertEquals(SyncCue.Date, syncTransition(running, idle, true))
        assertEquals(SyncCue.Done, syncTransition(running, status("IDLE", 11), true))
        assertEquals(SyncCue.Done, syncTransition(idle, status("IDLE", 11), true))
        assertEquals(SyncCue.Done, syncTransition(status("SYNCING", null), idle, false))
    }

    @Test fun failedOrEmptyReadsNeverShowSuccess() {
        val running = status("SYNCING")
        assertEquals(SyncCue.Empty, syncTransition(running, status("HC_EMPTY"), true))
        assertEquals(SyncCue.Access, syncTransition(running, status("NO_PERMISSION"), true))
        assertEquals(SyncCue.Access, syncTransition(running, status("HC_UNAVAILABLE"), true))
        assertEquals(SyncCue.Failed, syncTransition(running, status("ERROR"), true))
    }
}

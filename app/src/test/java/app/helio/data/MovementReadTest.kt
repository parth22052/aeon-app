package app.helio.data

import app.helio.data.ReadState.*
import app.helio.ui.SyncCue
import app.helio.ui.syncTransition
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MovementReadTest {
    private val old = DailyMetrics("2026-01-02", 60, null, null, 865, null, null, null,
        stepsSrc = "phone", distanceM = 710.0, distanceOrigin = "phone")
    private val fresh = old.copy(restingHr = 55, steps = 895, stepsSrc = "strap",
        distanceM = null, distanceOrigin = null)

    @Test fun failedDistanceStillRefreshesStepsAndOtherReadings() = runTest {
        val distance = readMovementPages<Int> { throw IOException() }
        assertEquals(Failed, distance.state)
        val actual = MovementReads(Complete, distance.state).merge(fresh, old)
        assertEquals(fresh.copy(distanceM = 710.0, distanceOrigin = "phone"), actual)
    }

    @Test fun failedLaterPageDropsPartialRecords() = runTest {
        val steps = readMovementPages { token ->
            if (token == null) MovementPage(listOf(10), "more") else throw IOException()
        }
        assertEquals(Failed, steps.state)
        assertTrue(steps.records.isEmpty())
        val actual = MovementReads(steps.state, Complete).merge(
            fresh.copy(steps = null, stepsSrc = null, distanceM = 900.0, distanceOrigin = "other"), old)
        assertEquals(old.copy(restingHr = 55), actual)
    }

    @Test fun successfulPagesRetainTheirOrder() = runTest {
        val result = readMovementPages { token ->
            if (token == null) MovementPage(listOf(1), "more") else MovementPage(listOf(2), "")
        }
        assertEquals(MovementRead(listOf(1, 2), Complete), result)
    }

    @Test fun completedEmptyAndExplicitZeroAreDistinct() = runTest {
        val empty = readMovementPages<Int> { MovementPage(emptyList(), null) }
        assertEquals(Complete, empty.state)
        val reads = MovementReads(Complete, empty.state)
        assertEquals(fresh, reads.merge(fresh, old))
        val zero = fresh.copy(steps = 0, distanceM = 0.0, distanceOrigin = "strap")
        assertEquals(zero, reads.merge(zero, old))
    }

    @Test fun permissionFailureDoesNotLoseDistanceOrBlockFirstSyncSteps() = runTest {
        val result = readMovementPages<Int> { throw SecurityException() }
        assertEquals(Denied, result.state)
        val reads = MovementReads(Complete, result.state)
        assertEquals(fresh, reads.merge(fresh, null))
        assertEquals(710.0, reads.merge(fresh, old).distanceM!!, 0.0)
    }

    @Test fun sameDistanceProviderCanRefreshWhileStepsAreUnavailable() {
        val next = old.copy(steps = null, stepsSrc = null, distanceM = 810.0)
        assertEquals(old.copy(distanceM = 810.0), MovementReads(Failed, Complete).merge(next, old))
        assertEquals(next, MovementReads(Denied, Complete).merge(next, null))
    }

    @Test fun bothFailuresLeaveMovementButAllowNewVitals() {
        val next = fresh.copy(steps = null, stepsSrc = null)
        assertEquals(old.copy(restingHr = 55), MovementReads(Failed, Failed).merge(next, old))
    }

    @Test fun repeatedRecoveryIsReplacementAndCanDecrease() {
        val kept = MovementReads(Complete, Failed).merge(fresh, old)
        val recovered = fresh.copy(steps = 770, distanceM = 610.0, distanceOrigin = "strap")
        val complete = MovementReads(Complete, Complete)
        val once = complete.merge(recovered, kept)
        assertEquals(recovered, once)
        assertEquals(once, complete.merge(recovered, once))
    }

    @Test(expected = IllegalArgumentException::class)
    fun cannotBorrowAnAdjacentDaysValues() {
        MovementReads(Complete, Failed).merge(fresh, old.copy(day = "2026-01-01"))
    }

    @Test fun cancellationPassesThroughBothLayers() = runTest {
        val source = object : DaysSource {
            override fun available() = true
            override suspend fun hasPermissions() = true
            override suspend fun readDays(days: Int): List<DailyMetrics> =
                readMovementPages<DailyMetrics> { throw CancellationException("cancelled") }.records
        }
        try {
            SyncRepository.fetch(source, 14)
            fail("Cancellation must escape fetch")
        } catch (e: CancellationException) {
            assertEquals("cancelled", e.message)
        }
    }

    @Test fun partialSyncDoesNotShowASuccessTick() {
        val previous = SyncStatus(1, "SYNCING", 10L, null, null)
        assertEquals(SyncCue.Partial, syncTransition(previous, previous.copy(state = "PARTIAL"), true))
    }
}

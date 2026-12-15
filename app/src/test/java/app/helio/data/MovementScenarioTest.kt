package app.helio.data

import app.helio.ui.SyncCue
import app.helio.ui.syncTransition
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

private typealias PageSource = suspend (String?) -> MovementPage<MovementInterval>

/** Fake Health Connect pages and the DAO boundary. Paging, provider selection, fetch,
 * merging and the decision to upsert are the production code used by SyncWorker. */
class MovementScenarioTest {
    private val date = LocalDate.of(2026, 1, 2)
    private val start = date.atStartOfDay().toInstant(ZoneOffset.UTC)
    private val phone = "com.google.android.apps.fitness"
    private val other = "com.fitbit.FitbitMobile"
    private val seed = DailyMetrics(date.toString(), 60, null, null, 865, null, null, null,
        stepsSrc = phone, distanceM = 710.0, distanceOrigin = phone)
    private var stored = seed
    private var writes = 0
    private val running = SyncStatus(1, "SYNCING", 42L, null, null)
    private var status = running.copy(state = "IDLE")
    private val failure: PageSource = { throw IOException("unavailable") }
    private fun interval(value: Long, app: String = phone) =
        MovementInterval(app, start, start.plusSeconds(600), value)
    private fun single(value: Long): PageSource = { MovementPage(listOf(interval(value)), null) }

    private suspend fun refresh(
        steps: PageSource = single(895),
        distance: PageSource = single(710_000),
        checkSelection: (MovementDays) -> Unit = {},
    ): String? {
        lateinit var snapshot: MovementDays
        val source = object : DaysSource {
            override fun available() = true
            override suspend fun hasPermissions() = true
            override suspend fun readDays(days: Int): List<DailyMetrics> {
                snapshot = movementDays(readMovementPages(steps), readMovementPages(distance),
                    date, date, ZoneOffset.UTC) { _, _ -> null }
                checkSelection(snapshot)
                val count = snapshot.steps[date]
                val length = snapshot.distance[date]
                return listOf(seed.copy(restingHr = 55, steps = count?.second?.toInt(), stepsSrc = count?.first,
                    distanceM = length?.second?.div(1000.0), distanceOrigin = length?.first))
            }
        }
        val fetched = SyncRepository.fetchForSync(source, 1, running) { status = it }
        assertTrue("Expected a successful daily read", fetched is Fetch.Found)
        return snapshot.reads.save((fetched as Fetch.Found).rows,
            load = { dates -> assertEquals(listOf(stored.day), dates); listOf(stored) },
            upsert = { rows -> stored = rows.single(); writes++ })
    }

    @Test fun scenario1_distanceFirstPageFails() = runTest {
        assertNotNull(refresh(distance = failure))
        assertEquals(seed.copy(steps = 895, restingHr = 55), stored)
    }

    @Test fun scenario2_distanceSecondPageFails() = runTest {
        val tokens = mutableListOf<String?>()
        val warning = refresh(distance = { token ->
            tokens += token
            if (token == null) MovementPage(listOf(interval(200_000)), "two") else throw IOException()
        }) { assertTrue(it.distance.isEmpty()) }
        assertEquals(listOf(null, "two"), tokens)
        assertNotNull(warning)
        assertEquals(1, writes)
        assertEquals(seed.copy(steps = 895, restingHr = 55), stored)
    }

    @Test fun scenario3_emptyClearsOnlyOnSuccess() = runTest {
        refresh(distance = failure)
        assertEquals(710.0, stored.distanceM!!, 0.0)
        assertNull(refresh(distance = { MovementPage(emptyList(), null) }))
        assertEquals(2, writes)
        assertNull(stored.distanceM)
        assertNull(stored.distanceOrigin)
    }

    @Test fun scenario4_explicitZeroKeepsOrigin() = runTest {
        assertNull(refresh(distance = single(0)))
        assertEquals(seed.copy(steps = 895, restingHr = 55, distanceM = 0.0), stored)
    }

    @Test fun scenario5_distancePermissionRevoked() = runTest {
        val warning = refresh(distance = { throw SecurityException() })
        assertEquals(seed.copy(steps = 895, restingHr = 55), stored)
        assertEquals("Distance permission is off.", warning)
    }

    @Test fun scenario6_cancelDuringPageRead() = runTest {
        val cancel = CancellationException("cancel page")
        try {
            refresh(distance = { token ->
                if (token == null) MovementPage(listOf(interval(200_000)), "next") else throw cancel
            })
            fail("Cancellation must propagate")
        } catch (e: CancellationException) {
            assertSame(cancel, e)
        }
        assertEquals(0, writes)
        assertEquals(seed, stored)
        assertEquals(running.copy(state = "CANCELLED"), status)
        assertEquals(SyncCue.Date, syncTransition(running, status, true))
    }

    @Test fun scenario7_recoveryHasNoGap() = runTest {
        val expected = seed.copy(steps = 895, restingHr = 55, distanceM = 800.0)
        assertNull(refresh(distance = single(800_000)))
        assertEquals(expected, stored)
        assertNotNull(refresh(distance = failure))
        assertEquals(expected, stored)
        assertNull(refresh(distance = single(800_000)))
        assertEquals(expected, stored)
        assertEquals(3, writes)
    }

    @Test fun scenario8_stepsFailOneProvider() = runTest {
        assertNotNull(refresh(steps = failure) { assertEquals(phone, it.distance[date]?.first) })
        assertEquals(seed.copy(restingHr = 55), stored)
    }

    @Test fun scenario9_stepsFailTwoProviders() = runTest {
        val both: PageSource = {
            MovementPage(listOf(interval(710_000), interval(900_000, other)), null)
        }
        // The tie-breaker chooses Fitbit without the phone's step records.
        assertNotNull(refresh(steps = failure, distance = both) {
            assertEquals(other to 900_000L, it.distance[date])
        })
        assertEquals(seed.copy(restingHr = 55), stored)
        assertNull(refresh(distance = both) { assertEquals(phone to 710_000L, it.distance[date]) })
        assertEquals(seed.copy(steps = 895, restingHr = 55), stored)
    }
}

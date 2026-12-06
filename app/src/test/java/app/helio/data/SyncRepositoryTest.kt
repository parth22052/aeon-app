package app.helio.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SyncRepositoryTest {
    private fun row(day: String, rhr: Int? = null) = DailyMetrics(day, rhr, null, null, null, null, null, null)
    private class Fake(val avail: Boolean = true, val perm: Boolean = true, val rows: List<DailyMetrics> = emptyList(), val boom: Boolean = false) : DaysSource {
        override fun available() = avail
        override suspend fun hasPermissions() = perm
        override suspend fun readDays(days: Int): List<DailyMetrics> { if (boom) error("read failed"); return rows }
    }
    private fun run(f: Fake) = runBlocking { SyncRepository.fetch(f, 14) }

    @Test fun unavailable() { assertEquals(Fetch.Unavailable, run(Fake(avail = false))) }
    @Test fun noPermission() { assertEquals(Fetch.NoPermission, run(Fake(perm = false))) }
    @Test fun failedReadIsFailedNotZeros() { assertTrue(run(Fake(boom = true)) is Fetch.Failed) }
    @Test fun allNullRowsAreEmpty() { assertEquals(Fetch.Empty, run(Fake(rows = listOf(row("a"), row("b"))))) }
    @Test fun foundKeepsOnlyRowsWithData() {
        val f = run(Fake(rows = listOf(row("a"), row("b", 55)))) as Fetch.Found
        assertEquals(listOf("b"), f.rows.map { it.day })
    }
}

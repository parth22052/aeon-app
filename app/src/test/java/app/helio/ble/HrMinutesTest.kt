package app.helio.ble

import app.helio.data.Origins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One value per minute when two sources both have one. The live strap wins the minute it covers,
 * and a minute is never the mean of the two.
 */
class HrMinutesTest {
    private val m0 = 29_000_000L
    private val m1 = m0 + 1
    private val m2 = m0 + 2

    @Test fun withoutLiveSamplesTheHistoryIsUnchanged() {
        val hc = mapOf(m0 to 62.0, m1 to 64.0)
        assertEquals(hc, HrMinutes.merge(hc, emptyMap()))
    }

    @Test fun theLiveStrapWinsTheMinuteItCovers() {
        val hc = mapOf(m0 to 62.0, m1 to 64.0)
        val ble = mapOf(m1 to 151.0)
        val merged = HrMinutes.merge(hc, ble)
        // Not (64 + 151) / 2, and not 64 + 151: exactly the strap's live reading.
        assertEquals(151.0, merged[m1]!!, 0.0)
        assertEquals(62.0, merged[m0]!!, 0.0)
        assertEquals(2, merged.size)
    }

    @Test fun aLiveMinuteWithNoHistoryIsAdded() {
        val merged = HrMinutes.merge(mapOf(m0 to 60.0), mapOf(m2 to 88.0))
        assertEquals(88.0, merged[m2]!!, 0.0)
        assertEquals(2, merged.size)
    }

    @Test fun aMinuteNeverCarriesTwoValues() {
        val hc = mapOf(m0 to 60.0, m1 to 61.0, m2 to 62.0)
        val ble = mapOf(m0 to 90.0, m1 to 91.0, m2 to 92.0)
        val merged = HrMinutes.merge(hc, ble)
        assertEquals(3, merged.size)
        assertTrue(merged.values.all { it >= 90.0 })
    }

    @Test fun theLiveStrapIsTheStrapAndCarriesNoMarker() {
        assertTrue(Origins.isStrap(Origins.BLE))
        assertNull(Origins.marker(Origins.BLE))
    }
}

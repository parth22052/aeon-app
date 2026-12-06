package app.helio.domain

import org.junit.Assert.*
import org.junit.Test

class LoadTest {
    @Test fun strainCurveAnchors() { assertEquals(5.1, Load.strain(50.0), 0.1); assertEquals(13.3, Load.strain(180.0), 0.1) }
    @Test fun tooLittleDataIsNull() { assertNull(Load.strainForDay((0L until 100L).associateWith { 60.0 }, 55.0, 190.0, true, false)) }
    @Test fun restingDayIsZero() { assertEquals(0.0, Load.strainForDay((0L until 600L).associateWith { 60.0 }, 55.0, 190.0, true, false)!!, 1e-9) }
    @Test fun hourAt60PercentIsAbout73Trimp() {
        val resting = 55.0; val max = 190.0; val hr = resting + 0.6 * (max - resting)
        val m = (0L until 600L).associateWith { 60.0 }.toMutableMap(); for (i in 0L until 60L) m[1000 + i] = hr
        val s = Load.strainForDay(m, resting, max, true, false)!!
        assertEquals(Load.strain(73.0), s, 0.7)
    }
    @Test fun lonelySpikeAddsNothing() {
        val m = (0L until 600L).associateWith { 60.0 }.toMutableMap(); m[2000L] = 170.0
        assertEquals(0.0, Load.strainForDay(m, 55.0, 190.0, true, false)!!, 1e-9)
    }
    @Test fun todayNeedsOnly60Minutes() { assertNotNull(Load.strainForDay((0L until 70L).associateWith { 60.0 }, 55.0, 190.0, true, true)) }
}

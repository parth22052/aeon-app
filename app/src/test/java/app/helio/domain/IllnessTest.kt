package app.helio.domain

import org.junit.Assert.*
import org.junit.Test

class IllnessTest {
    private fun jitter(i: Int) = 55 + (i % 3) - 1

    @Test fun noWarningBefore14Nights() {
        val r = Illness.evaluate(series(12, rhr = { if (it == 11) 80 else jitter(it) }))
        assertTrue(r.none { it.state == IllnessState.Watch || it.state == IllnessState.Alert })
        assertEquals(IllnessState.Learning, r.last().state)
    }
    @Test fun steadyHistoryIsNormal() {
        assertEquals(IllnessState.Normal, Illness.evaluate(series(40, rhr = ::jitter)).last().state)
    }
    @Test fun oneHighRestingHrIsWatch() {
        val r = Illness.evaluate(series(40, rhr = { if (it == 39) 62 else jitter(it) }))
        assertEquals(IllnessState.Watch, r.last().state)
    }
    @Test fun restingHrTwoNightsRunningIsAlert() {
        val r = Illness.evaluate(series(40, rhr = { if (it >= 38) 63 else jitter(it) }))
        assertEquals(IllnessState.Alert, r.last().state)
    }
    @Test fun twoFamiliesSameNightIsAlert() {
        val r = Illness.evaluate(series(40, rhr = { if (it == 39) 63 else jitter(it) },
            resp = { if (it == 39) 17.0 else 14.0 + (it % 2) * 0.2 }))
        assertEquals(IllnessState.Alert, r.last().state)
    }
    @Test fun tempIgnoredWhenNotProvided() {
        val r = Illness.evaluate(series(40, rhr = ::jitter))
        assertTrue(r.last().flags.isEmpty())
    }
    @Test fun alertClearsAfterTwoCleanNights() {
        val r = Illness.evaluate(series(43, rhr = { if (it in 38..39) 63 else if (it >= 40) 55 else jitter(it) }))
        assertEquals(IllnessState.Alert, r[39].state)
        assertEquals(IllnessState.Alert, r[40].state)
        assertNotEquals(IllnessState.Alert, r[41].state)
    }
    @Test fun sickNightsStayOutOfBaseline() {
        val r = Illness.evaluate(series(60, rhr = { if (it in 30..34) 63 else jitter(it) }))
        // a later 63 must still flag, because the earlier high nights were excluded from the baseline
        val r2 = Illness.evaluate(series(60, rhr = { if (it in 30..34 || it == 59) 63 else jitter(it) }))
        assertTrue(r2.last().state != IllnessState.Normal)
        assertNotNull(r)
    }
}

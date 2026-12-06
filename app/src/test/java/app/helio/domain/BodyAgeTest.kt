package app.helio.domain

import org.junit.Assert.*
import org.junit.Test

class BodyAgeTest {
    private val p = Profile(age = 35, male = true)
    @Test fun withheldWithLittleData() { assertTrue(BodyAge.estimate(series(10).reversed(), p) is BodyAge.Out.Withheld) }
    @Test fun earlyAfter30Days() {
        val o = BodyAge.estimate(series(30).reversed(), p) as BodyAge.Out.Ok
        assertTrue(o.r.early); assertEquals(8, o.r.high - o.r.low)
    }
    @Test fun firmAfter90Days() {
        val o = BodyAge.estimate(series(100).reversed(), p) as BodyAge.Out.Ok
        assertFalse(o.r.early); assertEquals(4, o.r.high - o.r.low)
    }
    @Test fun lowRestingHrReadsYounger() {
        val o = BodyAge.estimate(series(100, rhr = { 50 }).reversed(), p) as BodyAge.Out.Ok
        assertTrue(o.r.years < 35)
    }
    @Test fun shortSleepAddsYears() {
        val a = BodyAge.estimate(series(100, sleep = { 450 }).reversed(), p) as BodyAge.Out.Ok
        val b = BodyAge.estimate(series(100, sleep = { 300 }).reversed(), p) as BodyAge.Out.Ok
        assertTrue(b.r.offset > a.r.offset)
    }
    @Test fun sleepTermIsZeroFromSevenHours() { assertEquals(0.0, BodyAge.sleepTerm(430.0), 1e-9); assertEquals(3.98, BodyAge.sleepTerm(200.0), 1e-9) }
    @Test fun offsetCapped() {
        val o = BodyAge.estimate(series(100, rhr = { 120 }, sleep = { 200 }).reversed(), p) as BodyAge.Out.Ok
        assertTrue(o.r.offset <= 5.0)
    }
    @Test fun ageOutOfRangeWithheld() { assertTrue(BodyAge.estimate(series(100).reversed(), Profile(age = 15)) is BodyAge.Out.Withheld) }
}

package app.helio.domain

import org.junit.Assert.*
import org.junit.Test

class StatsTest {
    @Test fun medianOddEven() { assertEquals(3.0, Stats.median(listOf(5.0, 1.0, 3.0)), 1e-9); assertEquals(2.5, Stats.median(listOf(1.0, 2.0, 3.0, 4.0)), 1e-9) }
    @Test fun baselineNeedsSeven() { assertNull(Stats.baseline(listOf(1.0, 2.0, 3.0), 1.0)) }
    @Test fun spreadNeverBelowFloor() { assertEquals(2.0, Stats.baseline(List(10) { 55.0 }, 2.0)!!.spread, 1e-9) }
    @Test fun oneBadWeekDoesNotMoveMedian() { assertEquals(55.0, Stats.baseline(List(20) { 55.0 } + List(5) { 80.0 }, 2.0)!!.centre, 1e-9) }
    @Test fun deadZoneIgnoresSmallChanges() { assertEquals(0.0, Stats.deadZone(0.4), 1e-9); assertEquals(0.7, Stats.deadZone(1.2), 1e-9); assertEquals(-0.7, Stats.deadZone(-1.2), 1e-9) }
    @Test fun scoreCurveAnchors() { assertEquals(80.0, Stats.zToScore(0.0), 0.5); assertEquals(93.0, Stats.zToScore(1.0), 1.0); assertEquals(55.0, Stats.zToScore(-1.0), 1.0) }
}

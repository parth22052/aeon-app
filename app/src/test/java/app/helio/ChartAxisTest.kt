package app.helio.ui

import org.junit.Assert.*
import org.junit.Test

class ChartAxisTest {
    @Test fun missingReadingsDoNotInventAScale() {
        assertNull(chartAxis(emptyList(), AxisUnit.Number))
    }

    @Test fun restingPulseTicksLandOnGrid() {
        val axis = chartAxis(listOf(56.0, 58.0, 60.0), AxisUnit.Number)!!
        assertEquals(listOf("60", "58", "56"), axis.labels)
        assertEquals(1f, axis.fraction(60.0), 0f)
        assertEquals(0.5f, axis.fraction(58.0), 0f)
        assertEquals(0f, axis.fraction(56.0), 0f)
    }

    @Test fun singleOrFlatReadingsHaveDistinctTicks() {
        val axis = chartAxis(listOf(58.0, 58.0), AxisUnit.Number)!!
        assertEquals(0.5f, axis.fraction(58.0), 0f)
        assertEquals(3, axis.labels.distinct().size)
        val ceiling = chartAxis(listOf(100.0), AxisUnit.Percent)!!
        assertEquals("100%", ceiling.labels.first())
        assertEquals(1f, ceiling.fraction(100.0), 0.0001f)
    }

    @Test fun fractionalReadingsKeepEnoughPrecision() {
        val axis = chartAxis(listOf(14.5, 14.6, 14.7), AxisUnit.Breaths)!!
        assertEquals(3, axis.labels.distinct().size)
        assertEquals(0.5f, axis.fraction(14.6), 0.0001f)
        val oxygen = chartAxis(listOf(96.5, 99.9), AxisUnit.Percent)!!
        assertTrue(oxygen.bottom <= 96.5 && oxygen.top in 99.9..100.0)
    }

    @Test fun barsStartAtZeroAndKeepTheirNativeUnits() {
        val sleep = chartAxis(listOf(420.0, 480.0), AxisUnit.Sleep)!!
        assertEquals(listOf("8h", "4h", "0h"), sleep.labels)
        assertEquals(0.5f, sleep.fraction(240.0), 0f)
        val steps = chartAxis(listOf(0.0, 11000.0), AxisUnit.Steps)!!
        assertEquals(listOf("12k", "6k", "0"), steps.labels)
        assertEquals(0f, chartAxis(listOf(0.0), AxisUnit.Steps)!!.fraction(0.0), 0f)
    }
}

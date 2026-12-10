package app.helio

import app.helio.ui.SmoothCorners
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Curvature continuity, as numbers rather than as a claim. The ramps in SmoothCornerShape exist so
 * that curvature is 0 where the corner meets the straight edge and exactly 1/r where it meets the arc.
 * If either of those drifts, the corner is G1 again and looks it.
 */
class SmoothCornerTest {

    private fun rotate(v: Offset, a: Float): Offset =
        Offset(v.x * cos(a) - v.y * sin(a), v.x * sin(a) + v.y * cos(a))

    private fun unit(v: Offset): Offset {
        val l = hypot(v.x, v.y)
        return Offset(v.x / l, v.y / l)
    }

    /** Top-right corner of a wide box, so the geometry matches what the shape builds. */
    private data class Ramp(
        val m: Float, val n: Float, val r: Float,
        val edgeStart: Offset, val arcStart: Offset,
        val c1: Offset, val c2: Offset,
    )

    private fun ramp(radius: Float, smoothing: Float = SmoothCorners.SMOOTHING): Ramp {
        val w = 400f
        val h = 400f
        val extent = SmoothCorners.extent(radius, smoothing, w, h)
        val r = SmoothCorners.radiusFor(extent, smoothing)
        val theta = (Math.PI / 2.0 * (1.0 - smoothing)).toFloat()
        val centre = Offset(w - r, r)
        val d = unit(Offset(1f, -1f))
        val a = centre + rotate(d, -theta / 2f) * r
        val tA = unit(rotate(a - centre, (Math.PI / 2.0).toFloat()))
        val start = Offset(w - extent, 0f)
        val (c1, c2) = SmoothCorners.ramp(start, Offset(1f, 0f), a, tA, r)
        return Ramp(
            m = hypot(c1.x - start.x, c1.y - start.y),
            n = hypot(c2.x - c1.x, c2.y - c1.y),
            r = r, edgeStart = start, arcStart = a, c1 = c1, c2 = c2,
        )
    }

    @Test
    fun curvature_is_zero_at_the_edge_and_one_over_r_at_the_arc() {
        for (radius in listOf(26f, 18f, 16f, 15f, 20.625f)) {
            val g = ramp(radius)
            val kEdge = SmoothCorners.curvature(g.edgeStart, g.c1, g.c2)
            val kArc = SmoothCorners.curvature(g.arcStart, g.c2, g.c1)
            assertEquals("curvature at the edge join, radius $radius", 0f, kEdge, 1e-4f)
            assertEquals("curvature at the arc join, radius $radius", 1f / g.r, kArc, 1e-3f)
            assertTrue("ramp runs forwards, radius $radius", g.m >= 0f && g.n >= 0f)
        }
    }

    @Test
    fun curvature_ramps_from_zero_to_the_arc_without_a_step() {
        val g = ramp(26f)
        // Sample the cubic the way the path draws it: edge start, c1, c2, arc start.
        fun at(t: Float): Offset {
            val u = 1f - t
            return g.edgeStart * (u * u * u) + g.c1 * (3f * u * u * t) + g.c2 * (3f * u * t * t) + g.arcStart * (t * t * t)
        }
        // Sampled from 0.1 to 0.85: a chord estimate at the very end under-reads a curvature that is
        // still climbing, so the endpoints are checked from the control points in the test above.
        var prev = -1f
        for (i in 2..17) {
            val t = i / 20f
            val k = SmoothCorners.curvature(at(t - 0.05f), at(t - 0.025f), at(t))
            assertTrue("curvature stays under 1/r at t=$t", k <= 1f / g.r + 1e-3f)
            assertTrue("curvature rises at t=$t", k > prev)
            prev = k
        }
        assertTrue("the ramp reaches real curvature before the arc", prev > 0.5f / g.r)
    }

    @Test
    fun corner_never_exceeds_half_the_short_side() {
        for (h in listOf(24f, 33f, 48f, 54f, 200f)) {
            val extent = SmoothCorners.extent(26f, SmoothCorners.SMOOTHING, 400f, h)
            assertTrue("extent $extent fits height $h", extent <= h / 2f + 1e-3f)
        }
    }

    @Test
    fun zero_smoothing_collapses_to_the_plain_arc_corner() {
        // s = 0 is the plain quarter circle: the corner occupies exactly the radius and the ramps have
        // zero length, so the shape still draws but there is nothing left to be continuous about.
        val g = ramp(26f, 0f)
        assertEquals("extent equals the radius at s = 0", 26f, g.r, 1e-3f)
        assertEquals("no ramp at s = 0", 0f, g.m, 1e-3f)
        assertEquals("no ramp at s = 0", 0f, g.n, 1e-3f)
    }

    @Test
    fun a_small_smoothing_still_reaches_both_curvatures() {
        val g = ramp(26f, 0.2f)
        assertEquals("curvature at the edge join", 0f, SmoothCorners.curvature(g.edgeStart, g.c1, g.c2), 1e-4f)
        assertEquals("curvature at the arc join", 1f / g.r, SmoothCorners.curvature(g.arcStart, g.c2, g.c1), 1e-3f)
    }
}

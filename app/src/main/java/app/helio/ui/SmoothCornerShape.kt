package app.helio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * A rounded rectangle whose corners are continuous in curvature, not only in tangent.
 *
 * A plain rounded rectangle is four straight edges joined by quarter circles. The tangent is
 * continuous across each join, but the curvature steps from 0 on the edge to 1/r on the arc and back
 * again, which is G1: the corner switches on instead of easing in. Apple's continuous corners, and
 * Figma's corner smoothing, are the G2 case.
 *
 * Each corner here is three pieces: a cubic ramp that leaves the straight edge with curvature exactly
 * 0, a circular arc of radius r, and a mirrored ramp back to the next edge. Two facts make the ramps
 * exact rather than approximate:
 *
 *  - Both inner control points sit on the edge's own line, so the second derivative at that end is
 *    parallel to the tangent and curvature there is exactly 0, matching the straight edge.
 *  - The distance from the far control point to the arc start is solved so that the curvature at that
 *    end is exactly 1/r, matching the arc.
 *
 * Curvature is therefore continuous at both joins of every corner. With smoothing s the corner
 * occupies p = r(1 + s) along each edge and the arc spans 90(1 - s) degrees, so s = 0 degenerates to
 * the plain arc corner and a larger s gives the longer, softer corner.
 */
internal object SmoothCorners {
    /** Apple's continuous corners sit around 0.6; the arc keeps most of the radius and the ramps take the rest. */
    const val SMOOTHING = 0.6f

    /** Corner extent along each edge, clamped so two corners can never overlap on a short box. */
    fun extent(radius: Float, smoothing: Float, width: Float, height: Float): Float =
        min(radius * (1f + smoothing), min(width, height) / 2f)

    /** Radius that goes with a clamped extent, so the construction stays consistent on short boxes. */
    fun radiusFor(extent: Float, smoothing: Float): Float = extent / (1f + smoothing)

    /**
     * Inner control points of a ramp that runs from a point on a straight edge to the start of an arc.
     * p0 is on the edge, u the unit tangent leaving it along the edge, a the arc start, t the arc's unit
     * tangent in the direction of travel, r the arc radius.
     */
    fun ramp(p0: Offset, u: Offset, a: Offset, t: Offset, r: Float): Pair<Offset, Offset> {
        val v = a - p0
        val den = u.x * t.y - u.y * t.x
        // At smoothing 0 the arc starts on the edge itself, the two tangents are the same line, and
        // there is no ramp to solve: the corner is the plain quarter circle and the cubic collapses
        // to a point, which is exactly what the arc then draws from.
        if (abs(den) < 1e-6f) return p0 to p0
        val l = (v.x * t.y - v.y * t.x) / den
        val lam = v.x * t.x + v.y * t.y - l * (u.x * t.x + u.y * t.y)
        val n = 3f * lam * lam / (2f * r * abs(den))
        val m = l - n
        require(m >= 0f) { "corner smoothing does not fit at radius $r: ramp would run backwards" }
        return Offset(p0.x + u.x * m, p0.y + u.y * m) to Offset(p0.x + u.x * l, p0.y + u.y * l)
    }

    /** Curvature at an endpoint of a cubic, from its three control points at that end. */
    fun curvature(p0: Offset, p1: Offset, p2: Offset): Float {
        val a = p1 - p0
        val b = p2 - p1
        val cross = abs(a.x * b.y - a.y * b.x)
        val la = hypot(a.x, a.y)
        if (la <= 0f) return 0f
        return 2f * cross / (3f * la * la * la)
    }
}

private class Corner(
    val centre: Offset,
    val diagonal: Offset,
    val incoming: Offset,
    val incomingTangent: Offset,
    val outgoing: Offset,
    val outgoingTangent: Offset,
)

private fun unit(v: Offset): Offset {
    val l = hypot(v.x, v.y)
    return if (l <= 0f) Offset(1f, 0f) else Offset(v.x / l, v.y / l)
}

private fun rotate(v: Offset, radians: Float): Offset {
    val c = cos(radians)
    val s = sin(radians)
    return Offset(v.x * c - v.y * s, v.x * s + v.y * c)
}

/** The path every G2 surface in the app shares: one geometry for the fill, the clip and the rim. */
fun smoothRoundRectPath(
    width: Float,
    height: Float,
    radius: Float,
    smoothing: Float = SmoothCorners.SMOOTHING,
): Path {
    val path = Path()
    if (radius <= 0f || width <= 0f || height <= 0f) {
        path.addRect(Rect(0f, 0f, width, height))
        return path
    }
    val extent = SmoothCorners.extent(radius, smoothing, width, height)
    val r = SmoothCorners.radiusFor(extent, smoothing)
    val theta = (Math.PI / 2.0 * (1.0 - smoothing)).toFloat()
    // Clockwise from the top edge: top-right, bottom-right, bottom-left, top-left.
    val corners = listOf(
        Corner(Offset(width - r, r), Offset(1f, -1f), Offset(width - extent, 0f), Offset(1f, 0f), Offset(width, extent), Offset(0f, 1f)),
        Corner(Offset(width - r, height - r), Offset(1f, 1f), Offset(width, height - extent), Offset(0f, 1f), Offset(width - extent, height), Offset(-1f, 0f)),
        Corner(Offset(r, height - r), Offset(-1f, 1f), Offset(extent, height), Offset(-1f, 0f), Offset(0f, height - extent), Offset(0f, -1f)),
        Corner(Offset(r, r), Offset(-1f, -1f), Offset(0f, extent), Offset(0f, -1f), Offset(extent, 0f), Offset(1f, 0f)),
    )
    path.moveTo(corners[3].outgoing.x, corners[3].outgoing.y)
    for (c in corners) {
        path.lineTo(c.incoming.x, c.incoming.y)
        val d = unit(c.diagonal)
        val a = c.centre + rotate(d, -theta / 2f) * r
        val b = c.centre + rotate(d, theta / 2f) * r
        val tA = unit(rotate(a - c.centre, (Math.PI / 2.0).toFloat()))
        val tB = unit(rotate(b - c.centre, (Math.PI / 2.0).toFloat()))
        val (c1, c2) = SmoothCorners.ramp(c.incoming, c.incomingTangent, a, tA, r)
        path.cubicTo(c1.x, c1.y, c2.x, c2.y, a.x, a.y)
        path.arcTo(
            Rect(c.centre.x - r, c.centre.y - r, c.centre.x + r, c.centre.y + r),
            Math.toDegrees(atan2((a.y - c.centre.y).toDouble(), (a.x - c.centre.x).toDouble())).toFloat(),
            Math.toDegrees(theta.toDouble()).toFloat(),
            false,
        )
        // The outgoing ramp is the incoming ramp time-reversed, so it is solved from the edge back
        // toward the arc and then drawn the other way round. That keeps one solver and one proof.
        val back = Offset(-c.outgoingTangent.x, -c.outgoingTangent.y)
        val (o1, o2) = SmoothCorners.ramp(c.outgoing, back, b, Offset(-tB.x, -tB.y), r)
        path.cubicTo(o2.x, o2.y, o1.x, o1.y, c.outgoing.x, c.outgoing.y)
    }
    path.close()
    return path
}

class SmoothCornerShape(
    private val radius: Dp,
    private val smoothing: Float = SmoothCorners.SMOOTHING,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }
        if (r <= 0f || size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }
        return Outline.Generic(smoothRoundRectPath(size.width, size.height, r, smoothing))
    }

    override fun equals(other: Any?): Boolean =
        other is SmoothCornerShape && other.radius == radius && other.smoothing == smoothing

    override fun hashCode(): Int = 31 * radius.hashCode() + smoothing.hashCode()
}

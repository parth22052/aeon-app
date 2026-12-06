package app.helio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Original stroke icons drawn on a 24x24 grid. */
@Composable
fun TabIcon(tab: Tab, color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.width / 24f
        val st = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        when (tab) {
            Tab.Today -> { drawCircle(color, 9f * s, p(12f, 12f), style = st); drawCircle(color, 4f * s, p(12f, 12f), style = st) }
            Tab.Sleep -> drawPath(Path().apply {
                moveTo(20f * s, 14f * s); cubicTo(11f * s, 21f * s, 3f * s, 12f * s, 9f * s, 4f * s)
                cubicTo(9f * s, 12f * s, 14f * s, 15f * s, 20f * s, 14f * s) }, color, style = st)
            Tab.Age -> drawPath(Path().apply {
                moveTo(12f * s, 3f * s); lineTo(20f * s, 6f * s); lineTo(19f * s, 14f * s)
                cubicTo(18f * s, 18f * s, 15f * s, 20f * s, 12f * s, 21f * s)
                cubicTo(9f * s, 20f * s, 6f * s, 18f * s, 5f * s, 14f * s); lineTo(4f * s, 6f * s); close() }, color, style = st)
            Tab.Health -> drawPath(Path().apply {
                moveTo(2f * s, 12f * s); lineTo(7f * s, 12f * s); lineTo(9.5f * s, 6f * s); lineTo(14f * s, 18f * s)
                lineTo(16.5f * s, 12f * s); lineTo(22f * s, 12f * s) }, color, style = st)
            Tab.You -> { drawCircle(color, 4f * s, p(12f, 8f), style = st)
                drawArc(color, 180f, 180f, false, p(5f, 14f), Size(14f * s, 12f * s), style = st) }
        }
    }
}

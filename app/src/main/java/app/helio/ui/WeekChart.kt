package app.helio.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal val PaperInk = Color(0xFF142D30)
internal val PaperSecondary = Color(0xFF405E60)

/** Touch columns and accessibility targets use the same calendar slots as the plotted points. */
@Composable
internal fun WeekChart(
    dates: List<LocalDate>,
    values: List<Double?>,
    selected: Int,
    select: (Int) -> Unit,
    accent: Color,
    surface: Color,
    format: (Double) -> String,
    bars: Boolean = false,
    origins: List<String?> = emptyList(),
) {
    val cursor by animateFloatAsState(selected.toFloat(), tween(if (LocalMotion.current) 150 else 0), label = "Selected day")
    val currentSelect by rememberUpdatedState(select)
    val readings = values.filterNotNull()
    val low = if (bars) 0.0 else readings.minOrNull() ?: 0.0
    val high = readings.maxOrNull() ?: low
    val count = dates.size
    Box(Modifier.fillMaxWidth().height(if (readings.isEmpty()) 54.dp else 118.dp)
        .pointerInput(count) {
            detectHorizontalDragGestures { change, _ ->
                currentSelect((change.position.x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1))
                change.consume()
            }
        }) {
        if (readings.isNotEmpty()) Canvas(Modifier.fillMaxSize().padding(bottom = 32.dp)) {
            val slot = size.width / count
            val inset = 8.dp.toPx()
            val floor = size.height - inset
            val height = floor - inset
            val guide = PaperInk.copy(alpha = 0.13f)
            listOf(inset, inset + height / 2, floor).forEach { y ->
                drawLine(guide, Offset(slot / 2, y), Offset(size.width - slot / 2, y), 1.dp.toPx())
            }
            fun x(i: Float) = slot * (i + 0.5f)
            drawLine(accent.copy(alpha = 0.32f), Offset(x(cursor), inset), Offset(x(cursor), floor), 1.dp.toPx())
            var previous: Offset? = null
            values.forEachIndexed { index, value ->
                val point = value?.let {
                    val fraction = if (high == low) 0.5f else ((it - low) / (high - low)).toFloat()
                    Offset(x(index.toFloat()), floor - height * fraction)
                }
                if (point != null && bars) {
                    val barHeight = (floor - point.y).coerceAtLeast(1.dp.toPx())
                    val width = slot * 0.56f
                    drawRoundRect(if (selected == index) accent else accent.copy(alpha = 0.34f),
                        Offset(point.x - width / 2, floor - barHeight), Size(width, barHeight), CornerRadius(4.dp.toPx()))
                } else if (point != null) {
                    val last = previous
                    if (last != null && (origins.isEmpty() || origins[index - 1] == origins[index])) {
                        val fill = Path().apply {
                            moveTo(last.x, floor); lineTo(last.x, last.y); lineTo(point.x, point.y)
                            lineTo(point.x, floor); close()
                        }
                        drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = 0.20f), Color.Transparent), inset, floor))
                        drawLine(accent, last, point, 2.dp.toPx(), StrokeCap.Round)
                    }
                    drawCircle(accent, if (selected == index) 5.dp.toPx() else 2.6.dp.toPx(), point)
                    if (selected == index) drawCircle(surface, 2.dp.toPx(), point)
                }
                previous = point
            }
        }
        Row(Modifier.fillMaxSize().selectableGroup()) {
            dates.forEachIndexed { index, date ->
                val name = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
                val value = values[index]?.let(format) ?: "No reading"
                Box(Modifier.weight(1f).fillMaxHeight()
                    .selectable(selected == index, role = Role.Tab) { select(index) }
                    .semantics { contentDescription = "$name, $value" }, contentAlignment = Alignment.BottomCenter) {
                    Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(
                            if (selected == index) PaperInk else Color.Transparent
                        ).padding(horizontal = Space.s, vertical = Space.xs),
                        color = if (selected == index) surface else PaperSecondary, style = T.label)
                }
            }
        }
    }
}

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
    unit: AxisUnit,
    origins: List<String?> = emptyList(),
    ink: Color = PaperInk,
    secondary: Color = PaperSecondary,
) {
    val cursor by animateFloatAsState(selected.toFloat(), tween(if (LocalMotion.current) 150 else 0), label = "Selected day")
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val view = androidx.compose.ui.platform.LocalView.current
    val currentSelect by rememberUpdatedState<(Int) -> Unit> { slot ->
        if (slot != selected) {
            view.hapticStep()
            select(slot)
        }
    }
    val axis = remember(values, unit) { chartAxis(values.filterNotNull(), unit) }
    val bars = unit == AxisUnit.Steps || unit == AxisUnit.Sleep
    val count = dates.size
    val footer = with(androidx.compose.ui.platform.LocalDensity.current) {
        maxOf(32.dp, T.label.lineHeight.toDp() + Space.l)
    }
    ChartFrame(axis, secondary, footer = footer) { edge ->
        Box(Modifier.fillMaxSize()
            .pointerInput(count, rtl) {
                detectHorizontalDragGestures { change, _ ->
                    val slot = (change.position.x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1)
                    currentSelect(if (rtl) count - 1 - slot else slot)
                    change.consume()
                }
            }) {
            if (axis != null) Canvas(Modifier.fillMaxSize().padding(bottom = footer)) {
                val slot = size.width / count
                val inset = edge.toPx()
                val floor = size.height - inset
                val height = floor - inset
                fun x(i: Float) = slot * (if (rtl) count - i - 0.5f else i + 0.5f)
                drawLine(accent.copy(alpha = 0.32f), Offset(x(cursor), inset), Offset(x(cursor), floor), 1.dp.toPx())
                var previous: Offset? = null
                values.forEachIndexed { index, value ->
                    val point = value?.let {
                        Offset(x(index.toFloat()), floor - height * axis.fraction(it))
                    }
                    if (point == null && bars) {
                        drawCircle(secondary.copy(alpha = 0.55f), 1.5.dp.toPx(), Offset(x(index.toFloat()), floor))
                    } else if (point != null && bars) {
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
                        .selectable(selected == index, role = Role.Tab) { currentSelect(index) }
                        .semantics { contentDescription = "$name, $value" }, contentAlignment = Alignment.BottomCenter) {
                        Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(
                                if (selected == index) ink else Color.Transparent
                            ).padding(horizontal = Space.xs, vertical = Space.xs).widthIn(min = 16.dp),
                            color = if (selected == index) surface else secondary, style = T.label, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
}

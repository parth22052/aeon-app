package app.helio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DecimalFormat
import kotlin.math.ceil
import kotlin.math.floor

internal enum class AxisUnit { Number, Breaths, Percent, Steps, Sleep }

/** Three equally spaced ticks. Values and bounds stay in the source unit, including sleep minutes. */
internal data class ChartAxis(val bottom: Double, val top: Double, val labels: List<String>) {
    fun fraction(value: Double) = ((value - bottom) / (top - bottom)).coerceIn(0.0, 1.0).toFloat()
}

internal fun chartAxis(values: List<Double>, unit: AxisUnit): ChartAxis? {
    if (values.isEmpty()) return null
    val high = values.max()
    val bars = unit == AxisUnit.Steps || unit == AxisUnit.Sleep
    val quantum = when (unit) {
        AxisUnit.Sleep -> if (high >= 120) 60.0 else 15.0
        AxisUnit.Steps -> when {
            high >= 10000 -> 1000.0
            high >= 1000 -> 500.0
            high >= 100 -> 50.0
            high >= 10 -> 5.0
            else -> 1.0
        }
        AxisUnit.Percent -> 1.0
        AxisUnit.Breaths -> if (high - values.min() < 2.0) 0.1 else 1.0
        AxisUnit.Number -> 1.0
    }
    val low = if (bars) 0.0 else floor(values.min() / quantum + 1e-8) * quantum
    val half = ceil((high - low) / (2 * quantum) - 1e-8).coerceAtLeast(1.0) * quantum
    // Center flat traces while keeping zero and full oxygen saturation inside physical limits.
    val base = when {
        bars -> 0.0
        high == values.min() -> (low - half).coerceAtLeast(0.0)
        else -> low
    }
    val bottom = if (unit == AxisUnit.Percent) minOf(base, 100.0 - 2 * half).coerceAtLeast(0.0) else base
    val format = DecimalFormat("0.#")
    val labels = (2 downTo 0).map { i ->
        val tick = bottom + i * half
        when (unit) {
            AxisUnit.Sleep -> if (tick % 60 == 0.0) format.format(tick / 60) + "h" else format.format(tick) + "m"
            AxisUnit.Percent -> format.format(tick) + "%"
            AxisUnit.Steps -> if (tick >= 1000 && tick % 100 == 0.0) format.format(tick / 1000) + "k" else format.format(tick)
            else -> format.format(tick)
        }
    }
    return ChartAxis(bottom, bottom + half * 2, labels)
}

/** Keep the label gutter outside the chart's gesture area. Tick centers and guides share one inset. */
@Composable
internal fun ChartFrame(
    axis: ChartAxis?,
    labelColor: Color,
    modifier: Modifier = Modifier,
    footer: Dp = 0.dp,
    plot: @Composable (inset: Dp) -> Unit,
) {
    val lineHeight = with(LocalDensity.current) { 16.sp.toDp() }
    val inset = lineHeight / 2
    val height = maxOf(70.dp, lineHeight * 2.5f) + lineHeight
    Row(modifier.fillMaxWidth().height(if (axis == null) footer + 22.dp else height + footer)) {
        if (axis != null) {
            Column(Modifier.height(height).padding(end = Space.s),
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.SpaceBetween) {
                axis.labels.forEach {
                    Box(Modifier.height(lineHeight), contentAlignment = Alignment.CenterEnd) {
                        Text(it, color = labelColor, style = T.caption.copy(fontSize = 11.sp, lineHeight = 14.sp,
                            fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().drawBehind {
            if (axis != null) {
                val start = inset.toPx()
                val end = size.height - footer.toPx() - start
                for (i in 0..2) {
                    val y = start + (end - start) * i / 2
                    drawLine(labelColor.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
            }
        }) { plot(inset) }
    }
}

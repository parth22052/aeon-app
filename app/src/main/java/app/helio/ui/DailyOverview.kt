package app.helio.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.helio.data.DailyMetrics
import app.helio.data.Origins
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Calendar slots stay in place when a writer skips a day. */
internal fun calendarWeek(end: LocalDate): List<LocalDate> =
    (6 downTo 0).map { end.minusDays(it.toLong()) }

@Composable
internal fun DailyVitals(days: List<DailyMetrics>, today: LocalDate, onInfo: (String) -> Unit) {
    val week = remember(days, today) {
        val records = days.associateBy { it.day }
        calendarWeek(today).map { records[it.toString()] }
    }
    val day = week.last()
    AeonCard(tint = C.Teal, hero = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Text("Vitals", style = T.title, color = C.Text, modifier = Modifier.weight(1f))
            Text("Health Connect", style = T.caption, color = C.Dim)
        }
        Spacer(Modifier.height(Space.m))
        BoxWithConstraints {
            val stacked = maxWidth < 236.dp || LocalDensity.current.fontScale > 1.35f
            val rhr: @Composable () -> Unit = {
                Vital("Resting HR", day?.restingHr?.toString(), "bpm", day?.restingHrSrc,
                    week.map { it?.restingHr?.toDouble() }) { onInfo("rhr") }
            }
            val hrv: @Composable () -> Unit = {
                Vital("HRV", day?.hrvMs?.let { "%.0f".format(it) }, "ms", day?.hrvSrc,
                    week.map { it?.hrvMs }) { onInfo("hrv") }
            }
            val oxygen: @Composable () -> Unit = {
                Vital("SpO₂", day?.spo2Pct?.let { "%.0f".format(it) }, "%", day?.spo2Src,
                    week.map { it?.spo2Pct }) { onInfo("spo2") }
            }
            val breathing: @Composable () -> Unit = {
                Vital("Breathing", day?.respRate?.let { "%.1f".format(it) }, "/min", day?.respSrc,
                    week.map { it?.respRate }) { onInfo("breathing") }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                if (stacked) {
                    rhr()
                    hrv()
                    oxygen()
                    breathing()
                } else {
                    VitalPair(rhr, hrv)
                    VitalPair(oxygen, breathing)
                }
            }
        }
    }
}

@Composable
private fun VitalPair(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { left() }
        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { right() }
    }
}

@Composable
private fun Vital(label: String, value: String?, unit: String, origin: String?, history: List<Double?>, open: () -> Unit) {
    val source = Origins.marker(origin)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control))
            .background(C.Text.copy(alpha = 0.045f))
            .clickable(role = Role.Button, onClickLabel = "Metric details", onClick = open)
            .padding(Space.m),
    ) {
        Text(label, style = T.label, color = C.TextSoft)
        Spacer(Modifier.height(Space.s))
        Text(value ?: "—", style = T.title, color = if (value == null) C.Dim else C.Text)
        Text(unit, style = T.caption, color = C.Dim)
        if (history.count { it != null } >= 2) {
            Spacer(Modifier.height(Space.s))
            VitalHistory(history)
            Text("7-day trend", style = T.caption, color = C.Dim)
        }
        if (source != null) Text(source, style = T.caption, color = C.TextSoft)
    }
}

@Composable
private fun VitalHistory(history: List<Double?>) {
    val readings = history.filterNotNull()
    val low = readings.min()
    val high = readings.max()
    val description = "Past seven days: " + history.joinToString(", ") { it?.let { v -> "%g".format(v) } ?: "no reading" }
    Canvas(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = description }) {
        val radius = 2.dp.toPx()
        var previous: Offset? = null
        history.forEachIndexed { index, value ->
            val point = value?.let {
                val position = if (high == low) 0.5f else ((it - low) / (high - low)).toFloat()
                Offset(radius + (size.width - 2 * radius) * index / history.lastIndex,
                    radius + (size.height - 2 * radius) * (1f - position))
            }
            if (point != null) {
                previous?.let { drawLine(C.Teal.copy(alpha = 0.55f), it, point, radius, StrokeCap.Round) }
                drawCircle(C.Teal, if (index == history.lastIndex) radius else radius * 0.65f, point)
            }
            previous = point
        }
    }
}

@Composable
internal fun StepWeek(dates: List<LocalDate>, days: List<DailyMetrics>) {
    val values = remember(dates, days) {
        val counts = days.associate { it.day to it.steps }
        dates.map { counts[it.toString()] }
    }
    val peak = values.filterNotNull().maxOrNull() ?: return
    Spacer(Modifier.height(Space.l))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        dates.forEachIndexed { index, date ->
            val steps = values[index]
            val selected = index == dates.lastIndex
            val color = if (selected) C.Blue else C.Blue.copy(alpha = 0.44f)
            val fraction by animateFloatAsState(
                targetValue = (steps ?: 0).toFloat() / peak.coerceAtLeast(1),
                animationSpec = tween(if (LocalMotion.current) 260 else 0), label = "Steps",
            )
            val description = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) +
                (steps?.let { ", $it steps" } ?: ", no reading")
            Column(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.BottomCenter) {
                    if (steps == null) {
                        Text("—", style = T.caption, color = C.Dim)
                    } else {
                        Box(Modifier.fillMaxWidth().height((48.dp * fraction).coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(Space.xs)).background(color))
                    }
                }
                Spacer(Modifier.height(Space.xs))
                Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = T.caption, color = if (selected) C.Text else C.Dim)
            }
        }
    }
}

@Composable
internal fun Disclosure(title: String, detail: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val motion = LocalMotion.current
    Column(
        Modifier.fillMaxWidth().then(if (motion) Modifier.animateContentSize(tween(220)) else Modifier),
        verticalArrangement = Arrangement.spacedBy(Space.cardGap),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control)).background(C.Card)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button) { expanded = !expanded }.padding(Space.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = T.headline, color = C.Text)
                Text(detail, style = T.caption, color = C.Dim)
            }
            Spacer(Modifier.width(Space.s))
            Text(if (expanded) "Hide" else "Show", style = T.bodyStrong, color = C.Teal)
        }
        if (expanded) content()
    }
}

package app.helio.ui

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.helio.data.DailyMetrics
import app.helio.data.Origins
import app.helio.data.SleepInterval
import app.helio.data.SleepPhase
import app.helio.data.SleepTimeline
import java.util.Date
import kotlin.math.roundToInt

private val SleepPhase.tint get() = when (this) {
    SleepPhase.Awake -> Color(0xFFFF9A83)
    SleepPhase.Rem -> Color(0xFF52DEBE)
    SleepPhase.Light -> Color(0xFF78B5FF)
    SleepPhase.Deep -> Color(0xFFAE92FF)
    SleepPhase.Sleeping -> C.TextSoft
}

internal fun stageDuration(minutes: Int) = if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"

@Composable
internal fun SleepStagesCard(day: DailyMetrics?, date: String) {
    val night = day?.sleepTimeline
    val context = LocalContext.current
    val hasTimeline = night != null && night.intervals.isNotEmpty() && night.duration > 0
    var cursor by rememberSaveable(day?.day, night?.start) { mutableLongStateOf(night?.initialCursor() ?: 0L) }
    AeonCard(tint = SleepPhase.Deep.tint, hero = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sleep stages", style = T.headline, color = C.Text)
                Text(date, style = T.caption, color = C.TextSoft)
            }
            if (hasTimeline) {
                TextButton(onClick = {
                    context.startActivity(Intent(context, SleepChartActivity::class.java)
                        .putExtra("day", day.day).putExtra("cursor", cursor))
                }) { Text("Expand ↗", style = T.bodyStrong, color = C.Teal) }
            }
        }
        Spacer(Modifier.height(Space.m))
        val asleep = day?.sleepMinutes
        if (day == null || asleep == null || listOf(day.awakeMin, day.lightMin, day.remMin, day.deepMin).all { it == null }) {
            Text(if (asleep == null) "No sleep session shared for this night."
                else "Only the session length was shared. Awake time and sleep stages are unavailable.",
                style = T.body, color = C.TextSoft)
            return@AeonCard
        }

        val awake = day.awakeMin
        val total = night?.let { (it.duration / 60_000.0).roundToInt() } ?: awake?.plus(asleep)
        if (total != null && total > 0 && awake != null) {
            val efficiency = night?.takeIf { it.duration > 0 }?.let { it.asleepMillis * 100.0 / it.duration }
                ?: (asleep * 100.0 / total)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("In bed" to stageDuration(total), "Awake" to stageDuration(awake),
                    "Efficiency" to "${efficiency.roundToInt()}%").forEach { (name, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(name, style = T.caption, color = C.TextSoft)
                        Text(value, style = T.headline, color = if (name == "Awake") SleepPhase.Awake.tint else C.Text)
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        if (hasTimeline) {
            StageTimeline(night, cursor, { cursor = it })
        } else {
            Text("Only stage totals are available for this night.", style = T.caption, color = C.TextSoft)
        }
        val totals = listOf(SleepPhase.Rem to day.remMin, SleepPhase.Light to day.lightMin, SleepPhase.Deep to day.deepMin)
        val unstaged = asleep - totals.sumOf { it.second ?: 0 }
        if (asleep > 0) {
            Spacer(Modifier.height(Space.m))
            Hairline()
            Spacer(Modifier.height(Space.s))
            Text("Share of time asleep", style = T.caption, color = C.TextSoft)
            for ((phase, minutes) in totals + (SleepPhase.Sleeping to unstaged.takeIf { it > 0 })) {
                if (minutes == null) continue
                val fraction = (minutes.toFloat() / asleep).coerceIn(0f, 1f)
                val fill by animateFloatAsState(fraction, if (LocalMotion.current) Motion.sweep else tween(0),
                    label = "Stage share")
                Row(Modifier.fillMaxWidth().padding(vertical = Space.s),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text(phase.label, style = T.label, color = phase.tint, modifier = Modifier.widthIn(min = 40.dp))
                    Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(C.Track)) {
                        Box(Modifier.fillMaxWidth(fill.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(phase.tint))
                    }
                    Text("${(fraction * 100).roundToInt()}%", style = T.caption, color = C.TextSoft)
                    Text(stageDuration(minutes), style = T.bodyStrong, color = C.Text,
                        modifier = Modifier.widthIn(min = 62.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
        Origins.marker(day.sleepSrc)?.let { Text(it, style = T.caption, color = C.Dim) }
    }
}

internal fun SleepTimeline.initialCursor(): Long {
    val span = intervals.lastOrNull() ?: return start
    return span.start + (span.end - span.start) / 2
}

@Composable
internal fun StageTimeline(
    night: SleepTimeline, cursor: Long, onCursor: (Long) -> Unit,
    expandedHeight: androidx.compose.ui.unit.Dp? = null,
) {
    val spans = night.intervals
    val motion = LocalMotion.current
    val view = LocalView.current
    val lanes = remember(spans) {
        val detailed = spans.any { it.phase !in listOf(SleepPhase.Awake, SleepPhase.Sleeping) }
        SleepPhase.entries.filter { phase ->
            (detailed && phase != SleepPhase.Sleeping) || spans.any { it.phase == phase }
        }
    }
    val selected = night.intervalAt(cursor)
    val current = spans.getOrNull(selected)
    val context = LocalContext.current
    val clock = remember(context) { DateFormat.getTimeFormat(context) }
    fun time(ms: Long) = clock.format(Date(ms))
    val update by rememberUpdatedState(onCursor)
    val lastInterval = remember(night) { mutableIntStateOf(selected) }
    fun inspect(x: Float, width: Int) {
        val time = night.timeAt(x / width.coerceAtLeast(1))
        val stage = night.intervalAt(time)
        if (stage != lastInterval.intValue) {
            lastInterval.intValue = stage
            view.hapticStep()
        }
        update(time)
    }
    fun select(s: SleepInterval) = update(s.start + (s.end - s.start) / 2)
    val interval = current?.let { "${time(it.start)} – ${time(it.end)}" } ?: "No recorded stage"
    val length = current?.let {
        val mins = ((it.end - it.start) / 60_000.0).roundToInt()
        if (mins == 0) "<1m" else stageDuration(mins)
    }
    val title = current?.let { "${it.phase.label}  ·  $length" } ?: "Gap"
    val large = LocalDensity.current.fontScale > 1.2f
    val expanded = expandedHeight != null
    val laneHeight = expandedHeight?.div(lanes.size) ?: if (large) 42.dp else 34.dp
    val hasGaps = spans.sumOf { it.end - it.start } < night.duration
    val tint by animateColorAsState(current?.phase?.tint ?: C.TextSoft,
        tween(if (motion) 140 else 0), label = "Selected stage")
    var touching by remember(night) { mutableStateOf(false) }
    val halo by animateFloatAsState(if (touching) 1.45f else 1f,
        if (motion) Motion.press else tween(0), label = "Pointer focus")
    val hasPulse = spans.any { it.heartRate != null }
    val hasBreathing = spans.any { it.breathing != null }
    val vitals = listOfNotNull(
        if (hasPulse) "Avg HR " + (current?.heartRate?.let { "${it.roundToInt()} bpm" } ?: "—") else null,
        if (hasBreathing) "Avg breathing " + (current?.breathing?.let { "${Vital.Respiration.format(it)}/min" } ?: "—") else null,
    )
    Column(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.control))
        .background(tint.copy(alpha = 0.09f)).padding(horizontal = Space.m, vertical = Space.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = T.bodyStrong, color = tint)
                Text(interval, style = T.caption, color = C.TextSoft)
            }
            if (expanded && vitals.isNotEmpty()) {
                Column(Modifier.weight(1f)) {
                    vitals.forEach { Text(it, style = T.label, color = C.TextSoft) }
                }
            }
            Text(time(cursor), style = T.bodyStrong, color = C.Text)
        }
        if (!expanded && vitals.isNotEmpty()) {
            Text(vitals.joinToString(if (large) "\n" else "  ·  "), style = T.caption, color = C.TextSoft)
        }
    }
    Spacer(Modifier.height(Space.s))
    Row {
        Column(Modifier.padding(end = Space.s)) {
            for (phase in lanes) Box(Modifier.height(laneHeight), contentAlignment = Alignment.CenterStart) {
                Text(phase.label, style = T.caption, color = phase.tint)
            }
        }
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(laneHeight * lanes.size)
                .semantics {
                    contentDescription = "Sleep stages from ${time(night.start)} to ${time(night.end)}"
                    stateDescription = "$title, $interval, ${time(cursor)}"
                    customActions = listOf(
                        CustomAccessibilityAction("Next interval") {
                            spans.firstOrNull { it.start > cursor }?.let { select(it); true } ?: false
                        },
                        CustomAccessibilityAction("Previous interval") {
                            spans.lastOrNull { it.end <= cursor }?.let { select(it); true } ?: false
                        })
                }
                .pointerInput(night) { detectTapGestures { inspect(it.x, size.width) } }
                .pointerInput(night) {
                    detectHorizontalDragGestures(
                        onDragStart = { touching = true },
                        onDragEnd = { touching = false },
                        onDragCancel = { touching = false },
                    ) { change, _ ->
                        inspect(change.position.x, size.width)
                        change.consume()
                    }
                }) {
                val step = size.height / lanes.size
                fun x(t: Long) = (t - night.start).toFloat() / night.duration * size.width
                fun y(phase: SleepPhase) = (lanes.indexOf(phase) + 0.5f) * step
                for (lane in lanes) {
                    drawLine(C.Hairline, Offset(0f, y(lane)), Offset(size.width, y(lane)), 1.dp.toPx())
                }
                for (i in 0..4) {
                    val pos = size.width * i / 4
                    drawLine(C.Hairline, Offset(pos, 0f), Offset(pos, size.height), 1.dp.toPx())
                }
                spans.forEachIndexed { index, s ->
                    val left = x(s.start)
                    val width = (x(s.end) - left).coerceAtLeast(1f)
                    val center = y(s.phase)
                    val previous = spans.getOrNull(index - 1)
                    if (previous?.end == s.start) {
                        drawLine(s.phase.tint.copy(alpha = 0.42f), Offset(left, y(previous.phase)),
                            Offset(left, center), 1.dp.toPx())
                    }
                    val h = step * 0.61f
                    val radius = minOf(4.dp.toPx(), width / 2)
                    val color = s.phase.tint
                    drawRoundRect(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.66f)),
                        center - h / 2, center + h / 2), Offset(left, center - h / 2), Size(width, h),
                        CornerRadius(radius), alpha = if (selected == index) 1f else 0.78f)
                }
                val pointer = x(cursor).coerceIn(0f, size.width)
                drawLine(C.Text, Offset(pointer, 0f), Offset(pointer, size.height), 1.25.dp.toPx())
                if (current != null) {
                    val point = Offset(pointer, y(current.phase))
                    drawCircle(current.phase.tint.copy(alpha = 0.3f), 10.dp.toPx() * halo, point)
                    drawCircle(C.Text, 5.dp.toPx(), point)
                    drawCircle(current.phase.tint, 3.dp.toPx(), point)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.xs), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time(night.start), style = T.caption, color = C.TextSoft)
                if (expanded && !large) Text(time(night.start + night.duration / 4), style = T.caption, color = C.Dim)
                if (!large || expanded) Text(time(night.start + night.duration / 2), style = T.caption, color = C.Dim)
                if (expanded && !large) Text(time(night.start + night.duration * 3 / 4), style = T.caption, color = C.Dim)
                Text(time(night.end), style = T.caption, color = C.TextSoft)
            }
        }
    }
    if (!expanded) {
        Spacer(Modifier.height(Space.s))
        Text("Tap or drag to explore the night." + if (hasGaps) " Gaps have no recorded stage." else "",
            style = T.caption, color = C.TextSoft)
    }
}

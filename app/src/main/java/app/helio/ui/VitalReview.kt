package app.helio.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.helio.data.DailyMetrics
import app.helio.data.Origins
import app.helio.domain.PersonalReference
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal enum class Vital(
    val label: String, val title: String, val unit: String, val key: String, val permission: String,
    val read: (DailyMetrics) -> Double?, val origin: (DailyMetrics) -> String?,
) {
    Pulse("Rest HR", "Resting heart rate", "bpm", "rhr", "resting_heart_rate", { it.restingHr?.toDouble() }, { it.restingHrSrc }),
    Variability("HRV", "Heart rate variability", "ms", "hrv", "heart_rate_variability", { it.hrvMs }, { it.hrvSrc }),
    Oxygen("SpO₂", "Blood oxygen", "%", "spo2", "oxygen_saturation", { it.spo2Pct }, { it.spo2Src }),
    Respiration("Breathing", "Breathing rate", "/min", "breathing", "respiratory_rate", { it.respRate }, { it.respSrc });

    // Use the same precision for chart geometry, spoken values and the selected reading.
    // The stored samples and personal baselines retain their original precision.
    private val decimals get() = if (this == Respiration) 1 else 0
    fun displayed(value: Double) = BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).toDouble()
    fun format(value: Double) = "%.${decimals}f".format(displayed(value))
}

private val MintPaper = Color(0xFFF2F1DC)
private val Forest = Color(0xFF256A59)
internal val NightPaper = Color(0xFFE4E2F5)
internal val NightInk = Color(0xFF575181)

/** Settle the new reading into place without interpolating through unmeasured values. */
@Composable
internal fun Modifier.readingChange(value: String): Modifier {
    if (!LocalMotion.current) return this
    val progress = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (previous != value) {
            previous = value
            progress.snapTo(0f)
            progress.animateTo(1f, tween(185, easing = Ease.out))
        }
    }
    return graphicsLayer {
        alpha = 0.65f + 0.35f * progress.value
        translationY = 5.dp.toPx() * (1f - progress.value)
    }
}

@Composable
internal fun ReviewNumber(value: String, unit: String = "") {
    Row(Modifier.readingChange(value), verticalAlignment = Alignment.Bottom) {
        Text(value, style = T.metric.copy(fontSize = 49.sp, lineHeight = 55.sp, letterSpacing = (-2).sp),
            color = PaperInk)
        if (unit.isNotEmpty()) {
            Spacer(Modifier.width(Space.s))
            Text(unit, style = T.bodyStrong, color = PaperSecondary, modifier = Modifier.padding(bottom = Space.s))
        }
    }
}

@Composable
internal fun DailyVitals(days: List<DailyMetrics>, today: LocalDate, missing: Set<String>,
    onConnection: () -> Unit, onInfo: (String) -> Unit) {
    val dates = remember(today) { calendarWeek(today) }
    val week = remember(days, dates) {
        val byDay = days.associateBy { it.day }
        dates.map { byDay[it.toString()] }
    }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val standout = remember(days, today) {
        week.last()?.let { signals(it, days).firstOrNull { signal -> signal.outside }?.vital }
    }
    val active = Vital.entries.find { it.name == chosen } ?: standout
        ?: Vital.entries.firstOrNull { week.last()?.let(it.read) != null }
        ?: Vital.entries.firstOrNull { vital -> week.any { it?.let(vital.read) != null } } ?: Vital.Pulse
    var index by rememberSaveable(today.toString()) { mutableIntStateOf(dates.lastIndex) }
    val date = dates[index]
    val day = week[index]
    val motion = LocalMotion.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(MintPaper)) {
        Crossfade(active, animationSpec = tween(if (motion) 160 else 0), label = "Vital change") { vital ->
            val values = week.map { it?.let(vital.read) }
            val origins = week.map { it?.let(vital.origin) }
            val value = values[index]
            val reference = remember(days, date, vital) {
                PersonalReference.before(date, days, origins[index], vital.read, vital.origin)
            }
            val comparison = if (reference != null && value != null) {
                val direction = when {
                    vital.format(value) == vital.format(reference.median) -> "At"
                    value > reference.median -> "Above"
                    else -> "Below"
                }
                "$direction your recent median of ${vital.format(reference.median)} ${vital.unit} · ${reference.count} prior days"
            } else null
            Column {
                JournalCover(app.helio.R.drawable.journal_day, MintPaper) {
                    Text(vital.title, style = T.headline, color = PaperInk)
                    Spacer(Modifier.height(Space.xs))
                    ReviewNumber(value?.let(vital::format) ?: "—", if (value != null) vital.unit else "")
                    val source = day?.let(vital.origin)?.let(Origins::marker)
                    Text(listOfNotNull(if (value == null && vital.permission in missing) "Read access is off"
                        else if (value == null) "No shared reading" else "Health Connect", source)
                        .joinToString(" · "), style = T.caption, color = PaperSecondary)
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.l)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM")), style = T.bodyStrong,
                            color = PaperInk, modifier = Modifier.weight(1f))
                        val needsAccess = value == null && vital.permission in missing
                        if (date == today) Text(if (needsAccess) "Review access" else "Metric info", style = T.label, color = Forest,
                            modifier = Modifier.clickable(role = Role.Button) { if (needsAccess) onConnection() else onInfo(vital.key) }
                                .padding(vertical = Space.m))
                    }
                    WeekChart(dates, values.map { it?.let(vital::displayed) }, index, { index = it }, Forest, MintPaper,
                        { "${vital.format(it)} ${vital.unit}" },
                        unit = when (vital) {
                            Vital.Respiration -> AxisUnit.Breaths
                            Vital.Oxygen -> AxisUnit.Percent
                            else -> AxisUnit.Number
                        }, origins = origins)
                    Spacer(Modifier.height(Space.s))
                    Text(comparison ?: "${values.count { it != null }} of 7 days recorded",
                        style = T.caption, color = PaperSecondary)
                    Spacer(Modifier.height(Space.m))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(PaperInk.copy(alpha = 0.12f)))
        val view = LocalView.current
        val large = LocalDensity.current.fontScale > 1.3f
        Column(Modifier.selectableGroup().padding(Space.s)) {
            Vital.entries.chunked(if (large) 2 else 4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    row.forEach { vital ->
                        val selected = active == vital
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.control))
                            .background(if (selected) PaperInk else Color.Transparent)
                            .selectable(selected, role = Role.Tab) {
                                if (!selected) view.hapticSelect()
                                chosen = vital.name
                            }
                            .padding(vertical = Space.s), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(vital.label, style = T.caption, color = if (selected) MintPaper else PaperSecondary)
                            Text(day?.let(vital.read)?.let(vital::format) ?: "—", style = T.value,
                                color = if (selected) MintPaper else PaperInk)
                        }
                    }
                }
            }
        }
    }
    if (date == today && day?.let(active.read) != null) {
        val reference = remember(days, today, active) {
            PersonalReference.before(today, days, active.origin(day), active.read, active.origin)
        }
        val high = reference != null && (active.read(day) ?: 0.0) > reference.high
        val practice = when {
            active == Vital.Pulse && high -> "rhr_check"
            active == Vital.Respiration && high -> "breathing_check"
            else -> active.key
        }
        val shortfall = if (active == Vital.Variability) day.sleepMinutes?.let {
            (LocalProfile.current.sleepNeedMin - it).coerceAtLeast(0)
        } else null
        VitalPractice(practice, today, shortfall)
    }
}

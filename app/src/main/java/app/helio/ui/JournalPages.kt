package app.helio.ui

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.helio.R
import app.helio.data.DailyMetrics
import app.helio.data.Origins
import app.helio.data.ProfileStore
import app.helio.domain.BodyAge
import app.helio.domain.PersonalReference
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal val PeachPaper = Color(0xFFFFE7D6)
private val SeaPaper = Color(0xFFDBEFF0)
private val GoldPaper = Color(0xFFF8EBCF)

@Composable
internal fun JournalPanel(
    art: Int, paper: Color, overline: String, title: String, note: String,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(paper)) {
        JournalCover(art, paper) {
            Text(overline, style = T.label, color = PaperSecondary)
            Spacer(Modifier.height(Space.xs))
            Text(title, style = T.display.copy(fontFamily = FontFamily.Serif), color = PaperInk)
            Spacer(Modifier.height(Space.xs))
            Text(note, style = T.caption, color = PaperSecondary)
        }
        Column(Modifier.fillMaxWidth().padding(Space.l), content = body)
    }
}

@Composable
private fun PaperRule() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(PaperInk.copy(alpha = 0.12f)))
}

@Composable
internal fun AgeJournal(days: List<DailyMetrics>, age: BodyAge.Out, openSettings: () -> Unit) {
    val result = (age as? BodyAge.Out.Ok)?.r
    val profile = LocalProfile.current
    val eligible = profile.age in 20..79
    val target = if (result == null) 21 else 90
    val window = if (result == null) 30 else 180
    val history = days.take(window)
    val pulse = history.count { it.restingHr != null }
    val sleep = history.count { it.sleepMinutes != null }
    val title = when {
        result != null -> "${result.years} years"
        !eligible -> "Out of range"
        else -> "Taking root"
    }
    val note = when {
        result != null -> "Estimated range  ${result.low}–${result.high} years"
        !eligible -> "For ages 20 to 79"
        else -> "Building your first estimate"
    }
    JournalPanel(R.drawable.journal_age, GoldPaper, if (result?.early == true) "Early estimate" else "Body age estimate", title, note) {
        if (eligible) {
            Text(if (target == 21) "First estimate" else "Longer history", style = T.headline, color = PaperInk)
            Spacer(Modifier.height(Space.xs))
            Text(if (result != null && !result.early) "Both have reached $target readings in your last $window records." else "Each needs $target readings across your last $window daily records.", style = T.caption, color = PaperSecondary)
            listOf("Resting heart rate" to pulse, "Time asleep" to sleep).forEach { (label, count) ->
                Spacer(Modifier.height(Space.l))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = T.bodyStrong, color = PaperInk, modifier = Modifier.weight(1f))
                    Text("$count recorded", style = T.caption, color = PaperSecondary)
                }
                Spacer(Modifier.height(Space.s))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                    .background(PaperInk.copy(alpha = 0.10f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((count.toFloat() / target).coerceAtMost(1f))
                        .clip(RoundedCornerShape(50)).background(Color(0xFF9C5527)))
                }
            }
            Spacer(Modifier.height(Space.m))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = openSettings),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Profile age  ·  ${profile.age}", style = T.body, color = PaperSecondary, modifier = Modifier.weight(1f))
            Text("Review profile  ›", style = T.label, color = PaperInk)
        }
    }
    val today = LocalDate.now()
    val week = calendarWeek(today).map { it.toString() }.toSet()
    val nights = days.filter { it.day in week }.mapNotNull { it.sleepMinutes }
    if (nights.isNotEmpty()) {
        val met = nights.count { it >= profile.sleepNeedMin }
        AeonCard {
            Label("Your sleep goal this week")
            Spacer(Modifier.height(Space.s))
            Text("$met of ${nights.size} recorded nights", style = T.title, color = C.Text)
            Spacer(Modifier.height(Space.xs))
            Text(if (met == nights.size) "You reached your goal every recorded night. Keep the wind-down routine that worked for you."
                else "Pick a wake-up time for tomorrow. Count back ${profile.sleepNeedMin / 60}h ${profile.sleepNeedMin % 60}m for sleep and leave a little time to settle in.",
                style = T.body, color = C.TextSoft)
        }
    } else {
        AeonCard {
            Label("A clearer picture")
            Spacer(Modifier.height(Space.s))
            Text("No sleep sessions came through this week. Check last night in Zepp and review sleep access in Health Connect. Missing nights stay blank.",
                style = T.body, color = C.TextSoft)
        }
    }
}

internal data class Signal(val vital: Vital, val value: Double, val reference: PersonalReference?) {
    val outside = reference != null && reference.count >= 7 && when (vital) {
        Vital.Variability, Vital.Oxygen -> value < reference.low
        Vital.Pulse, Vital.Respiration -> value > reference.high
    }
    val practice = when {
        outside && vital == Vital.Pulse -> "rhr_check"
        outside && vital == Vital.Respiration -> "breathing_check"
        else -> vital.key
    }
}

internal fun signals(day: DailyMetrics, days: List<DailyMetrics>): List<Signal> =
    Vital.entries.mapNotNull { v ->
        val value = v.read(day) ?: return@mapNotNull null
        Signal(v, value, PersonalReference.before(LocalDate.parse(day.day), days, v.origin(day), v.read, v.origin))
    }

@Composable
internal fun HealthJournal(days: List<DailyMetrics>, date: LocalDate, onInfo: (String) -> Unit, onAccess: () -> Unit) {
    val today = LocalDate.now()
    val current = days.firstOrNull { it.day == date.toString() }
    val rows = remember(current, days) { current?.let { signals(it, days) }.orEmpty() }
    var choice by rememberSaveable(date.toString()) { mutableStateOf<String?>(null) }
    val sleepGap = current?.sleepMinutes?.let { LocalProfile.current.sleepNeedMin - it }
    val focus = rows.find { it.vital.key == choice } ?: rows.find { it.outside }
        ?: rows.find { it.vital == Vital.Variability && (sleepGap ?: 0) >= 30 }
        ?: rows.firstOrNull()
    val changes = rows.count { it.outside }
    val shortNight = (sleepGap ?: 0) >= 30 && rows.any { it.vital == Vital.Variability }
    val heading = when {
        rows.isEmpty() -> if (date == today) "Waiting for data" else "No readings"
        changes > 0 -> if (changes == 1) "One change" else "$changes changes"
        rows.any { it.reference == null || it.reference.count < 7 } -> "Getting to know you"
        shortNight -> "Short night"
        else -> "Your rhythm"
    }
    JournalPanel(R.drawable.journal_health, SeaPaper, if (date == today) "Today’s readings" else date.format(DateTimeFormatter.ofPattern("EEE d MMM")), heading,
        when {
            changes > 0 -> "Outside your recent range"
            shortNight -> "$sleepGap min under your sleep goal"
            else -> "${rows.size} of 4 vitals shared"
        }) {
        if (rows.isNotEmpty()) {
            Text(if (date == today) "Tap a reading for guidance" else "Readings and previous medians", style = T.label, color = PaperSecondary)
            Spacer(Modifier.height(Space.s))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                rows.forEach { signal ->
                    val v = signal.vital
                    val active = signal == focus
                    val sub = signal.reference?.let {
                        "Median ${v.format(it.median)} · ${it.count} days"
                    } ?: "Building history"
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control))
                        .background(if (active) PaperInk else Color.Transparent)
                        .selectable(active, role = Role.Tab) { choice = v.key }
                        .padding(Space.m), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (v == Vital.Variability) "HRV" else v.title, style = T.bodyStrong,
                                color = if (active) SeaPaper else PaperInk)
                            Text(listOfNotNull(sub, Origins.marker(current?.let(v.origin))).joinToString(" · "),
                                style = T.caption, color = if (active) SeaPaper else PaperSecondary)
                        }
                        Spacer(Modifier.width(Space.xs))
                        val arrow = if (!signal.outside) "" else if (v == Vital.Pulse || v == Vital.Respiration) "↑ " else "↓ "
                        Text("$arrow${v.format(signal.value)} ${v.unit}", style = T.bodyStrong,
                            color = if (active) SeaPaper else PaperInk)
                    }
                }
            }
            Spacer(Modifier.height(Space.s))
            Text(if (changes > 0) "Arrows mark a value outside the previous 14 days, with at least 7 days recorded by the same source."
                else "Medians use readings from the same source over the previous 14 days.",
                style = T.caption, color = PaperSecondary)
        }
        if (rows.size < Vital.entries.size) {
            Text("Review Health Connect  ›", style = T.bodyStrong, color = PaperInk,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onAccess).padding(vertical = Space.l))
        }
    }
    if (focus != null && date == today) {
        VitalPractice(focus.practice, today, sleepGap,
            onInfo = { onInfo(focus.vital.key) })
    }
}

@Composable
internal fun PracticeJournal() {
    val today = LocalDate.now()
    val week = remember(today) { calendarWeek(today) }
    val context = LocalContext.current
    val store = remember(context) { ProfileStore(context) }
    val habits = listOf("rhr" to "Easy movement", "hrv" to "Regular bedtime", "breathing" to "Breathing break")
    var marks by remember(today) { mutableStateOf(habits.associate { (key, _) ->
        key to week.filter { store.practiced(it, key) }.toSet()
    }) }
    val count = marks.values.flatten().distinct().size
    JournalPanel(R.drawable.journal_you, PeachPaper, "Your last 7 days",
        if (count == 0) "Start small" else "$count of 7 days",
        when (count) {
            0 -> "Choose one habit to try today."
            7 -> "You made time every day."
            else -> "With at least one check-in"
        }) {
        Text("Today’s check-in", style = T.headline, color = PaperInk)
        Text("Tap a habit you completed. Tap again to undo.", style = T.caption, color = PaperSecondary)
        Spacer(Modifier.height(Space.s))
        habits.forEach { (key, label) ->
            val dates = marks.getValue(key)
            val done = today in dates
            PaperRule()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
                onClickLabel = if (done) "Undo today's check-in" else "Mark complete") {
                store.setPracticed(today, key, !done)
                marks = marks + (key to if (done) dates - today else dates + today)
            }.padding(vertical = Space.m), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = T.bodyStrong, color = PaperInk)
                    Spacer(Modifier.height(Space.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        week.forEach { date ->
                            Box(Modifier.width(15.dp).height(5.dp).clip(RoundedCornerShape(50))
                                .background(if (date in dates) Color(0xFFAC4E35) else PaperInk.copy(alpha = 0.12f)))
                        }
                    }
                }
                Text(if (done) "✓  Done" else "Mark done", style = T.label, color = if (done) Color.White else PaperInk,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (done) PaperInk else PaperInk.copy(alpha = 0.08f))
                        .padding(horizontal = Space.m, vertical = Space.s))
            }
        }
        val format = DateTimeFormatter.ofPattern("d MMM")
        Text("${week.first().format(format)} – ${today.format(format)}  ·  Saved on this phone", style = T.caption, color = PaperSecondary)
    }
}

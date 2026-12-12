package app.helio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.records.ExerciseSessionRecord
import app.helio.data.DailyMetrics
import app.helio.data.ExerciseSession
import app.helio.data.HrSample
import app.helio.data.Origins
import app.helio.data.Spo2Sample
import app.helio.data.SyncStatus
import app.helio.domain.*
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.*
import kotlin.math.roundToInt

val LocalProfile = compositionLocalOf { app.helio.domain.Profile() }

private const val NP = "\u2014"

/**
 * What a row shows when it has no value: a dash, never a sentence.
 *
 * "not provided" and "not allowed" were two words doing the explaining on a card whose whole job is
 * to show numbers, and a card carrying an apology reads as broken. A dash is the absence, and the
 * reason for it is one tap away on the metric's page, which names the source when the value is there
 * and the reason when it is not. Nothing here can print a zero for a missing value.
 */
// The permission set carries platform names (resting_heart_rate) while the rows ask in short form
// (restingheartrate), so comparing them raw never matched and every refused permission read as
// "not provided": the frame showed "Skin temp / not provided" on a phone where the permission had
// simply not been granted. Underscores are ignored here so the mapping lives in one place.
/**
 * Health Connect's own short permission name in words. The set Aeon asks for is fixed, so the names
 * it can show are too, and anything new falls back to the identifier split into words rather than
 * disappearing.
 */
private fun prettyPermission(short: String): String = when (short) {
    "heart_rate" -> "Heart rate"
    "heart_rate_variability" -> "Heart rate variability"
    "resting_heart_rate" -> "Resting heart rate"
    "sleep" -> "Sleep"
    "steps" -> "Steps"
    "oxygen_saturation" -> "Blood oxygen"
    "respiratory_rate" -> "Breathing rate"
    "exercise" -> "Workouts"
    "distance" -> "Distance"
    "total_calories_burned" -> "Total calories"
    "active_calories_burned" -> "Active calories"
    "skin_temperature" -> "Skin temperature"
    else -> short.split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}

private fun absent(missing: Set<String>, key: String): String {
    // A refused permission and an empty dataset are different states, and they both show a dash. The
    // metric's page asks this same question to say which one it is, so the card can stay a number.
    return NP
}

/**
 * The one line that names any value on a card that did not come from the strap, and says nothing
 * when every value on it did. Values from the same app share one line, so a card whose numbers all
 * come from one place reads as one sentence rather than a repeated package name.
 */
@Composable
private fun SourceNote(vararg items: Pair<String, String?>) {
    val bySource = items
        .mapNotNull { (name, pkg) -> Origins.marker(pkg)?.let { it to name } }
        .groupBy({ it.first }, { it.second })
        .map { (marker, names) -> names.joinToString(", ") + " " + marker }
    if (bySource.isNotEmpty()) {
        Spacer(Modifier.height(Space.s))
        // Dim, not amber. As amber this line was louder than the number it annotates, and on Today
        // two of them ran at once: the note saying where a value came from was competing with the
        // value. It is secondary information, so it is painted like every other secondary line.
        Text(bySource.joinToString(". "), style = T.caption, color = C.Dim)
    }
}

fun syncLabel(state: String?): String = when (state) {
    null -> "Not synced yet"
    "IDLE" -> "Synced"
    "SYNCING" -> "Syncing"
    "NO_PERMISSION" -> "Access needed"
    "HC_UNAVAILABLE" -> "Health Connect missing"
    "HC_EMPTY" -> "No shared readings"
    "ERROR" -> "Last sync failed"
    else -> "Unknown"
}

private fun syncTone(state: String?): Color = when (state) {
    "IDLE" -> C.Teal
    "SYNCING" -> C.Blue
    "ERROR", "NO_PERMISSION", "HC_UNAVAILABLE" -> C.Amber
    else -> C.Dim
}

/**
 * Page frame. The eyebrow line carries the context that used to fight the title for width
 * (sync state, baseline length, weekday), and the title keeps a single line.
 */
@Composable
private fun Page(
    title: String,
    eyebrow: String? = null,
    right: String? = null,
    rightTone: Color = C.Dim,
    // Passed in by a screen that has to land somewhere other than the top, which is how the live
    // heart rate card on Health reaches the device section on You.
    scroll: ScrollState = rememberScrollState(),
    body: @Composable ColumnScope.() -> Unit,
) {
    val progress = LocalScrollFraction.current
    // Published for the bottom scrim. The question the scrim answers is "is there content under the
    // floating bar", not "how far has this screen scrolled": a screen at rest with more to show has
    // content behind the bar already, and a scrolled screen always does. Only a screen whose content
    // fits the viewport has nothing there, and only then is the scrim left unpainted.
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.canScrollForward || scroll.value > 0 }
            .distinctUntilChanged()
            .collect { under -> progress.value = if (under) 1f else 0f }
    }
    // The header is pinned, not scrolled. It used to travel with the content, so the sync chip could
    // sit halfway down the screen over a card with no title beside it, which is exactly what it
    // looked like: a chip floating over the app. The title row now stays where it belongs and only
    // the body scrolls under it.
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.l, bottom = Space.s)) {
            // The title owns its line, and the context sits under it as one quiet line. The earlier
            // header stacked a tracked uppercase eyebrow above the title, so two things competed for
            // the first place the eye lands and neither won.
            // Bottom, not centre. Centred on a 32sp line box, the pill floated at the title's cap
            // height with clear air under it, which read as detached from the title and from the
            // line below. Its bottom edge now sits on the title's own line box, so the header reads
            // as one row at any font scale.
            // The title is measured first and the chip is capped at half the row, so a long chip
            // can no longer squeeze a title down to "He...". The title is the one thing in this row
            // that must always be readable.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    title, style = T.display.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif), color = C.Text, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                if (right != null) StatusPill(right, rightTone)
            }
            if (eyebrow != null) {
                Spacer(Modifier.height(Space.xs))
                Text(eyebrow, style = T.caption, color = C.Dim, maxLines = 1)
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            // A fresh counter per screen, so cards on this page number from zero, while the decision
            // to animate at all comes from whoever put the screen on display: a tab seen before is
            // complete on arrival.
            CompositionLocalProvider(LocalReveal provides RevealState(LocalReveal.current.animate)) {
                Column(Modifier.padding(horizontal = Space.l), verticalArrangement = Arrangement.spacedBy(Space.cardGap), content = body)
            }
            // Clear the floating capsule at the bottom of the scroll, whatever the system navigation
            // insets are: 112dp covers the capsule (64) plus its lift (12) plus a gap, and the nav
            // inset is added on top so a tall three-button nav bar cannot swallow the last card. The
            // bar floats over the content now, so this gap is the only thing keeping the last card
            // out from under it.
            Spacer(Modifier.height(112.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
        }
    }
}

private fun fmtSleep(m: Int?) = if (m == null) "—" else "${m / 60}h ${m % 60}m"

private fun fmtDay(iso: String): String = runCatching {
    java.time.LocalDate.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
}.getOrDefault(iso)

private fun fmtSteps(n: Int): String = "%,d".format(n)

private fun stateText(n: Night?): Pair<String, Color> = when {
    n == null -> "No data yet" to C.Dim
    !n.hasData -> "No resting HR last night" to C.Dim
    n.state == IllnessState.Learning -> "Learning your baseline" to C.Dim
    n.state == IllnessState.Normal -> "Normal" to C.Teal
    n.state == IllnessState.Recovering -> "Recovering" to C.Blue
    n.state == IllnessState.Watch -> "Watch" to C.Amber
    else -> "Alert" to C.Red
}

private fun nights(days: List<DailyMetrics>) = Illness.evaluate(days.reversed())

@Composable
fun TodayScreen(
    days: List<DailyMetrics>,
    sample: Boolean,
    status: SyncStatus?,
    missing: Set<String> = emptySet(),
    go: (Tab) -> Unit,
    onConnection: () -> Unit,
    onStrap: () -> Unit,
    onInfo: (String) -> Unit = {},
) {
    // A design variant, when one is selected, replaces this screen wholesale. The shipped screen is
    // variant zero and is what runs whenever the setting is absent, so nothing here changes for him
    // unless a variant has been chosen for a capture run.
    val variant = rememberTodayVariant()
    if (variant != TodayVariant.SHIPPED) {
        VariantToday(variant, days, status, missing, go, onInfo)
        return
    }
    val today = LocalDate.now()
    val t = days.firstOrNull { it.day == today.toString() }
    // Everything below is a pure function of the day list and the profile, and it was recomputed on
    // every recomposition: readiness, body age and the illness evaluation each walk the whole
    // history. Remembered per input, the screen redraws without recalculating three models while it
    // redraws, which is most of what "snappier" means on this page.
    val profile = LocalProfile.current
    val r = remember(days, profile) { ReadinessModel.compute(days, profile) }
    val age = remember(days, profile) { BodyAge.estimate(days, profile) }
    val night = remember(days) { nights(days).lastOrNull() }
    val (hText, hColor) = stateText(night)
    val weekday = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
    Page("Today", weekday, syncLabel(status?.state), syncTone(status?.state)) {
        val problem = when (status?.state) {
            "HC_UNAVAILABLE" -> "Health Connect is unavailable on this phone."
            "NO_PERMISSION" -> "Allow Aeon to read the health data you choose to share."
            "HC_EMPTY" -> "Sync your strap in Zepp, then refresh Health Connect in Aeon."
            "ERROR" -> "The last sync failed. Your saved readings are still available."
            else -> null
        }
        if (problem != null) {
            AeonCard(tint = C.Amber) {
                Label("Health Connect")
                Spacer(Modifier.height(Space.s))
                Text(problem, style = T.body, color = C.TextSoft)
                Spacer(Modifier.height(Space.m))
                GlassButton("Connection details", onConnection, primary = false)
            }
        }
        if (sample) {
            AeonCard(onClick = { go(Tab.You) }, tint = C.Teal) {
                Label("No data yet")
                Spacer(Modifier.height(Space.s))
                Text("Showing sample numbers. Tap to connect Health Connect so Zepp data shows up here.", style = T.body, color = C.TextSoft)
            }
        }
        DailyVitals(days, today, missing, onConnection, onInfo)
        LiveHrCard(onOpenStrap = onStrap, onBatteryInfo = { onInfo("battery") }, summary = true)
        val sc = (r as? Readiness.Scored)?.takeIf { t != null }
        val hasScores = t?.sleepMinutes != null || sc != null || t?.strain != null
        if (hasScores) {
            AeonCard(tint = C.Teal, hero = true) {
                Label("Daily scores")
                Spacer(Modifier.height(Space.l))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                    if (t?.sleepMinutes != null) Ring(
                        (t.sleepMinutes / profile.sleepNeedMin.coerceAtLeast(1).toFloat()).coerceAtMost(1f),
                        C.Teal, fmtSleep(t.sleepMinutes).replace(" ", ""), "Sleep",
                        Modifier.weight(1f, fill = false).width(108.dp), onClick = { go(Tab.Sleep) },
                        infoKey = "sleep", onInfo = onInfo,
                    )

                    if (sc != null) Ring(
                        sc.score / 100f, C.Teal,
                        "${sc.score}%", "Readiness",
                        Modifier.weight(1f, fill = false).width(108.dp), onClick = { go(Tab.Health) },
                        infoKey = "readiness", onInfo = onInfo,
                    )
                    if (t?.strain != null) Ring(
                        (t.strain / 21.0).toFloat(), C.Teal,
                        "%.1f".format(t.strain), "Strain",
                        Modifier.weight(1f, fill = false).width(108.dp), onClick = { go(Tab.Health) },
                        infoKey = "strain", onInfo = onInfo,
                    )
                }
            }
        } else {
            Disclosure("Daily scores", "Waiting for shared data") {
                AeonCard {
                    Row2("Sleep", NP, infoKey = "sleep", onInfo = onInfo)
                    Row2("Readiness", NP, infoKey = "readiness", onInfo = onInfo)
                    Row2("Strain", NP, infoKey = "strain", onInfo = onInfo)
                }
            }
        }
        MovementCard(days, today, onInfo)
        Disclosure("Recovery and trends", "Body age and health check") {
            val insight = remember(days, profile) { Insights.insightLine(days, profile) }
            if (t != null && insight != null) {
                AeonCard {
                    Label("Insight")
                    Spacer(Modifier.height(Space.s))
                    Text(insight, style = T.body, color = C.Text)
                }
            }
            AeonCard(onClick = { go(Tab.Age) }, tint = C.Teal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Body age (estimate)")
                    Spacer(Modifier.width(6.dp))
                    InfoDot("body_age", onInfo)
                }
                when (age) {
                    is BodyAge.Out.Ok -> {
                        Spacer(Modifier.height(Space.xs))
                        Row(verticalAlignment = Alignment.Bottom) {
                            AnimCount(age.r.years, T.metric, C.Text)
                            Spacer(Modifier.width(6.dp))
                            Text("yrs", style = T.body, color = C.Dim, modifier = Modifier.padding(bottom = 6.dp))
                        }
                        Text("Likely ${age.r.low} to ${age.r.high}" + if (age.r.early) ", early estimate" else "", style = T.caption, color = C.Dim)
                    }
                    is BodyAge.Out.Withheld -> {
                        Spacer(Modifier.height(Space.s))
                        // A dash, like every other value that is not there. How much history the estimate
                        // needs, and of what, is one tap away on the body age page.
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("\u2014", style = T.metric, color = C.Dim)
                            Spacer(Modifier.width(8.dp))
                            Text("yrs", style = T.body, color = C.Dim, modifier = Modifier.padding(bottom = 6.dp))
                        }
                    }
                }
            }
            AeonCard(onClick = { go(Tab.Health) }, tint = hColor) {
                Label("Health check")
                Spacer(Modifier.height(Space.s))
                Text(if (t == null) "Awaiting today’s readings" else hText, style = T.title, color = hColor)
                Spacer(Modifier.height(Space.xxs))
                Text("Signs of strain, not a diagnosis.", style = T.caption, color = C.Dim)
            }
        }
        Footer(sample)
    }
}

/**
 * Movement: steps as the one large figure, the last seven days as bars, and distance and energy as
 * lines under it. These were two cards, each with its own large number and its own footnote, which
 * made two figures of very different importance look equally important and cost a card boundary to
 * say so. One card, one headline figure, the rest on a line.
 */
@Composable
private fun MovementCard(days: List<DailyMetrics>, date: LocalDate, onInfo: (String) -> Unit) {
    var offset by rememberSaveable(date.toString()) { mutableStateOf(0) }
    var index by rememberSaveable(date.toString()) { mutableStateOf(6) }
    val history = remember(days, date, offset, index) { StepHistory(date, offset, index, days) }
    val selected = history.selected
    val t = history.record
    val km = t?.distanceM?.let { it / 1000.0 }
    val older = history.hasEarlier
    AeonCard(tint = C.Blue) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Movement")
            Spacer(Modifier.width(6.dp))
            if (selected == date) InfoDot("steps", onInfo)
            Spacer(Modifier.weight(1f))
            Text("Today", style = T.bodyStrong, color = if (selected != date) C.Teal else C.Dim,
                modifier = Modifier.clickable(enabled = selected != date) { offset = 0; index = 6 }.padding(Space.m))
        }
        Spacer(Modifier.height(Space.s))
        Text(t?.steps?.let { fmtSteps(it) } ?: "—", style = T.metric, color = C.Text)
        val whenLabel = if (selected == date) "Today" else fmtDay(selected.toString())
        Text(if (t?.steps == null) "$whenLabel · No steps shared" else "$whenLabel · Steps",
            style = T.bodyStrong, color = C.TextSoft)
        SourceNote("Steps" to t?.stepsSrc)
        Spacer(Modifier.height(Space.s))
        WeekChart(history.dates, history.counts, index, { index = it }, C.Blue, C.Bg, { fmtSteps(it.toInt()) + " steps" },
            unit = AxisUnit.Steps, ink = C.Text, secondary = C.TextSoft)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("‹ Earlier", style = T.label, color = if (older) C.Blue else C.Dim,
                modifier = Modifier.clickable(enabled = older) { offset++ }.padding(vertical = Space.l))
            Text("Later ›", style = T.label, color = if (offset > 0) C.Blue else C.Dim,
                modifier = Modifier.clickable(enabled = offset > 0) { offset-- }.padding(vertical = Space.l))
        }
        Disclosure("Activity details", "Distance and energy · $whenLabel") {
            SourceNote("Distance" to t?.distanceOrigin, "Active energy" to t?.activeKcalSrc, "Total energy" to t?.totalKcalSrc)
            Row2(
                "Distance",
                km?.let { "%.2f km".format(it) } ?: NP,
                if (km == null) C.Dim else C.Text,
                infoKey = if (selected == date) "distance" else null, onInfo = onInfo,
            )
            Hairline()
            Row2(
                "Active energy",
                t?.activeKcal?.let { "%.0f kcal".format(it) } ?: NP,
                if (t?.activeKcal == null) C.Dim else C.Text,
                infoKey = if (selected == date) "energy" else null, onInfo = onInfo,
            )
            Hairline()
            // Why a total can be missing, and where distance comes from, are both on their info sheets.
            Row2(
                "Total energy",
                t?.totalKcal?.let { "%.0f kcal".format(it) } ?: NP,
                if (t?.totalKcal == null) C.Dim else C.Text,
            )
        }
    }
}

@Composable
fun AgeScreen(days: List<DailyMetrics>, sample: Boolean, openSettings: () -> Unit = {}) {
    val profile = LocalProfile.current
    val age = remember(days, profile) { BodyAge.estimate(days, profile) }
    Page("Body age", days.firstOrNull()?.let { "Through " + fmtDay(it.day) } ?: "Awaiting shared history") {
        AgeJournal(days, age, openSettings)
        AeonCard(tint = C.Amber) {
            Label("Inside the estimate")
            Spacer(Modifier.height(Space.s))
            if (age is BodyAge.Out.Ok) {
                age.r.terms.forEachIndexed { i, term ->
                    if (i > 0) Hairline()
                    val txt = when {
                        kotlin.math.abs(term.years) < 0.25 -> "About typical"
                        term.years < 0 -> "Takes off %.1f yr".format(-term.years)
                        else -> "Adds %.1f yr".format(term.years)
                    }
                    Row2(term.name, txt, if (term.years <= 0) C.Teal else C.Amber, sub = term.detail)
                }
            }
            Spacer(Modifier.height(Space.m))
            Text(
                "Aeon estimates body age from your profile, median resting heart rate and average sleep duration. This model cannot measure biological aging or diagnose a condition.",
                style = T.caption, color = C.Dim,
            )
        }
        Footer(sample)
    }
}

/**
 * Heart rate zones. Aeon's own arithmetic on heart rate it already has, never presented as something
 * the strap reported: the strap has no zone setting at all, which is why custom zones set in Zepp
 * change nothing on the device and it keeps using 220 minus age.
 */
@Composable
private fun ZonesCard(hr: List<HrSample>, onInfo: (String) -> Unit) {
    val p = LocalProfile.current
    val maxHr = Zones.maxHr(p)
    val mins = Zones.minutes(hr, LocalDate.now().toString(), maxHr)
    AeonCard(tint = C.Teal) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Heart rate zones")
            Spacer(Modifier.width(6.dp))
            InfoDot("zones", onInfo)
        }
        Spacer(Modifier.height(Space.s))
        Text("Aeon's own calculation. The strap reports no zones.", style = T.caption, color = C.Dim)
        Spacer(Modifier.height(Space.m))
        Row2("Max heart rate", "%.0f bpm".format(maxHr), sub = "from " + Zones.maxHrSource(p))
        if (mins.all { it == 0 }) {
            // Five rows of "no minutes" is a wall of nothing. When there is no time in any band the
            // card says that once, and says what would put something in it.
            Spacer(Modifier.height(Space.s))
            Text(
                "No time in a zone yet today. A band fills once your heart rate passes 50% of your maximum, " +
                    "so a walk or a workout is what puts minutes here.",
                style = T.caption, color = C.Dim,
            )
        } else {
            Zones.bands.forEachIndexed { i, b ->
                Hairline()
                Row2(
                    "${b.first}  ${b.second} to ${b.third - 1}%",
                    if (mins[i] > 0) "${mins[i]} min" else "none",
                    if (mins[i] > 0) C.Text else C.Dim,
                )
            }
        }
        Spacer(Modifier.height(Space.s))
        Text(
            "Minutes today in each band, counted from one-minute heart rate. The bands are a share of your " +
                "maximum heart rate, so they move if you change it, and none of this is measured by the strap.",
            style = T.caption, color = C.Dim,
        )
    }
}

@Composable
fun HealthScreen(
    days: List<DailyMetrics>,
    sample: Boolean,
    sessions: List<ExerciseSession> = emptyList(),
    hr: List<HrSample> = emptyList(),
    missing: Set<String> = emptySet(),
    /** False when this Health Connect has no skin temperature support at all, which is a device state. */
    skinTempAvailable: Boolean = true,
    onInfo: (String) -> Unit = {},
    /** Opens the strap's own screen, where its controls live now that they are not inside Health check. */
    onStrap: () -> Unit = {},
    onAccess: () -> Unit = {},
) {
    val n = remember(days) { nights(days).lastOrNull() }
    val (title, color) = stateText(n)
    val t = days.firstOrNull()
    Page("Health", "Personal trends · " + fmtDay(LocalDate.now().toString())) {
        HealthJournal(days, onInfo, onAccess)
        LiveHrCard(onOpenStrap = onStrap)
        if (n != null && n.flags.isNotEmpty()) {
            AeonCard(tint = color) {
                Label("Overnight signals · " + fmtDay(n.day))
                n.flags.forEach { Text(it, style = T.body, color = C.TextSoft) }
            }
        }
        Disclosure("Overnight history", listOfNotNull(t?.let { fmtDay(it.day) }, title).joinToString(" · ")) {
            AeonCard(tint = color, hero = true) {
                Text(title, style = T.title, color = color)
                val flags = n?.flags.orEmpty()
                // The body line has to agree with the title above it. "No data yet" next to "All signals
                // within your range" is reassurance the app has not earned.
                val body = when {
                    n == null -> "Waiting on resting HR and sleep from Health Connect before this can say anything."
                    !n.hasData -> "No resting HR last night, so there is nothing to compare it against."
                    flags.isNotEmpty() -> null
                    n.state == IllnessState.Learning -> "Needs 14 nights of resting HR before it can warn."
                    else -> "No overnight flags in the recorded signals."
                }
                if (flags.isEmpty()) {
                    Spacer(Modifier.height(Space.xs))
                    if (body != null) Text(body, style = T.body, color = C.Dim)
                } else {
                    Spacer(Modifier.height(Space.s))
                    flags.forEach { Text(it, style = T.body, color = color) }
                }
                Spacer(Modifier.height(Space.m))
                Hairline()
                Spacer(Modifier.height(Space.xs))
                Row2("Resting HR", t?.restingHr?.let { "$it bpm" } ?: absent(missing, "restingheartrate"), sub = Origins.marker(t?.restingHrSrc), infoKey = "rhr", onInfo = onInfo)
                Hairline()
                Row2("HRV", t?.hrvMs?.let { "%.0f ms".format(it) } ?: absent(missing, "heartratevariability"), sub = Origins.marker(t?.hrvSrc), infoKey = "hrv", onInfo = onInfo)
                Hairline()
                // Three ways for this row to have no number, and they are not the same thing: the
                // permission is missing, this Health Connect cannot serve the type at all, or the strap
                // simply wrote none. Each says which it is.
                val skinMissing = missing.any { it.replace("_", "") == "skintemperature" }
                Row2(
                    "Skin temp",
                    t?.skinTempDeltaC?.let { "%+.1f °C".format(it) }
                        ?: when {
                            skinMissing -> absent(missing, "skintemperature")
                            !skinTempAvailable -> "not available"
                            else -> absent(missing, "skintemperature")
                        },
                    sub = when {
                        skinMissing || t?.skinTempDeltaC != null -> Origins.marker(t?.skinTempSrc)
                        !skinTempAvailable -> "this Health Connect has no skin temperature"
                        else -> null
                    },
                    infoKey = "skin_temp",
                    onInfo = onInfo,
                )
                Hairline()
                Row2("Breathing", t?.respRate?.let { "%.1f/min".format(it) } ?: absent(missing, "respiratoryrate"), sub = Origins.marker(t?.respSrc), infoKey = "breathing", onInfo = onInfo)
                Insights.rhrTrendBpm(days)?.let {
                    Hairline()
                    Row2("RHR trend", "%+.1f bpm".format(it), sub = "7 days against the 3 weeks before")
                }
                Insights.balance(days, LocalProfile.current)?.let {
                    Hairline()
                    Row2(
                        "Recovery vs strain",
                        when (it) {
                            Insights.Balance.PushingOnLowRecovery -> "pushing"
                            Insights.Balance.RoomToPush -> "room to push"
                            else -> "balanced"
                        },
                    )
                }
            }
        }
        Disclosure("Activity history", "Heart rate, zones and workouts") {
            ZonesCard(hr, onInfo)
            AeonCard(tint = C.Teal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Heart rate")
                    Spacer(Modifier.width(6.dp))
                    InfoDot("heart_rate", onInfo)
                }
                Spacer(Modifier.height(Space.xs))
                val todayHr = hr.filter { it.day == LocalDate.now().toString() }.sortedBy { it.minute }
                if (todayHr.isEmpty()) {
                    Text(
                        "No heart rate samples today. Zepp writes them to Health Connect while the strap is worn.",
                        style = T.body, color = C.Dim,
                    )
                } else {
                    val avg = todayHr.map { it.bpm }.average().roundToInt()
                    val lo = todayHr.minOf { it.bpm }.roundToInt()
                    val hi = todayHr.maxOf { it.bpm }.roundToInt()
                    Text("$avg bpm average", style = T.title, color = C.Text)
                    Text("$lo to $hi bpm across ${todayHr.size} minutes", style = T.caption, color = C.Dim)
                    Spacer(Modifier.height(Space.m))
                    HrChart(todayHr)
                    Spacer(Modifier.height(Space.s))
                    Text("Each point is one minute of heart rate.", style = T.caption, color = C.Dim)
                    SourceNote("Heart rate" to todayHr.firstOrNull()?.origin)
                }
            }
            AeonCard(tint = C.Teal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Workouts")
                    Spacer(Modifier.width(6.dp))
                    InfoDot("workout", onInfo)
                }
                Spacer(Modifier.height(Space.xxs))
                if (sessions.isEmpty()) {
                    Text("No workout sessions shared yet.", style = T.body, color = C.Dim)
                } else {
                    sessions.take(5).forEachIndexed { i, s ->
                        if (i > 0) Hairline()
                        Row2(
                            workoutName(s.typeId),
                            workoutDuration(s.endMs - s.startMs),
                            sub = listOfNotNull(workoutDay(s.startMs), Origins.marker(s.origin)).joinToString(" · "),
                        )
                    }
                    if (sessions.size > 5) {
                        Spacer(Modifier.height(Space.s))
                        Text("Showing the last 5 of ${sessions.size}.", style = T.caption, color = C.Dim)
                    }
                }
                Spacer(Modifier.height(Space.s))
                Text(
                    "Workouts come from Health Connect, so only the sessions Zepp writes there appear. " +
                        "A workout Zepp keeps to itself is not shown, and is not counted as none.",
                    style = T.caption, color = C.Dim,
                )
            }
        }
        Text(
            "Readings depend on what your apps share and the permissions you give Aeon.",
            style = T.caption, color = C.Dim, modifier = Modifier.padding(horizontal = 4.dp),
        )
        // No generic footer here: the line above already says what comes from Health Connect and
        // what a gap means. Two footnotes saying the same thing read as unfinished.
        if (sample) Footer(true)
    }
}

@Composable
fun SleepScreen(days: List<DailyMetrics>, sample: Boolean, spo2: List<Spo2Sample> = emptyList(), onInfo: (String) -> Unit = {}) {
    // A design variant replaces this screen wholesale, the same way it does for Today, so a set of
    // frames can show whether a direction holds together on a second screen. The shipped screen is
    // what runs whenever the setting is absent.
    val variant = rememberTodayVariant()
    if (variant != TodayVariant.SHIPPED) {
        VariantSleep(variant, days, {}) { onInfo(it) }
        return
    }
    val today = LocalDate.now()
    val dates = remember(today) { calendarWeek(today).reversed() }
    val records = remember(days) { days.associateBy { it.day } }
    val week = dates.mapNotNull { records[it.toString()] }
    val need = LocalProfile.current.sleepNeedMin
    val debt = Scores.sleepDebtMinutes(week, need)
    val consistency = Insights.sleepConsistency(days)
    var picked by rememberSaveable(today.toString()) { mutableStateOf<String?>(null) }
    val selected = picked ?: week.firstOrNull { it.sleepMinutes != null }?.day ?: today.toString()
    val d = records[selected]
    Page("Sleep", "Past 7 nights") {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(NightPaper)) {
            JournalCover(app.helio.R.drawable.journal_night, NightPaper) {
                Text("Time asleep", style = T.headline, color = PaperInk)
                Spacer(Modifier.height(Space.xs))
                ReviewNumber(fmtSleep(d?.sleepMinutes))
                val source = Origins.marker(d?.sleepSrc)
                Text(source ?: if (d?.sleepMinutes == null) "No shared session" else "Health Connect",
                    style = T.caption, color = PaperSecondary)
            }
            val chronological = dates.reversed()
            val durations = chronological.map { records[it.toString()]?.sleepMinutes?.toDouble() }
            Column(Modifier.fillMaxWidth().padding(Space.l)) {
                Text(fmtDay(selected), style = T.bodyStrong, color = PaperInk)
                Spacer(Modifier.height(Space.m))
                WeekChart(chronological, durations, chronological.indexOf(LocalDate.parse(selected)),
                    { picked = chronological[it].toString() }, NightInk, NightPaper, { fmtSleep(it.toInt()) }, unit = AxisUnit.Sleep)
                Spacer(Modifier.height(Space.m))
                val bed = d?.bedMinute
                val wake = d?.wakeMinute
                val formatTime = android.text.format.DateFormat.getTimeFormat(androidx.compose.ui.platform.LocalContext.current)
                fun clock(minute: Int): String {
                    val time = LocalDate.parse(selected).atStartOfDay().plusMinutes(Math.floorMod(minute, 1440).toLong())
                    return formatTime.format(Date.from(time.atZone(ZoneId.systemDefault()).toInstant()))
                }
                Text(if (bed != null && wake != null) "Bed ${clock(bed)}  ·  Wake ${clock(wake)}"
                    else "${durations.count { it != null }} of 7 nights recorded", style = T.caption, color = PaperSecondary)
            }
        }
        if (week.any { it.sleepMinutes != null }) {
            VitalPractice("hrv", today, records[today.toString()]?.sleepMinutes?.let { need - it })
        }
        AeonCard(tint = C.Amber, hero = true) {
            Label("Sleep debt")
            Spacer(Modifier.height(Space.s))
            Text(debt?.let { fmtSleep(it) } ?: "—", style = T.title, color = C.Text)
            Spacer(Modifier.height(Space.xxs))
            Text(
                "Based on ${week.count { it.sleepMinutes != null }} of 7 nights. Your sleep goal is ${fmtSleep(need)}.",
                style = T.caption, color = C.Dim,
            )
        }
        AeonCard(tint = C.Teal) {
            Label("Consistency")
            Spacer(Modifier.height(Space.s))
            if (consistency == null) {
                Text("Needs 5 nights of sleep before it can compare bed and wake times.", style = T.body, color = C.Dim)
            } else {
                Row2("Bed time drift", "±${consistency.bedDriftMin} min", if (consistency.good) C.Text else C.Amber)
                Hairline()
                Row2("Wake time drift", "±${consistency.wakeDriftMin} min", if (consistency.good) C.Text else C.Amber)
            }
        }
        Disclosure("Night details", "Sleep stages and morning oxygen · " + fmtDay(selected)) {
            AeonCard(tint = C.Blue) {
                Label("Sleep stages")
                Spacer(Modifier.height(Space.s))
                val deep = d?.deepMin
                val light = d?.lightMin
                val rem = d?.remMin
                val awake = d?.awakeMin
                if (deep == null && light == null && rem == null && awake == null) {
                    Text(
                        "Health Connect has no stage breakdown for this night.",
                        style = T.body, color = C.Dim,
                    )
                } else {
                    Text(d?.let { fmtDay(it.day) } ?: "", style = T.caption, color = C.Dim)
                    Spacer(Modifier.height(Space.s))
                    StageBar(deep ?: 0, light ?: 0, rem ?: 0, awake ?: 0)
                    SourceNote("Stages" to d?.sleepSrc)
                    Spacer(Modifier.height(Space.m))
                    Row2("Deep", fmtSleep(deep), sub = pctOf(deep, deep, light, rem))
                    Hairline()
                    Row2("REM", fmtSleep(rem), sub = pctOf(rem, deep, light, rem))
                    Hairline()
                    Row2("Light", fmtSleep(light), sub = pctOf(light, deep, light, rem))
                    if (awake != null) {
                        Hairline()
                        Row2("Awake", fmtSleep(awake))
                    }
                }
            }
            AeonCard(tint = C.Teal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Morning oxygen")
                    Spacer(Modifier.width(6.dp))
                    if (selected == today.toString()) InfoDot("spo2", onInfo)
                }
                Spacer(Modifier.height(Space.xs))
                val night = spo2.filter { it.day == selected && it.minute < 12 * 60 }
                    .sortedBy { it.minute }
                if (night.isEmpty()) {
                    Text(
                        "No readings saved between midnight and noon on ${fmtDay(selected)}.",
                        style = T.body, color = C.Dim,
                    )
                } else {
                    val lo = night.minOf { it.pct }
                    val hi = night.maxOf { it.pct }
                    Text("${"%.0f".format(lo)} to ${"%.0f".format(hi)} %", style = T.title, color = C.Text)
                    Text("${night.size} ${if (night.size == 1) "reading" else "readings"} between midnight and noon", style = T.caption, color = C.Dim)
                    SourceNote("Oxygen" to night.firstOrNull()?.origin)
                    Spacer(Modifier.height(Space.m))
                    TrendLine(night.map { it.minute / 720f to it.pct }, C.Teal, unit = AxisUnit.Percent)
                    Spacer(Modifier.height(Space.s))
                    Text("Oxygen is shown, not scored. Not a medical device.", style = T.caption, color = C.Dim)
                }
            }
        }
        Footer(sample)
    }
}

@Composable
fun YouScreen(
    status: SyncStatus?,
    hasPermission: Boolean,
    /** Permissions Aeon asked for that this phone has not granted, as short names. */
    missing: Set<String>,
    onGrant: () -> Unit,
    onSync: () -> Unit,
    onSettings: () -> Unit,
    onOpenHc: () -> Unit,
    message: String?,
    sample: Boolean,
    /** Bumped by another screen that wants the device section on show. */
    deviceFocus: Int = 0,
    hcOpen: Boolean,
    setHcOpen: (Boolean) -> Unit,
) {
    val view = LocalView.current
    val scroll = rememberScrollState()
    var controlsY by remember { mutableStateOf(0f) }
    var consumedFocus by rememberSaveable { mutableStateOf(0) }
    // The one line the collapsed row shows: what access looks like, and how fresh the data is.
    val hcSummary = buildString {
        append(
            when {
                hasPermission && missing.isEmpty() -> "Granted"
                hasPermission -> "Partial, ${missing.size} not allowed"
                else -> "Access needed"
            }
        )
        append(" \u00b7 ")
        append(syncLabel(status?.state))
    }
    val motion = LocalMotion.current
    LaunchedEffect(deviceFocus, controlsY) {
        if (deviceFocus > 0 && deviceFocus != consumedFocus && controlsY > 0f) {
            if (motion) scroll.animateScrollTo(controlsY.toInt()) else scroll.scrollTo(controlsY.toInt())
            consumedFocus = deviceFocus
        }
    }
    Page("You", "Practices and connections", syncLabel(status?.state), syncTone(status?.state), scroll = scroll) {
        PracticeJournal()
        DeviceHero(status, Modifier.onGloballyPositioned { c ->
            controlsY = c.positionInParent().y
        })
        AeonCard(onClick = { setHcOpen(true) }, tint = C.Teal) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Health Connect", style = T.headline, color = C.Text)
                    Spacer(Modifier.height(Space.xxs))
                    Text(hcSummary, style = T.caption, color = C.Dim, maxLines = 2)
                }
                Spacer(Modifier.width(12.dp))
                Text("Open", style = T.bodyStrong, color = C.Teal)
            }
        }
        Disclosure("Strap controls", "Bluetooth, connection details and Zepp") {
            DeviceControls(status)
        }
        AeonCard(onClick = onSettings, tint = C.Teal) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Settings and error log", style = T.headline, color = C.Text)
                    Spacer(Modifier.height(Space.xxs))
                    Text("Profile, sleep need, local log", style = T.caption, color = C.Dim)
                }
                Spacer(Modifier.width(12.dp))
                Text("Open", style = T.bodyStrong, color = C.Teal)
            }
        }
        Footer(sample)
    }
    if (hcOpen) {
        Dialog(
            onDismissRequest = { setHcOpen(false) },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(C.Bg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Space.gutter, vertical = Space.l),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Health Connect", style = T.display.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif), color = C.Text, maxLines = 1, modifier = Modifier.weight(1f))
                    Text("Close", style = T.bodyStrong, color = C.Teal, modifier = Modifier.clickable { setHcOpen(false) })
                }
                Spacer(Modifier.height(Space.l))
                Text(
                    "Aeon reads the records Zepp and your other apps share with Health Connect. You choose which types Aeon can read.",
                    style = T.body, color = C.TextSoft,
                )
                Spacer(Modifier.height(Space.l))
                val full = hasPermission && missing.isEmpty()
                val partial = hasPermission && missing.isNotEmpty()
                Hairline()
                Row2(
                    "Permissions",
                    when {
                        full -> "Granted"
                        partial -> "Partial"
                        else -> "Needed"
                    },
                    if (full) C.Teal else C.Amber,
                )
                if (partial) {
                    Spacer(Modifier.height(Space.s))
                    Text(
                        "Access is off for ${missing.sorted().joinToString(", ") { prettyPermission(it) }}.",
                        style = T.caption, color = C.TextSoft,
                    )
                }
                Hairline()
                Row2("Sync", syncLabel(status?.state), syncTone(status?.state))
                status?.lastGoodSyncMs?.let {
                    Hairline()
                    Row2("Last good sync", SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(it)))
                }
                status?.lastError?.let {
                    Spacer(Modifier.height(Space.s))
                    Text(it, style = T.caption, color = C.Red)
                }
                if (message != null) {
                    Spacer(Modifier.height(Space.m))
                    Text(message, style = T.caption, color = C.Amber)
                }
                Spacer(Modifier.height(Space.l))
                val label = when {
                    status?.state == "HC_UNAVAILABLE" -> "Check availability"
                    !hasPermission -> "Choose permissions"
                    else -> "Sync now"
                }
                val primary: () -> Unit = {
                    view.hapticConfirm()
                    if (hasPermission) onSync() else onGrant()
                }
                GlassButton(label, primary, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                if (partial) {
                    GlassButton("Review permissions", onGrant, Modifier.fillMaxWidth(), primary = false)
                    Spacer(Modifier.height(Space.s))
                }
                GlassButton("Health Connect settings", onOpenHc, Modifier.fillMaxWidth(), primary = false)
            }
        }
    }
}

@Composable
private fun Footer(sample: Boolean) {
    // Nothing at all when the data is real. This line explained that a missing value meant Zepp had
    // not provided it, which was noise under a card of numbers and not always true either: a missing
    // value can be a permission this phone never gave. The metric's own page says which it is.
    if (!sample) return
    Text(
        "Sample data. Nothing verified from Helio yet.",
        style = T.caption,
        color = C.Dim,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/**
 * Health Connect exercise type to a short name. The constants are used rather than their integer
 * values so a wrong number cannot silently relabel a workout, and anything unmapped says "Workout"
 * instead of guessing.
 */
private fun workoutName(typeId: Int): String = when (typeId) {
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Run"
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
    ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Ride"
    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
    ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Strength"
    ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "Calisthenics"
    ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
    ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"
    ExerciseSessionRecord.EXERCISE_TYPE_ROWING,
    ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Row"
    ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING,
    ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE -> "Stairs"
    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Swim"
    ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
    ExerciseSessionRecord.EXERCISE_TYPE_PILATES -> "Pilates"
    ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING -> "Stretch"
    ExerciseSessionRecord.EXERCISE_TYPE_EXERCISE_CLASS -> "Class"
    ExerciseSessionRecord.EXERCISE_TYPE_BOXING -> "Boxing"
    ExerciseSessionRecord.EXERCISE_TYPE_MARTIAL_ARTS -> "Martial arts"
    ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "Dance"
    ExerciseSessionRecord.EXERCISE_TYPE_ROCK_CLIMBING -> "Climb"
    ExerciseSessionRecord.EXERCISE_TYPE_CRICKET -> "Cricket"
    ExerciseSessionRecord.EXERCISE_TYPE_FOOTBALL_AMERICAN -> "Football"
    ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "Soccer"
    ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL -> "Basketball"
    ExerciseSessionRecord.EXERCISE_TYPE_TENNIS -> "Tennis"
    ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON -> "Badminton"
    ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS -> "Table tennis"
    ExerciseSessionRecord.EXERCISE_TYPE_SQUASH -> "Squash"
    ExerciseSessionRecord.EXERCISE_TYPE_GOLF -> "Golf"
    ExerciseSessionRecord.EXERCISE_TYPE_SKIING -> "Ski"
    ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING -> "Snowboard"
    ExerciseSessionRecord.EXERCISE_TYPE_SKATING,
    ExerciseSessionRecord.EXERCISE_TYPE_ICE_SKATING -> "Skate"
    else -> "Workout"
}

private fun workoutDuration(ms: Long): String {
    val min = (ms / 60_000L).coerceAtLeast(0L)
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
}

private fun workoutDay(startMs: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
}

/** Stacked bar of last night's stages. Segments with no minutes are left out rather than shown as zero width. */
@Composable
private fun StageBar(deep: Int, light: Int, rem: Int, awake: Int) {
    val parts = listOf(
        Triple(deep, C.Blue, "deep"),
        Triple(rem, StageRem, "rem"),
        Triple(light, C.Teal, "light"),
        Triple(awake, C.Dim, "awake"),
    ).filter { it.first > 0 }
    val total = parts.sumOf { it.first }
    if (total == 0) return
    // The one stagger in the app that explains the data rather than decorating it: the segments
    // arrive in the order they are read, each 30ms after the one before.
    val motion = LocalMotion.current
    val grow = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        if (!motion) { grow.snapTo(1f) } else { grow.snapTo(0f); grow.animateTo(1f, tween(320, easing = Ease.out)) }
    }
    Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEachIndexed { i, (min, color, _) ->
            val start = i * 0.08f
            val f = ((grow.value - start) / (1f - start)).coerceIn(0f, 1f)
            Box(
                Modifier.weight((min.toFloat() * f).coerceAtLeast(0.0001f)).fillMaxHeight()
                    .graphicsLayer { alpha = if (f > 0f) 1f else 0f }
                    .clip(RoundedCornerShape(5.dp)).background(color)
            )
        }
    }
}

private val StageRem = Color(0xFF8A6BFF)

/** Share of the night in one stage, or null when there is nothing to divide by. */
private fun pctOf(part: Int?, vararg others: Int?): String? {
    if (others.any { it == null }) return null
    val total = others.sumOf { (it ?: 0).toLong() }
    if (part == null || total <= 0L) return null
    return "${part * 100 / total}% of sleep"
}

/**
 * A trend line over a fixed horizontal span. x is a fraction of the span (a minute of the day, or of
 * the night) so a gap in the data reads as a gap rather than being closed up. Values are scaled to
 * their own range, which is why the card always prints the range as text beside the line.
 */
@Composable
private fun TrendLine(
    points: List<Pair<Float, Double>>, color: Color, modifier: Modifier = Modifier,
    unit: AxisUnit = AxisUnit.Number,
) {
    val axis = remember(points, unit) { chartAxis(points.map { it.second }, unit) } ?: return
    // Charts are seen a few times a day, so they earn an entrance, once: the line draws itself in
    // over 400ms. It is not re-run when the screen is revisited, because the composable is new only
    // when the screen is.
    val motion = LocalMotion.current
    val enter = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        if (!motion) { enter.snapTo(1f) } else { enter.snapTo(0f); enter.animateTo(1f, tween(400, easing = Ease.out)) }
    }
    ChartFrame(axis, C.TextSoft, modifier) { inset ->
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            val edge = inset.toPx()
            val pts = points.map { (x, v) ->
                Offset(size.width * x.coerceIn(0f, 1f), edge + (size.height - 2 * edge) * (1f - axis.fraction(v)))
            }
            if (pts.size == 1) { drawCircle(color, radius = stroke, center = pts.first()); return@Canvas }
            val p = enter.value
            if (p <= 0f) return@Canvas
            val reach = size.width * p
            val drawn = pts.takeWhile { it.x <= reach }
            if (drawn.isEmpty()) return@Canvas
            val path = Path().apply {
                moveTo(drawn.first().x, drawn.first().y)
                for (i in 1 until drawn.size) lineTo(drawn[i].x, drawn[i].y)
                // The partial segment at the drawing edge, so the line grows smoothly rather than in
                // point-sized jumps.
                if (drawn.size < pts.size) {
                    val a = drawn.last(); val b = pts[drawn.size]
                    val t = if (b.x > a.x) ((reach - a.x) / (b.x - a.x)).coerceIn(0f, 1f) else 0f
                    lineTo(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                }
            }
            drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A day of heart rate across the full 24 hours. */
@Composable
private fun HrChart(samples: List<HrSample>, modifier: Modifier = Modifier) =
    TrendLine(samples.map { it.minute / 1440f to it.bpm }, C.Teal, modifier)

/**
 * When the reading was taken. The time alone when it was today: the row already says it is the
 * battery, and "read today at" said the same thing twice. A reading from another day keeps a short
 * day marker, because a bare time on a reading from three days ago would claim it is current.
 */
internal fun batteryWhen(atMs: Long): String {
    val now = java.util.Calendar.getInstance()
    val then = java.util.Calendar.getInstance().apply { timeInMillis = atMs }
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(atMs))
    val sameDay = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
        now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
    if (sameDay) return hm
    val y = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
    val wasYesterday = y.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
        y.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
    if (wasYesterday) return "yesterday $hm"
    return SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(atMs)) + " $hm"
}

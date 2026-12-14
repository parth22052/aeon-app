package app.helio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.helio.data.DailyMetrics
import app.helio.data.StepCheck
import app.helio.data.ZEPP_PACKAGE
import app.helio.data.checkSteps
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.text.NumberFormat

@Composable
internal fun StepDiagnosticsCard(days: List<DailyMetrics>) {
    val journal = LocalJournal.current?.dates ?: return
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(journal.selected.toString()) }
    val date = LocalDate.parse(selected).coerceIn(journal.earliest, journal.today)
    val saved = days.firstOrNull { it.day == date.toString() }
    val duration = if (LocalMotion.current) 210 else 0
    AeonCard(tint = C.Teal) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Step diagnostics", style = T.headline, color = C.Text, modifier = Modifier.weight(1f))
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Close" else "Compare", style = T.bodyStrong, color = C.Teal)
            }
        }
        Text("Compare the steps shared with Health Connect against the number in Movement.",
            style = T.caption, color = C.TextSoft)
        AnimatedVisibility(expanded, enter = expandVertically(tween(duration)), exit = shrinkVertically(tween(duration))) {
            Column {
                Spacer(Modifier.height(Space.m))
                Row(Modifier.fillMaxWidth().glass(), verticalAlignment = Alignment.CenterVertically) {
                    DirectionButton(false, "Previous day", date > journal.earliest) {
                        selected = date.minusDays(1).toString()
                    }
                    Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), style = T.bodyStrong,
                        color = C.Text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    DirectionButton(true, "Next day", date < journal.today) {
                        selected = date.plusDays(1).toString()
                    }
                }
                var retry by remember { mutableIntStateOf(0) }
                val context = LocalContext.current.applicationContext
                // Changing the date cancels the old read and clears its values immediately.
                key(date, saved?.stepsSrc, saved?.steps, retry) {
                    val check by produceState<StepCheck?>(null) {
                        value = checkSteps(context, date, saved?.stepsSrc)
                    }
                    StepComparison(date, saved, check)
                    Spacer(Modifier.height(Space.m))
                    GlassButton("Check again", { retry++ }, Modifier.fillMaxWidth(),
                        primary = false, enabled = check != null)
                }
            }
        }
    }
}

@Composable
internal fun StepComparison(date: LocalDate, saved: DailyMetrics?, check: StepCheck?) {
    val numbers = NumberFormat.getIntegerInstance()
    val result = check as? StepCheck.Result
    val source = result?.source
    val raw = result?.raw
    val total = result?.total
    val delta = result?.difference(saved?.steps, saved?.stepsSrc)
    val explanation = when {
        check == null -> "Reading Health Connect…"
        check == StepCheck.NoAccess -> "Allow Aeon to read Steps in Health Connect, then check again."
        check == StepCheck.Unavailable -> "Health Connect is unavailable on this phone."
        check == StepCheck.Failed -> "Couldn’t read all step records. Try again in a moment."
        source == null -> "No records for this day. Sync the strap in Zepp, then check again."
        result.aggregateFailed -> "Health Connect couldn’t calculate a total. Aeon can use the raw sum when that happens."
        raw == null && total == null -> "No records were returned for this source. Older history may be unavailable."
        saved?.steps == null -> "Aeon has no saved count for this day. Pull down in Today to sync."
        saved.stepsSrc != source -> "The sources differ or the saved source is unknown. These totals aren’t directly comparable."
        total == null -> "Health Connect returned no total. Aeon uses the raw sum as a fallback."
        delta != null && delta != 0L -> "Aeon shows " + numbers.format(kotlin.math.abs(delta)) +
            (if (delta > 0) " fewer" else " more") + " steps than Health Connect. Pull down in Today to sync."
        raw != null && raw.count != total -> "Aeon matches Health Connect. Its daily total differs from the raw sum by " +
            numbers.format(kotlin.math.abs(raw.count - total)) + " steps."
        raw == null -> "Aeon matches Health Connect. Individual records were unavailable."
        else -> "All three counts match."
    }
    Spacer(Modifier.height(Space.m))
    Text(explanation, color = if (delta == 0L) C.Teal else C.TextSoft, style = T.body,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Spacer(Modifier.height(Space.s))
    if (result != null && source != null) {
        Row2(if (source == ZEPP_PACKAGE) "Zepp export" else "Raw export",
            raw?.let { numbers.format(it.count) } ?: "—",
            sub = raw?.let { if (it.records == 1) "1 record" else "${it.records} records" })
        Hairline()
        Row2("Health Connect", total?.let { numbers.format(it) } ?: "—", sub = "Daily total")
        Hairline()
    }
    Row2("Aeon", saved?.steps?.let { numbers.format(it) } ?: "—", sub = "Saved in Movement")
    if (raw != null) {
        val time = raw.lastEnd.atZone(ZoneId.systemDefault())
        val pattern = if (time.toLocalDate() == date) "HH:mm:ss" else "d MMM HH:mm"
        Hairline()
        Row2("Last record ended", time.format(DateTimeFormatter.ofPattern(pattern)))
    }
    if (source != null) {
        Text("Health Connect source · $source", style = T.caption, color = C.TextSoft)
    }
    if (saved?.stepsSrc != null && saved.stepsSrc != source) {
        Text("Aeon source · ${saved.stepsSrc}", style = T.caption, color = C.TextSoft)
    }
    if (raw != null) {
        Spacer(Modifier.height(Space.s))
        Text("The time marks the end of a recording interval. " +
            (if (raw.crossesMidnight) "The raw sum estimates the share of steps on each side of midnight. " else "") +
            (if (source == ZEPP_PACKAGE) "Zepp’s in-app total is private. Only its shared records appear here."
             else "The raw sum uses only the listed Health Connect source."),
            style = T.caption, color = C.Dim)
    }
}

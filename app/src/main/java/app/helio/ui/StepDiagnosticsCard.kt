package app.helio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.helio.data.RecordCoverage
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import app.helio.data.MovementCheck
import app.helio.data.MovementMetric
import app.helio.data.millimetres
import app.helio.data.parseZeppValue
import app.helio.data.displayedUnits
import app.helio.data.ZEPP_PACKAGE
import app.helio.data.checkMovement
import java.time.LocalDate
import java.time.LocalTime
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
            Text("Movement diagnostics", style = T.headline, color = C.Text, modifier = Modifier.weight(1f))
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Close" else "Compare", style = T.bodyStrong, color = C.Teal)
            }
        }
        Text("Enter the number shown in Zepp for the selected day to compare it with the records shared through Health Connect.",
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
                var metric by rememberSaveable { mutableStateOf(MovementMetric.Steps) }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    MovementMetric.entries.forEach { option ->
                        FilterChip(metric == option, { metric = option }, { Text(option.name) })
                    }
                }
                val distance = metric == MovementMetric.Distance
                val origin = if (distance) saved?.distanceOrigin else saved?.stepsSrc
                val amount = if (distance) saved?.distanceM?.millimetres() else saved?.steps?.toLong()
                var retry by remember { mutableIntStateOf(0) }
                var paused by remember { mutableStateOf(false) }
                LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { paused = true }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    if (paused) retry++
                    paused = false
                }
                val context = LocalContext.current.applicationContext
                var stepsInput by remember(date) { mutableStateOf("") }
                var kmInput by remember(date) { mutableStateOf("") }
                val input = if (distance) kmInput else stepsInput
                val reference = parseZeppValue(input, metric)
                OutlinedTextField(
                    value = input, onValueChange = {
                        if (it.length <= 12) {
                            if (distance) kmInput = it else stepsInput = it
                        }
                    },
                    label = { Text(if (distance) "Zepp distance (km)" else "Zepp steps") },
                    keyboardOptions = KeyboardOptions(keyboardType = if (distance) KeyboardType.Decimal else KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(), singleLine = true, isError = input.isNotBlank() && reference == null,
                )
                if (input.isNotBlank() && reference == null) {
                    Text(if (distance) "Enter kilometres, for example 4.93." else "Use whole steps without commas.",
                        style = T.caption, color = C.Amber)
                }
                // Discard stale reads when changing days or metrics, including on return from Zepp.
                key(date, metric, origin, amount, retry) {
                    val snapshot by produceState<Pair<MovementCheck, LocalTime>?>(null) {
                        value = checkMovement(context, date, metric, origin) to LocalTime.now()
                    }
                    val check = snapshot?.first
                    MovementComparison(date, metric, amount, origin, reference, check)
                    Spacer(Modifier.height(Space.m))
                    snapshot?.second?.let { time ->
                        Text("Checked at " + time.format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                            style = T.caption, color = C.Dim)
                        Spacer(Modifier.height(Space.s))
                    }
                    GlassButton(if (check == null) "Checking…" else "Check again", { retry++ }, Modifier.fillMaxWidth(),
                        primary = false, enabled = check != null)
                }
            }
        }
    }
}

@Composable
internal fun MovementComparison(
    date: LocalDate, metric: MovementMetric, amount: Long?, origin: String?, reference: Long?, check: MovementCheck?,
) {
    val numbers = NumberFormat.getIntegerInstance()
    val distance = metric == MovementMetric.Distance
    fun format(value: Long): String = if (distance) "%.2f km".format(value / 1_000_000.0) else numbers.format(value)
    fun difference(value: Long): String = format(kotlin.math.abs(value)) + if (distance) "" else " steps"
    val result = check as? MovementCheck.Result
    val source = result?.source
    val raw = result?.raw
    val total = result?.total
    val delta = result?.difference(amount, origin, metric)
    val exportGap = reference?.let { result?.exportGap(it, metric) }
    val explanation = when {
        check == null -> "Reading Health Connect…"
        check == MovementCheck.NoAccess -> "Allow Aeon to read ${metric.name} in Health Connect, then check again."
        check == MovementCheck.Unavailable -> "Health Connect is unavailable on this phone."
        check == MovementCheck.Failed -> "Couldn’t read all records. Try again in a moment."
        source == null -> "No records for this day. Sync the strap in Zepp, then check again."
        result.aggregateFailed -> "Health Connect couldn’t calculate a total. Aeon can use the raw sum when that happens."
        raw == null && total == null -> "No records were returned for this source. Older history may be unavailable."
        amount == null -> "Aeon has no saved value for this day. Pull down in Today to sync."
        origin != source -> "The sources differ or the saved source is unknown. These totals aren’t directly comparable."
        total == null -> "Health Connect returned no total. Aeon uses the raw sum as a fallback."
        delta != null && delta != 0L -> "Aeon is " + difference(delta) +
            (if (delta > 0) " below" else " above") + " Health Connect. Pull down in Today to sync."
        raw != null && displayedUnits(raw.units, metric) != displayedUnits(total, metric) ->
            "Aeon matches Health Connect. Its daily total differs from the raw sum by " +
                difference(displayedUnits(raw.units, metric) - displayedUnits(total, metric)) + "."
        else -> "Aeon matches the Health Connect daily total."
    }
    Spacer(Modifier.height(Space.m))
    if (reference != null && result != null) {
        val message = when {
            exportGap == null -> "No Zepp records available for a direct comparison."
            exportGap == 0L -> "Your entry matches Zepp’s shared records."
            else -> "Zepp shows " + difference(exportGap) +
                (if (exportGap > 0) " more" else " less") + " than its shared records."
        }
        Text(message, style = T.bodyStrong, color = if (exportGap == 0L) C.Teal else C.Amber)
        Spacer(Modifier.height(Space.xs))
    }
    Text(explanation, color = if (delta == 0L && exportGap == null && reference == null) C.Teal else C.TextSoft,
        style = T.body, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Spacer(Modifier.height(Space.s))
    if (result != null && source != null) {
        Row2(if (source == ZEPP_PACKAGE) "Zepp shared" else "Raw export",
            raw?.let { format(it.units) } ?: "—",
            sub = raw?.let { if (it.records == 1) "1 record" else "${it.records} records" })
        Hairline()
        Row2("Health Connect", total?.let { format(it) } ?: "—", sub = "Daily total")
        Hairline()
    }
    Row2("Aeon", amount?.let { format(it) } ?: "—", sub = "Saved in Movement")
    if (raw != null) {
        val time = raw.lastEnd.atZone(ZoneId.systemDefault())
        val pattern = if (time.toLocalDate() == date) "HH:mm:ss" else "d MMM HH:mm"
        Hairline()
        Row2("Last record ended", time.format(DateTimeFormatter.ofPattern(pattern)))
    }
    if (raw != null && result.coverage != null) {
        val coverage = result.coverage
        coverage.lastModified?.let {
            Hairline()
            Row2("Last record update", it.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM HH:mm")),
                sub = "In Health Connect")
        }
        Spacer(Modifier.height(Space.m))
        HourlyRecords(coverage, metric)
        Spacer(Modifier.height(Space.m))
    }
    if (exportGap != null && exportGap != 0L) {
        Text("Sync your strap in Zepp, then return here for a fresh check. Aeon can only import shared records.",
            style = T.caption, color = C.TextSoft)
        Spacer(Modifier.height(Space.s))
    }
    if (source != null) {
        Text("Health Connect source · $source", style = T.caption, color = C.TextSoft)
    }
    if (origin != null && origin != source) {
        Text("Aeon source · $origin", style = T.caption, color = C.TextSoft)
    }
    if (raw != null) {
        Spacer(Modifier.height(Space.s))
        Text("The time marks the end of a recording interval. " +
            (if (raw.crossesMidnight) "The raw sum estimates the share on each side of midnight. " else "") +
            (if (source == ZEPP_PACKAGE) "The Zepp entry is optional and stays on this screen."
             else "The raw sum uses only the listed Health Connect source."),
            style = T.caption, color = C.Dim)
    }
}

@Composable
private fun HourlyRecords(coverage: RecordCoverage, metric: MovementMetric) {
    val hours = coverage.hours
    val last = hours.indexOfLast { it.count > 0 }
    if (last < 0) return
    var index by remember(coverage) { mutableIntStateOf(last) }
    val hour = hours[index]
    val zone = ZoneId.systemDefault()
    val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
    val range = clock.format(hour.start) + " – " + clock.format(hour.end)
    val detail = when {
        hour.count == 0 -> "No shared records"
        hour.exactUnits == null -> "Record spans hours · no hourly total"
        metric == MovementMetric.Steps -> NumberFormat.getIntegerInstance().format(hour.exactUnits) + " steps"
        else -> "%.1f m".format(hour.exactUnits / 1000.0)
    }
    val present = hours.count { it.count > 0 }
    Text("Hourly records", style = T.bodyStrong, color = C.Text)
    Text("Data shared for $present of ${hours.size} hours. A gap can also mean no activity.",
        style = T.caption, color = C.TextSoft)
    fun select(x: Float, width: Int) {
        index = (x / width.coerceAtLeast(1) * hours.size).toInt().coerceIn(hours.indices)
    }
    Row(Modifier.fillMaxWidth().height(48.dp)
        .pointerInput(hours) { detectTapGestures { select(it.x, size.width) } }
        .pointerInput(hours) { detectHorizontalDragGestures { change, _ -> select(change.position.x, size.width) } },
        verticalAlignment = Alignment.CenterVertically) {
        hours.forEachIndexed { i, bucket ->
            val fill = if (bucket.count > 0) C.Teal else C.Track
            Box(Modifier.weight(1f).padding(horizontal = 1.dp)
                .height(if (i == index) 32.dp else 19.dp)
                .background(if (i == index) C.Text else fill, RoundedCornerShape(3.dp)))
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DirectionButton(false, "Previous hour", index > 0) { index-- }
        Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(range, style = T.bodyStrong, color = C.Text)
            Text(detail, style = T.caption, color = C.TextSoft, textAlign = TextAlign.Center)
        }
        DirectionButton(true, "Next hour", index < hours.lastIndex) { index++ }
    }
}

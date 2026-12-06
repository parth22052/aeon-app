package app.helio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.helio.data.DailyMetrics
import app.helio.data.SyncStatus
import app.helio.domain.*
import java.text.SimpleDateFormat
import java.util.*

private const val CHRONO_AGE = 24.0 // from profile birthday; make a setting later

@Composable
private fun Page(title: String, right: String? = null, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            if (right != null) Text(right, color = C.Dim, fontSize = 14.sp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), content = body)
        Spacer(Modifier.height(130.dp)) // room for floating bar
    }
}

private fun fmtSleep(m: Int?) = if (m == null) "—" else "${m / 60}h ${m % 60}"
private fun ringText(s: Score) = (s as? Score.Value)?.v?.let { "$it%" } ?: "—"

@Composable
fun TodayScreen(days: List<DailyMetrics>, sample: Boolean, status: SyncStatus?) {
    val t = days.firstOrNull()
    val rec = Scores.recovery(days)
    val (age, ageWhy) = BodyAge.estimate(days, CHRONO_AGE)
    val ill = Scores.illnessSignals(days)
    Page("Today", "Sync: ${status?.state?.lowercase() ?: "never"}") {
        AeonCard {
            Label("Today"); Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Ring(t?.sleepMinutes?.let { (it / 480f).coerceAtMost(1f) }, C.Blue, fmtSleep(t?.sleepMinutes), "Sleep")
                Ring((rec as? Score.Value)?.v?.div(100f), C.Teal, ringText(rec), "Recovery")
                Ring(null, C.Amber, "—", "Strain") // strain needs workouts/HR zones, not built yet
            }
        }
        AeonCard {
            Label("Body age (estimate)")
            if (age != null) {
                Text("%.1f yrs".format(age.years), color = C.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Text("%.1f yrs %s".format(Math.abs(age.yearsDiff), if (age.yearsDiff <= 0) "younger" else "older"), color = if (age.yearsDiff <= 0) C.Teal else C.Amber)
            } else Text(ageWhy ?: "Not enough data", color = C.Dim, modifier = Modifier.padding(top = 8.dp))
        }
        AeonCard {
            Label("Health check")
            val msg = when { ill == null -> "Not enough data yet"; ill.first == 0 -> "All normal"; ill.first == 1 -> "Signs of strain"; else -> "Strong signs of strain" }
            Text(msg, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            ill?.second?.forEach { Text(it, color = C.Dim) }
        }
        AeonCard {
            Row2("Resting HR", t?.restingHr?.let { "$it bpm" } ?: "not provided")
            Row2("HRV", t?.hrvMs?.let { "%.0f ms".format(it) } ?: "not provided")
            Row2("SpO₂", t?.spo2Pct?.let { "%.0f%%".format(it) } ?: "not provided")
        }
        Footer(sample)
    }
}

@Composable
fun AgeScreen(days: List<DailyMetrics>, sample: Boolean) {
    val (age, why) = BodyAge.estimate(days, CHRONO_AGE)
    Page("Body age", "Updated " + SimpleDateFormat("EEEE", Locale.getDefault()).format(Date())) {
        AeonCard {
            Label("Your body age")
            if (age != null) {
                Text("%.1f".format(age.years), color = C.Teal, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                Text("%.1f years %s than %.1f".format(Math.abs(age.yearsDiff), if (age.yearsDiff <= 0) "younger" else "older", CHRONO_AGE), color = C.Dim)
            } else Text(why ?: "Not enough data", color = C.Dim)
        }
        AeonCard {
            Label("What moves it")
            val w = days.take(14)
            Row2("Resting HR", w.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.let { "%.0f bpm".format(it.average()) } ?: "not provided")
            Row2("HRV", w.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.let { "%.0f ms".format(it.average()) } ?: "not provided")
            Row2("Sleep duration", w.mapNotNull { it.sleepMinutes }.takeIf { it.isNotEmpty() }?.let { fmtSleep(it.average().toInt()) } ?: "not provided")
            Text("Pace of aging, sleep consistency, Zone 1-3 and VO₂max come later, once their data is confirmed.", color = C.Dim, fontSize = 13.sp)
        }
        Footer(sample)
    }
}

@Composable
fun HealthScreen(days: List<DailyMetrics>, sample: Boolean) {
    val ill = Scores.illnessSignals(days)
    Page("Health check", "Baseline ${days.drop(1).size} nights") {
        val (title, color) = when { ill == null -> "Not enough data yet" to C.Dim; ill.first == 0 -> "All normal" to C.Teal; ill.first == 1 -> "Signs of strain" to C.Amber; else -> "Strong signs of strain" to C.Red }
        AeonCard {
            Text(title, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(if (ill == null) "Needs 7+ nights of resting HR and HRV" else "${ill.first} signal(s) off vs your baseline", color = C.Dim)
            Spacer(Modifier.height(8.dp))
            val t = days.firstOrNull()
            Row2("Resting HR", t?.restingHr?.let { "$it bpm" } ?: "not provided")
            Row2("HRV", t?.hrvMs?.let { "%.0f ms".format(it) } ?: "not provided")
            Row2("Skin temp", t?.skinTempDeltaC?.let { "%+.1f °C".format(it) } ?: "not provided")
            Row2("Breathing", t?.respRate?.let { "%.1f/min".format(it) } ?: "not provided")
        }
        Text("Signs of strain, not a diagnosis. Not a medical device.", color = C.Dim, fontSize = 13.sp)
        Footer(sample)
    }
}

@Composable
fun SleepScreen(days: List<DailyMetrics>, sample: Boolean) {
    Page("Sleep") {
        AeonCard {
            Label("Last 7 nights")
            days.take(7).forEach { Row2(it.day, fmtSleep(it.sleepMinutes)) }
            Scores.sleepDebtMinutes(days)?.let { Text("Sleep debt (7d, 8h need): ${fmtSleep(it)}", color = C.Amber) }
        }
        Footer(sample)
    }
}

@Composable
fun YouScreen(status: SyncStatus?, hasPermission: Boolean, onGrant: () -> Unit, onSync: () -> Unit, sample: Boolean) {
    Page("You") {
        AeonCard {
            Label("Health Connect")
            Text("Aeon reads data that Zepp writes to Health Connect. Nothing leaves your phone.", color = C.Dim, modifier = Modifier.padding(vertical = 8.dp))
            Row2("Permissions", if (hasPermission) "granted" else "needed")
            Row2("Sync", status?.state ?: "never")
            status?.lastGoodSyncMs?.let { Row2("Last good sync", SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(it))) }
            status?.lastError?.let { Text(it, color = C.Red, fontSize = 13.sp) }
            Spacer(Modifier.height(8.dp))
            if (!hasPermission) Button(onGrant) { Text("Grant access") } else Button(onSync) { Text("Sync now") }
        }
        Footer(sample)
    }
}

@Composable private fun Footer(sample: Boolean) =
    Text(if (sample) "Sample data. Nothing verified from Helio yet." else "Values come from Health Connect. Missing = not provided by Zepp.", color = C.Dim, fontSize = 12.sp)

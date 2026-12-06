package app.helio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.helio.data.DailyMetrics
import app.helio.data.SyncStatus
import app.helio.domain.*
import java.text.SimpleDateFormat
import java.util.*

val LocalProfile = androidx.compose.runtime.compositionLocalOf { app.helio.domain.Profile() }

private const val NP = "not provided by Zepp"

fun syncLabel(state: String?): String = when (state) {
    null -> "Not synced yet"
    "IDLE" -> "Up to date"
    "SYNCING" -> "Syncing"
    "NO_PERMISSION" -> "Access needed"
    "HC_UNAVAILABLE" -> "Health Connect missing"
    "HC_EMPTY" -> "No data from Zepp yet"
    "ERROR" -> "Last sync failed"
    else -> "Unknown"
}

@Composable
private fun Page(title: String, right: String? = null, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
            if (right != null) { Spacer(Modifier.width(12.dp)); Text(right, color = C.Dim, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End) }
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalReveal provides intArrayOf(0)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), content = body)
        }
        Spacer(Modifier.height(130.dp))
    }
}

private fun fmtSleep(m: Int?) = if (m == null) "—" else "${m / 60}h ${m % 60}"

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
fun TodayScreen(days: List<DailyMetrics>, sample: Boolean, status: SyncStatus?, go: (Tab) -> Unit) {
    val t = days.firstOrNull()
    val r = ReadinessModel.compute(days, LocalProfile.current)
    val age = BodyAge.estimate(days, LocalProfile.current)
    val (hText, hColor) = stateText(nights(days).lastOrNull())
    Page("Today", syncLabel(status?.state)) {
        val problem = when (status?.state) {
            "HC_UNAVAILABLE" -> "Health Connect is not available. Install or update it, then tap to retry."
            "NO_PERMISSION" -> "Aeon has no access to Health Connect (never granted or turned off). Tap to fix."
            "HC_EMPTY" -> "Health Connect has no data from Zepp yet. Open Zepp, sync your watch, then refresh."
            "ERROR" -> "The last sync failed. Your numbers may be out of date. Tap for details."
            else -> null
        }
        if (problem != null) AeonCard(onClick = { go(Tab.You) }) { Label("Needs attention"); Text(problem, color = C.Amber, modifier = Modifier.padding(top = 6.dp)) }
        if (sample) AeonCard(onClick = { go(Tab.You) }) {
            Label("No data yet")
            Text("Showing sample numbers. Tap to connect Health Connect so Zepp data shows up here.", color = C.Text, modifier = Modifier.padding(top = 6.dp))
        }
        AeonCard {
            Label("Today"); Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Ring(t?.sleepMinutes?.let { (it / 480f).coerceAtMost(1f) }, C.Blue, fmtSleep(t?.sleepMinutes), "Sleep", onClick = { go(Tab.Sleep) })
                val sc = r as? Readiness.Scored
                Ring(sc?.score?.div(100f), C.Teal, sc?.let { "${it.score}%" } ?: "—", "Readiness", onClick = { go(Tab.Health) })
                Ring(t?.strain?.let { (it / 21.0).toFloat() }, C.Amber, t?.strain?.let { "%.1f".format(it) } ?: "—", "Strain", onClick = { go(Tab.Health) })
            }
            (r as? Readiness.NotEnoughData)?.let { Text(it.reason, color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            (r as? Readiness.Scored)?.let { if (it.phase == "learning") Text("Still learning your baseline", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        }
        AeonCard { Label("Insight"); Text(Insights.insightLine(days, LocalProfile.current) ?: "Nothing stands out today.", color = C.Text, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp)) }
        AeonCard(onClick = { go(Tab.Age) }) {
            Label("Body age (estimate)")
            when (age) {
                is BodyAge.Out.Ok -> {
                    Text("${age.r.years} yrs", color = C.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("Likely ${age.r.low} to ${age.r.high}" + if (age.r.early) " (early)" else "", color = C.Dim)
                }
                is BodyAge.Out.Withheld -> Text(age.reason, color = C.Dim, modifier = Modifier.padding(top = 8.dp))
            }
        }
        AeonCard(onClick = { go(Tab.Health) }) {
            Label("Health check")
            Text(hText, color = hColor, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Text("Signs of strain, not a diagnosis.", color = C.Dim, fontSize = 13.sp)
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
    val age = BodyAge.estimate(days, LocalProfile.current)
    Page("Body age", "Updated " + SimpleDateFormat("EEEE", Locale.getDefault()).format(Date())) {
        AeonCard {
            Label("Your body age (estimate)")
            when (age) {
                is BodyAge.Out.Ok -> {
                    Text("${age.r.years}", color = C.Teal, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                    Text("Likely ${age.r.low} to ${age.r.high}" + if (age.r.early) ", early estimate" else "", color = C.Dim)
                }
                is BodyAge.Out.Withheld -> Text(age.reason, color = C.Dim)
            }
        }
        AeonCard {
            Label("What moves it")
            if (age is BodyAge.Out.Ok) age.r.terms.forEach {
                val txt = if (kotlin.math.abs(it.years) < 0.25) "About typical" else if (it.years < 0) "Takes off %.1f yr".format(-it.years) else "Adds %.1f yr".format(it.years)
                Row2(it.name + " (${it.detail})", txt, if (it.years <= 0) C.Teal else C.Amber)
            }
            Text("Pace of aging, sleep regularity, steps and VO₂max are not used yet. An estimate from habits, not a medical measure.", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Footer(sample)
    }
}

@Composable
fun HealthScreen(days: List<DailyMetrics>, sample: Boolean) {
    val ns = nights(days)
    val n = ns.lastOrNull()
    val (title, color) = stateText(n)
    val t = days.firstOrNull()
    Page("Health check", "Baseline ${n?.baselineNights ?: 0} nights") {
        AeonCard {
            Text(title, color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (n?.flags.isNullOrEmpty()) Text(if (n?.state == IllnessState.Learning) "Needs 14 nights of resting HR before it can warn" else "All signals within your range", color = C.Dim)
            n?.flags?.forEach { Text(it, color = color) }
            Spacer(Modifier.height(8.dp))
            Row2("Resting HR", t?.restingHr?.let { "$it bpm" } ?: "not provided")
            Row2("HRV", t?.hrvMs?.let { "%.0f ms".format(it) } ?: "not provided")
            Row2("Skin temp", t?.skinTempDeltaC?.let { "%+.1f °C".format(it) } ?: NP)
            Row2("Breathing", t?.respRate?.let { "%.1f/min".format(it) } ?: NP)
            Insights.rhrTrendBpm(days)?.let { Row2("Resting HR trend (7d vs 3 weeks before)", "%+.1f bpm".format(it)) }
            Insights.balance(days, LocalProfile.current)?.let { Row2("Recovery vs strain", when (it) { Insights.Balance.PushingOnLowRecovery -> "pushing on low recovery"; Insights.Balance.RoomToPush -> "room to push"; else -> "balanced" }) }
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
            Scores.sleepDebtMinutes(days, LocalProfile.current.sleepNeedMin)?.let { Text("Sleep debt (7 nights, ${LocalProfile.current.sleepNeedMin / 60.0}h need): ${fmtSleep(it)}", color = C.Amber) }
            val c = Insights.sleepConsistency(days)
            Row2("Consistency", c?.let { "bed ±${it.bedDriftMin}, wake ±${it.wakeDriftMin} min" } ?: "needs 5 nights", if (c?.good == false) C.Amber else C.Text)
        }
        Footer(sample)
    }
}

@Composable
fun YouScreen(status: SyncStatus?, hasPermission: Boolean, onGrant: () -> Unit, onSync: () -> Unit, onSettings: () -> Unit, onOpenHc: () -> Unit, message: String?, sample: Boolean) {
    Page("You") {
        AeonCard {
            Label("Health Connect")
            Text("Aeon reads data that Zepp writes to Health Connect. Nothing leaves your phone.", color = C.Dim, modifier = Modifier.padding(vertical = 8.dp))
            Row2("Build", "#${app.helio.BuildConfig.VERSION_CODE} ${app.helio.BuildConfig.COMMIT}")
            Row2("Permissions", if (hasPermission) "granted" else "needed")
            Row2("Sync", syncLabel(status?.state))
            status?.lastGoodSyncMs?.let { Row2("Last good sync", SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(it))) }
            status?.lastError?.let { Text(it, color = C.Red, fontSize = 13.sp) }
            Spacer(Modifier.height(8.dp))
            message?.let { Text(it, color = C.Amber, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasPermission) Button(onGrant) { Text("Grant access") } else Button(onSync) { Text("Sync now") }
                androidx.compose.material3.OutlinedButton(onOpenHc) { Text("HC settings") }
            }
        }
        AeonCard(onClick = onSettings) { Row2("Settings and error log", "Open") }
        Footer(sample)
    }
}

@Composable private fun Footer(sample: Boolean) =
    Text(if (sample) "Sample data. Nothing verified from Helio yet." else "Values come from Health Connect. Missing means Zepp did not provide it.", color = C.Dim, fontSize = 12.sp)

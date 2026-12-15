package app.helio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.helio.data.ProfileStore
import java.time.LocalDate

private data class Practice(val title: String, val detail: String, val source: String, val url: String)

private val practices = mapOf(
    "breathing_check" to Practice("Compare breathing at rest",
        "Today’s average is above your recent recorded values. Activity can affect breathing rate. If breathing feels difficult or different from usual, seek medical advice.",
        "MedlinePlus", "https://medlineplus.gov/ency/article/007198.htm"),
    "rhr_check" to Practice("Repeat your resting check",
        "Today’s pulse is above your recent recorded values. Check again on a rested morning before coffee. If an unexpected change persists or you feel unwell, speak with a clinician.",
        "American Heart Association", "https://www.heart.org/en/healthy-living/fitness/fitness-basics/target-heart-rates"),
    "rhr" to Practice("Build a steady movement habit",
        "Resting pulse can change with sleep, stress and fitness. On a day you feel well, choose an easy walk you could repeat this week.",
        "American Heart Association", "https://www.heart.org/en/healthy-living/fitness/fitness-basics/target-heart-rates"),
    "hrv" to Practice("Keep a regular bedtime",
        "Sleep and stress can influence HRV. Choose a bedtime you can keep tonight and compare your readings over several nights.",
        "Cleveland Clinic", "https://my.clevelandclinic.org/health/symptoms/21773-heart-rate-variability-hrv"),
    "breathing" to Practice("Take a gentle breathing break",
        "For a quiet break, sit comfortably and breathe gently for a few minutes. Let your breathing find a comfortable pace.",
        "NHS", "https://www.nhs.uk/mental-health/self-help/guides-tools-and-activities/breathing-exercises-for-stress/"),
    "spo2" to Practice("Put oxygen readings in context",
        "Wrist oxygen is an estimate. If readings repeatedly concern you, speak with a clinician. Seek urgent care for severe difficulty breathing, whatever the strap shows.",
        "FDA", "https://www.fda.gov/consumers/consumer-updates/pulse-oximeter-basics"),
)

@Composable
internal fun VitalPractice(key: String, today: LocalDate, sleepShortfall: Int?, onInfo: (() -> Unit)? = null) {
    val practice = practices.getValue(key)
    val context = LocalContext.current
    val store = remember(context) { ProfileStore(context) }
    val uri = LocalUriHandler.current
    var done by remember(key, today) { mutableStateOf(store.practiced(today, key)) }
    val past = remember(key, today) { (1L..6L).count { store.practiced(today.minusDays(it), key) } }
    val habit = key in setOf("rhr", "hrv", "breathing")
    AeonCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(if (habit) "Today’s practice" else "About this reading")
            if (onInfo != null) {
                Spacer(Modifier.weight(1f))
                Text("Metric info", style = T.label, color = C.Teal,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onInfo).padding(vertical = Space.s))
            }
        }
        Spacer(Modifier.height(Space.s))
        Text(practice.title, style = T.headline, color = C.Text)
        Spacer(Modifier.height(Space.xs))
        val detail = if (key == "hrv" && sleepShortfall != null && sleepShortfall >= 30) {
            "Your recorded sleep was $sleepShortfall minutes under your target last night. Try keeping a regular bedtime and watch your HRV across the next few nights."
        } else practice.detail
        val encouragement = when {
            past == 6 -> "A full week. Think about what made this habit easy to repeat."
            past > 0 -> "That makes ${past + 1} days this week. What helped you make time today?"
            else -> "Your first check-in this week. Tap your profile photo to see it."
        }
        Text(if (done && habit) encouragement else detail, style = T.body, color = C.TextSoft)
        Spacer(Modifier.height(Space.s))
        if (habit) {
            val count = past + if (done) 1 else 0
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = if (done) "Completed today" else "Available" }
                .clickable(role = Role.Button, onClickLabel = if (done) "Undo practice" else "Mark practice done") {
                    done = !done
                    store.setPracticed(today, key, done)
                }, verticalAlignment = Alignment.CenterVertically) {
                Text(if (done) "✓  Done today" else "Mark as done", style = T.bodyStrong, color = C.Teal,
                    modifier = Modifier.weight(1f))
                if (count > 0) Text("$count of 7 days", style = T.caption, color = C.Dim)
            }
        }
        Text(practice.source + "  ↗", style = T.caption, color = C.TextSoft,
            modifier = Modifier.clickable(role = Role.Button) { runCatching { uri.openUri(practice.url) } }
                .padding(vertical = Space.s))
    }
}

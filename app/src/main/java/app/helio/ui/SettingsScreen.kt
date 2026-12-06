package app.helio.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.helio.AppLog

/** Settings: local error log only. Share is a user action through the system share sheet; the app never uploads. */
@Composable
fun SettingsScreen(birthYear: Int, profile: app.helio.domain.Profile, onSave: (Int, Boolean, Int?, Int) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var log by remember { mutableStateOf(AppLog.read()) }
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Settings", color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onBack) { Text("Back") }
        }
        Spacer(Modifier.height(12.dp))
        var by by remember { mutableStateOf(birthYear.toString()) }
        var male by remember { mutableStateOf(profile.male) }
        var hr by remember { mutableStateOf(profile.maxHr?.toString() ?: "") }
        var sleepH by remember { mutableStateOf(profile.sleepNeedMin / 60f) }
        var err by remember { mutableStateOf<String?>(null) }
        var saved by remember { mutableStateOf(false) }
        Text("Profile. Used only on this phone to scale strain, body age and sleep debt.", color = C.Dim, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(by, { by = it; saved = false }, label = { Text("Birth year") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(hr, { hr = it; saved = false }, label = { Text("Max HR (optional)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(male, { male = true; saved = false }, { Text("Male") })
            FilterChip(!male, { male = false; saved = false }, { Text("Female") })
        }
        Text("Sleep need: ${"%.1f".format(sleepH)} h", color = C.Text, fontSize = 14.sp)
        androidx.compose.material3.Slider(sleepH, { sleepH = Math.round(it * 2) / 2f; saved = false }, valueRange = 6f..10f, steps = 7)
        err?.let { Text(it, color = C.Text, fontSize = 13.sp) }
        Button(onClick = {
            val mins = (sleepH * 60).toInt()
            err = app.helio.domain.ProfileInput.validate(by, hr, mins, LocalDate.now().year)
            if (err == null) { onSave(by.toInt(), male, hr.toIntOrNull(), mins); saved = true }
        }) { Text(if (saved) "Saved, syncing" else "Save profile") }
        Spacer(Modifier.height(12.dp))
        Text("Error log. Stored only on this phone. It holds errors and stack traces only, with numbers and addresses removed, never health values. Nothing is sent automatically: Send log opens the share sheet so you choose where it goes (for example WhatsApp to Instinct).", color = C.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "Aeon error log"); putExtra(Intent.EXTRA_TEXT, log.ifEmpty { "(log is empty)" }) }
                ctx.startActivity(Intent.createChooser(i, "Send log"))
            }) { Text("Send log") }
            OutlinedButton(onClick = { log = AppLog.read() }) { Text("Refresh") }
            OutlinedButton(onClick = { AppLog.clear(); log = "" }) { Text("Clear") }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).fillMaxWidth().background(C.Card, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(12.dp).verticalScroll(rememberScrollState())) {
            Text(log.ifEmpty { "No errors logged." }, color = C.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

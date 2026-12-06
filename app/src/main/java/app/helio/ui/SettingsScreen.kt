package app.helio.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var log by remember { mutableStateOf(AppLog.read()) }
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Settings", color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onBack) { Text("Back") }
        }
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

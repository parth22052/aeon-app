package app.helio.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.helio.data.AppDb
import app.helio.data.SleepTimeline
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/** Landscape is confined to the chart. Only the date and pointer position cross activities. */
class SleepChartActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val day = intent.getStringExtra("day") ?: return finish()
        lifecycleScope.launch {
            val night = AppDb.get(applicationContext).dao().timeline(day)
            if (night == null || night.intervals.isEmpty() || night.duration <= 0) {
                finish()
                return@launch
            }
            val initial = intent.getLongExtra("cursor", night.initialCursor()).coerceIn(night.start, night.end - 1)
            val date = LocalDate.parse(day).format(DateTimeFormatter.ofPattern("EEE d MMM"))
            setContent {
                AeonTheme { ExpandedSleepChart(night, date, initial, ::finish) }
            }
        }
    }
}

@Composable
internal fun ExpandedSleepChart(night: SleepTimeline, date: String, initial: Long, close: () -> Unit) {
    var cursor by rememberSaveable(night.start) { mutableLongStateOf(initial) }
    BoxWithConstraints(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding().padding(horizontal = Space.xl)) {
        val height = (maxHeight - 144.dp).coerceAtLeast(128.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sleep stages  ·  $date", style = T.headline, color = C.Text, modifier = Modifier.weight(1f))
                TextButton(onClick = close) { Text("Close", style = T.bodyStrong, color = C.Teal) }
            }
            StageTimeline(night, cursor, { cursor = it }, expandedHeight = height)
        }
    }
}

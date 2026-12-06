package app.helio.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.health.connect.client.PermissionController
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.helio.data.*
import app.helio.sync.SyncWorker

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        SyncWorker.schedule(this)
        val dao = AppDb.get(this).dao()
        val reader = HealthConnectReader(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val real by dao.recent(200).collectAsState(emptyList())
                val status by dao.status().collectAsState(null)
                var tab by remember { mutableStateOf(Tab.Today) }
                var granted by remember { mutableStateOf(false) }
                LaunchedEffect(status) { granted = runCatching { reader.available() && reader.hasPermissions() }.getOrDefault(false) }
                val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { g ->
                    granted = g.containsAll(reader.permissions)
                    WorkManager.getInstance(this).enqueue(OneTimeWorkRequestBuilder<SyncWorker>().build())
                }
                val sample = real.isEmpty()
                val days = if (sample) SampleData.days() else real
                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    Crossfade(tab, label = "tab") { t ->
                        when (t) {
                            Tab.Today -> TodayScreen(days, sample, status)
                            Tab.Sleep -> SleepScreen(days, sample)
                            Tab.Age -> AgeScreen(days, sample)
                            Tab.Health -> HealthScreen(days, sample)
                            Tab.You -> YouScreen(status, granted, { launcher.launch(reader.permissions) },
                                { WorkManager.getInstance(this@MainActivity).enqueue(OneTimeWorkRequestBuilder<SyncWorker>().build()) }, sample)
                        }
                    }
                    FloatingTabBar(tab, { tab = it }, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

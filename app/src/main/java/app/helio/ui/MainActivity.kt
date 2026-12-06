package app.helio.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.helio.AppLog
import app.helio.data.*

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val vm: AeonViewModel = viewModel()
                val reader = vm.reader
                val realOrNull by vm.days.collectAsState()
                val status by vm.status.collectAsState()
                val syncNow = { vm.syncNow() }
                // Sync on app open and when returning to the app (this also catches permission revoked in settings).
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.syncNow() }
                var tab by remember { mutableStateOf(Tab.Today) }
                var settings by remember { mutableStateOf(false) }
                var granted by remember { mutableStateOf(false) }
                LaunchedEffect(status) {
                    granted = runCatching { reader.available() && reader.hasPermissions() }
                        .onFailure { AppLog.e("hc", "Permission check failed", it) }.getOrDefault(false)
                }
                val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { g ->
                    granted = g.containsAll(reader.permissions); syncNow()
                }
                // Back: Settings -> You; any other tab -> Today; Today -> leave the app.
                BackHandler(enabled = settings || tab != Tab.Today) { if (settings) settings = false else tab = Tab.Today }

                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    val real = realOrNull
                    if (real == null) SkeletonPage() else {
                        val sample = real.isEmpty()
                        val days = if (sample) SampleData.days() else real
                        AnimatedContent(tab, transitionSpec = {
                            val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (slideInHorizontally(tween(320)) { dir * it / 8 } + fadeIn(tween(320))) togetherWith
                                (slideOutHorizontally(tween(320)) { -dir * it / 8 } + fadeOut(tween(200)))
                        }, label = "tab") { t ->
                            when (t) {
                                Tab.Today -> TodayScreen(days, sample, status) { tab = it }
                                Tab.Sleep -> SleepScreen(days, sample)
                                Tab.Age -> AgeScreen(days, sample)
                                Tab.Health -> HealthScreen(days, sample)
                                Tab.You -> YouScreen(status, granted, { launcher.launch(reader.permissions) }, syncNow, { settings = true }, sample)
                            }
                        }
                    }
                    AnimatedVisibility(!settings, Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                        FloatingTabBar(tab, { tab = it })
                    }
                    AnimatedVisibility(settings, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
                        SettingsScreen { settings = false }
                    }
                }
            }
        }
    }
}

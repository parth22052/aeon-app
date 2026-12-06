package app.helio.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.health.connect.client.HealthConnectClient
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
                val realOrNull by vm.days.collectAsStateWithLifecycle()
                val profile by vm.profile.collectAsStateWithLifecycle()
                val status by vm.status.collectAsStateWithLifecycle()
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
                var permMsg by remember { mutableStateOf<String?>(null) }
                var launchedAt by remember { mutableStateOf(0L) }
                val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { g ->
                    granted = g.containsAll(reader.permissions)
                    val quick = System.currentTimeMillis() - launchedAt < 800
                    AppLog.i("hc", "Permission result: granted ${g.size} of ${reader.permissions.size}, quick=$quick")
                    permMsg = when {
                        granted -> null
                        quick && g.isEmpty() -> "Android did not show the permission sheet. This happens after permissions were declined twice. Tap Open Health Connect settings, then App permissions, Aeon, and allow access."
                        else -> "Some permissions were not allowed. Aeon needs resting heart rate, sleep and heart rate at least. Open Health Connect settings to change that."
                    }
                    syncNow()
                }
                val openHc = {
                    val ok = runCatching { startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }
                        .recoverCatching { startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).setPackage("com.google.android.apps.healthdata")) }
                    ok.onFailure { AppLog.e("hc", "Could not open Health Connect settings", it); permMsg = "Could not open Health Connect settings. Open Android Settings, search Health Connect." }
                    Unit
                }
                val grant = {
                    when (HealthConnectClient.getSdkStatus(this@MainActivity)) {
                        HealthConnectClient.SDK_AVAILABLE -> {
                            launchedAt = System.currentTimeMillis()
                            runCatching { launcher.launch(reader.permissions) }
                                .onFailure { AppLog.e("hc", "Permission launch failed", it); permMsg = "Could not open the Health Connect permission sheet. Try Open Health Connect settings." }
                        }
                        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                            AppLog.i("hc", "Provider update required")
                            permMsg = "Health Connect needs an update. Opening the Play Store."
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) }
                        }
                        else -> { AppLog.i("hc", "Health Connect unavailable"); permMsg = "Health Connect is not available on this phone." }
                    }
                    Unit
                }
                // Back: Settings -> You; any other tab -> Today; Today -> leave the app.
                BackHandler(enabled = settings || tab != Tab.Today) { if (settings) settings = false else tab = Tab.Today }

                CompositionLocalProvider(LocalProfile provides profile) {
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
                                Tab.You -> YouScreen(status, granted, grant, syncNow, { settings = true }, openHc, permMsg, sample)
                            }
                        }
                    }
                    AnimatedVisibility(!settings, Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                        FloatingTabBar(tab, { tab = it })
                    }
                    AnimatedVisibility(settings, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
                        SettingsScreen(vm.birthYear(), profile, { b, m, h, s -> vm.saveProfile(b, m, h, s) }) { settings = false }
                    }
                }
                }
            }
        }
    }
}

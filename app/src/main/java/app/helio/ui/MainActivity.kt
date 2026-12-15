package app.helio.ui

import android.content.Intent
import android.os.Build
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.health.connect.client.HealthConnectClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.helio.AppLog
import app.helio.data.*
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            AeonTheme {
                // The status bar belongs to the screen under it. Every variant that draws a light page
                // was showing white clock and battery icons on near-white paper, which reads as a
                // rendering fault rather than a design choice. The shipped app is dark, so it keeps
                // the light icons.
                val variantForChrome = rememberTodayVariant()
                val lightChrome = variantForChrome != TodayVariant.SHIPPED && variantForChrome.light
                androidx.compose.runtime.SideEffect {
                    enableEdgeToEdge(
                        statusBarStyle = if (lightChrome) {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        },
                        navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                    )
                }
                val effects = rememberEffects()
                val scrollProgress = remember { ScrollProgress() }
                // Which paint the surfaces use. FALLBACK ships: the structural fill ramp stays, the
                // tinted sheen and the aurora backdrop do not, which is what took the green wash off
                // the cards. CURRENT (the original glass) and FLAT stay reachable through the same
                // setting so either can be looked at again; anything unexpected falls back to the
                // shipped look, so a missing or odd value can never change what users see.
                val ctx = LocalContext.current
                val surfaceStyle = remember {
                    runCatching {
                        SurfaceStyle.entries[
                            android.provider.Settings.Global.getInt(ctx.contentResolver, "aeon_surface_style", 2)
                        ]
                    }.getOrDefault(SurfaceStyle.FALLBACK)
                }
                CompositionLocalProvider(
                    LocalMotion provides effects.motion,
                    LocalEffects provides effects,
                    LocalScrollFraction provides scrollProgress,
                    LocalSurfaceStyle provides surfaceStyle,
                ) {
                    val vm: AeonViewModel = viewModel()
                    val reader = vm.reader
                    val realOrNull by vm.days.collectAsStateWithLifecycle()
                    val profile by vm.profile.collectAsStateWithLifecycle()
                    val status by vm.status.collectAsStateWithLifecycle()
                    val sessions by vm.sessions.collectAsStateWithLifecycle()
                    val syncNow = { vm.syncNow() }
                    // Sync on app open and when returning to the app (this also catches permission revoked in settings).
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.syncNow() }
                    // Battery, refreshed on app open rather than polled: one bounded connect, one read,
                    // released immediately. Skipped when a reading is recent, and skipped by the service
                    // itself when a heart-rate session is already open, since that link reads it anyway.
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                        val cached = app.helio.ble.BleHr.cachedBattery(ctx)
                        val stale = cached == null || System.currentTimeMillis() - cached.atMs > 30 * 60_000L
                        if (stale && app.helio.ble.BleHr.lastDevice(ctx) != null) {
                            app.helio.ble.BleHrService.batteryOnce(ctx)
                        }
                    }
                    var hcOpen by rememberSaveable { mutableStateOf(false) }
                    // One selection for swipes, bar taps, screen shortcuts and Back.
                    val pager = rememberPagerState { Tab.entries.size }
                    val tab = Tab.entries.getOrElse(pager.currentPage) { Tab.Today }
                    val scope = rememberCoroutineScope()
                    val motion = LocalMotion.current
                    val navigate: (Tab) -> Unit = { target ->
                        scope.launch {
                            if (motion) pager.animateScrollToPage(target.ordinal,
                                animationSpec = tween(280, easing = Ease.out))
                            else pager.scrollToPage(target.ordinal)
                        }
                    }
                    // Tabs already opened once. The card reveal is for a screen's first appearance,
                    // not for navigation between screens the user has already seen; without this the
                    // whole stagger re-ran on every tab switch, which is the animation a user meets
                    // most often and the one they should meet least.
                    var visited by remember { mutableStateOf(setOf<Tab>()) }
                    LaunchedEffect(tab) { if (tab !in visited) visited = visited + tab }
                    var you by rememberSaveable { mutableStateOf(false) }
                    var panel by rememberSaveable { mutableStateOf<SettingsPanel?>(null) }
                    val settings = panel != null
                    val picture by vm.pictures.state.collectAsStateWithLifecycle()
                    // The device lives on You now, so a request from another screen bumps this and You
                    // scrolls its device section into view instead of pushing a screen that is gone.
                    var deviceFocus by rememberSaveable { mutableStateOf(0) }
                    // Which metric's info page is open, if any. One page at a time, over everything.
                    var infoKey by rememberSaveable { mutableStateOf<String?>(null) }
                    var granted by remember { mutableStateOf(false) }
                    // What the phone has not granted, as short names. "Granted" on a phone holding
                    // three of eleven was a claim the screen could not support: the app reads what it
                    // can, and the screen has to say which parts are missing rather than imply all of
                    // them arrived.
                    var missing by remember { mutableStateOf(setOf<String>()) }
                    // A device that cannot serve skin temperature is a state of the device, not a
                    // missing permission and not an empty dataset.
                    var skinTempOk by remember { mutableStateOf(true) }
                    LaunchedEffect(status) {
                        runCatching {
                            val ok = reader.available() && reader.hasPermissions()
                            // Computed whether or not anything is granted: a phone holding ten of
                            // eleven has to be able to say which one is missing.
                            val miss = if (reader.available()) reader.missingPermissions()
                                .map { it.substringAfterLast('.').removePrefix("READ_").removePrefix("WRITE_").lowercase() }
                                .toSet() else emptySet()
                            Triple(ok, miss, !reader.skinTempUnsupported)
                        }.onFailure { AppLog.e("hc", "Permission check failed", it) }.getOrNull()
                            ?.let { (ok, miss, skinOk) -> granted = ok; missing = miss; skinTempOk = skinOk }
                    }
                    var permMsg by remember { mutableStateOf<String?>(null) }
                    var launchedAt by remember { mutableStateOf(0L) }
                    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { g ->
                        granted = g.isNotEmpty()
                        val quick = System.currentTimeMillis() - launchedAt < 800
                        AppLog.i("hc", "Permission result: granted ${g.size} of ${reader.permissions.size}, quick=$quick")
                        permMsg = when {
                            granted -> null
                            quick && g.isEmpty() -> "Android did not show the permission sheet. This happens after permissions were declined twice. Tap Open Health Connect settings, then App permissions, Aeon, and allow access."
                            else -> "Aeon has no Health Connect access yet. Open Health Connect settings, then App permissions, Aeon, and allow access."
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
                    BackHandler(enabled = settings || you || tab != Tab.Today) {
                        when {
                            settings -> panel = null
                            you -> { you = false; deviceFocus = 0; hcOpen = false }
                            else -> navigate(Tab.Today)
                        }
                    }

                    val journal = rememberJournal(realOrNull.orEmpty(), status, syncNow)
                    CompositionLocalProvider(
                        LocalProfile provides profile, LocalJournal provides journal,
                        LocalPicture provides picture, LocalOpenProfile provides { you = true },
                    ) {
                        val glassBackdrop = rememberGraphicsLayer()
                        // A second recording of the same content with a blur attached. It is captured
                        // here, in the pass where the content is actually being drawn, because a
                        // layer recorded from inside another layer's recording comes out empty: that
                        // is why the first attempt drew a tint and no blur at all.
                        val glassBlur = rememberGraphicsLayer()
                        Box(Modifier.fillMaxSize().background(C.Bg)) {
                            // Everything that can scroll under the bar is recorded into one layer
                            // per frame, so the bar can draw a blurred copy of what is actually
                            // behind it rather than a static fill. The bar sits outside this box: a
                            // bar inside its own backdrop would blur itself.
                            Box(
                                Modifier.fillMaxSize().drawWithContent {
                                    // `this` is the DrawScope, which is the Density the record
                                    // needs; the `density` property on it is the Float scale factor.
                                    val px = IntSize(
                                        size.width.toInt().coerceAtLeast(1),
                                        size.height.toInt().coerceAtLeast(1),
                                    )
                                    glassBackdrop.record(this, layoutDirection, px) {
                                        this@drawWithContent.drawContent()
                                    }
                                    if (Build.VERSION.SDK_INT >= 31) {
                                        glassBlur.renderEffect = BlurEffect(26f, 26f, TileMode.Clamp)
                                        // The blur is an enhancement over a solid capsule, not the
                                        // thing holding it up, so it is drawn at partial strength.
                                        glassBlur.alpha = 0.55f
                                        glassBlur.record(this, layoutDirection, px) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                    drawLayer(glassBackdrop)
                                }
                            ) {
                                AuroraBackdrop()
                                val real = realOrNull
                                if (real == null) SkeletonPage() else {
                                    // No fabricated numbers on a real launch. If Health Connect is empty the
                                    // screens show their own empty states; SampleData exists for the demo and
                                    // screenshot path only, where it is invoked explicitly.
                                    val days = real
                                    // Nested charts consume their own horizontal drags before the pager.
                                    // Stable keys preserve each page's scroll and selected date.
                                    HorizontalPager(
                                        state = pager,
                                        modifier = Modifier.fillMaxSize(),
                                        key = { Tab.entries[it].name },
                                        userScrollEnabled = !settings && !you && infoKey == null,
                                    ) { page ->
                                        val t = Tab.entries[page]
                                        val reveal = remember(t) { RevealState(t !in visited) }
                                        CompositionLocalProvider(LocalReveal provides reveal, LocalPageActive provides (t == tab && !settings && !you)) {
                                            // Read scroll progress in the layer pass. Expensive health screens
                                            // do not have to recompose for every pixel of a swipe.
                                            Box(Modifier.fillMaxSize().graphicsLayer {
                                                if (motion) {
                                                    val distance = pager.getOffsetDistanceInPages(page).absoluteValue.coerceIn(0f, 1f)
                                                    val scale = 1f - distance * 0.035f
                                                    scaleX = scale
                                                    scaleY = scale
                                                    alpha = 1f - distance * 0.24f
                                                }
                                            }) {
                                                when (t) {
                                                    Tab.Today -> TodayScreen(days, false, status, missing, navigate,
                                                        onConnection = { you = true; hcOpen = true },
                                                        onStrap = { you = true; deviceFocus++ }, onInfo = { infoKey = it })
                                                    Tab.Sleep -> {
                                                        val day = journal.dates.selected.toString()
                                                        val samples by remember(day) { vm.oxygenOn(day) }
                                                            .collectAsStateWithLifecycle(initialValue = emptyList())
                                                        SleepScreen(days, false, samples, onInfo = { infoKey = it })
                                                    }
                                                    Tab.Age -> AgeScreen(days, false, openSettings = { panel = SettingsPanel.Account })
                                                    Tab.Health -> {
                                                        val day = journal.dates.selected.toString()
                                                        val samples by remember(day) { vm.heartOn(day) }
                                                            .collectAsStateWithLifecycle(initialValue = emptyList())
                                                        HealthScreen(days, false, sessions.orEmpty(), samples, missing, skinTempOk,
                                                            onInfo = { infoKey = it }, onStrap = { you = true; deviceFocus++ },
                                                            onAccess = { you = true; hcOpen = true })
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                // No scrim any more. It existed to stop text colliding with an opaque
                                // bar; the bar floats now and is glass, so a dark gradient behind it
                                // would be the one thing the blur samples and the refraction would
                                // show a flat wash instead of the cards scrolling underneath.
                            }
                            // One direction per push. The bar used to slide down while settings slid in
                            // from the right: one gesture with two spatial answers. Settings is a push
                            // from the right, so the bar now answers in place, fading and easing back a
                            // little, and the screen has a single direction.
                            AnimatedVisibility(!settings && !you, Modifier.align(Alignment.BottomCenter),
                                enter = fadeIn(tween(Motion.exitMs, easing = Ease.out)) +
                                    scaleIn(tween(Motion.exitMs, easing = Ease.out), initialScale = 0.96f),
                                exit = fadeOut(tween(Motion.exitMs, easing = Ease.out)) +
                                    scaleOut(tween(Motion.exitMs, easing = Ease.out), targetScale = 0.96f)) {
                                FloatingTabBar(tab, navigate, blur = glassBlur, pagePosition = {
                                    if (pager.isScrollInProgress) pager.currentPage + pager.currentPageOffsetFraction else null
                                })
                            }
                            // A pushed panel driven by a tap, so it is scripted, not thrown: the drawer
                            // curve over 320ms, the one transition allowed past 300ms because it carries
                            // the whole screen.
                            AnimatedVisibility(you,
                                enter = slideInHorizontally(tween(if (motion) 290 else 0, easing = Ease.drawer)) { it / 3 } +
                                    fadeIn(tween(if (motion) 170 else 0)),
                                exit = slideOutHorizontally(tween(if (motion) 210 else 0, easing = Ease.out)) { it / 3 } +
                                    fadeOut(tween(if (motion) 170 else 0))) {
                                Surface(Modifier.fillMaxSize(), color = C.Bg) {
                                    YouScreen(status, granted, missing, grant, syncNow,
                                        onSettings = { panel = SettingsPanel.App },
                                        onAccount = { panel = SettingsPanel.Account },
                                        onClose = { you = false; deviceFocus = 0; hcOpen = false },
                                        onOpenHc = openHc, message = permMsg, sample = false,
                                        deviceFocus = deviceFocus, hcOpen = hcOpen, setHcOpen = { hcOpen = it })
                                }
                            }
                            // Keep the outgoing panel's identity while its exit animation finishes.
                            var lastPanel by remember { mutableStateOf(SettingsPanel.Account) }
                            if (panel != null) SideEffect { lastPanel = panel ?: lastPanel }
                            AnimatedVisibility(settings,
                                enter = slideInHorizontally(tween(320, easing = Ease.drawer)) { it } +
                                    fadeIn(tween(Motion.enterMs, easing = Ease.out)),
                                exit = slideOutHorizontally(tween(Motion.exitMs, easing = Ease.drawer)) { it } +
                                    fadeOut(tween(Motion.exitMs, easing = Ease.out))) {
                                Surface(Modifier.fillMaxSize(), color = C.Bg) {
                                    SettingsScreen(vm.birthYear(), profile, { b, m, h, s -> vm.saveProfile(b, m, h, s) },
                                        days = realOrNull.orEmpty(), panel = panel ?: lastPanel,
                                        pictures = vm.pictures, onBack = { panel = null })
                                }
                            }
                            // Metric info sits above everything, including the bar, so a page opened
                            // from a row can be read without the bar cutting its last line off.
                            if (infoKey != null) {
                                val infoDay = if (tab == Tab.Age) journal.dates.today else journal.dates.selected
                                InfoPage(infoKey!!, realOrNull.orEmpty(), missing, infoDay) { infoKey = null }
                            }
                        }
                    }
                }
            }
        }
    }
}

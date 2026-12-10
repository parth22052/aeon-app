package app.helio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.helio.ble.BleHr
import app.helio.ble.BleHrService
import app.helio.ble.BleHrState
import app.helio.data.SyncStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * The strap's own screen: what it is doing, and the few controls Aeon can honestly offer.
 *
 * The rule this screen is built on: a control exists only when Aeon can actually carry it out, and
 * everything else is stated in one line rather than drawn as a row that does nothing. Zepp's Device
 * page has eight rows; four of them are settings written over Zepp's own protocol, which Aeon does
 * not speak, so they are not drawn here at all. A control that lies is worse than a missing one.
 */
@Composable
fun DeviceScreen(status: SyncStatus?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val state by BleHr.state.collectAsStateWithLifecycle()
    val probe by BleHr.probe.collectAsStateWithLifecycle()
    var last by remember { mutableStateOf(BleHr.lastDevice(ctx)) }
    var battery by remember { mutableStateOf(BleHr.cachedBattery(ctx)) }
    var services by remember { mutableStateOf(BleHr.services(ctx)) }
    var servicesAt by remember { mutableStateOf(BleHr.servicesAt(ctx)) }
    // A connect writes battery, services and the remembered device, so the screen re-reads them when
    // the link state changes rather than showing what was true when the screen opened.
    LaunchedEffect(state) {
        last = BleHr.lastDevice(ctx)
        battery = BleHr.cachedBattery(ctx)
        services = BleHr.services(ctx)
        servicesAt = BleHr.servicesAt(ctx)
    }

    val needed = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) BleHrService.scan(ctx) else BleHr.set(BleHrState.NoPermission)
    }
    val startScan = {
        val ok = needed.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (ok) BleHrService.scan(ctx) else ask.launch(needed)
        Unit
    }

    BackHandler { onClose() }
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding()) {
        // One header band for the whole app's pushed pages: the title and the close control share a
        // baseline, the control is sized to the header rather than to the page, and both sit on the
        // same 20dp margin as the cards below, so nothing crowds the top edge.
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Strap", style = T.title, color = C.Text, maxLines = 1)
            Spacer(Modifier.weight(1f))
            CloseControl(onClose)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            AeonCard(tint = C.Teal, hero = true) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    StrapDisc(live = state is BleHrState.Live)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        last?.name ?: "No strap remembered yet",
                        style = T.title, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(battery?.let { "${it.percent}%" } ?: "battery not read", style = T.bodyStrong, color = C.Text)
                        Text("   ", style = T.caption)
                        Text(connectionLabel(state), style = T.body, color = connectionTone(state))
                    }
                    if (battery != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "battery read " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(battery!!.atMs)),
                            style = T.caption, color = C.Dim,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Hairline()
                Row2(
                    "Last sync",
                    status?.lastGoodSyncMs?.let {
                        SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(it))
                    } ?: "not yet",
                )
            }

            AeonCard(tint = C.Teal) {
                Label("Controls")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Heart rate broadcast. The strap sending heart rate over the standard Bluetooth profile is the " +
                        "same link Aeon reads, so this switch is Aeon's own connection to it.",
                    style = T.body, color = C.TextSoft,
                )
                Spacer(Modifier.height(10.dp))
                when (state) {
                    is BleHrState.Live -> GlassButton("Stop live heart rate", { BleHrService.stop(ctx) }, primary = false)
                    is BleHrState.Scanning -> GlassButton("Stop looking", { BleHrService.stop(ctx) }, primary = false)
                    is BleHrState.Connecting -> GlassButton("Stop", { BleHrService.stop(ctx) }, primary = false)
                    else -> GlassButton(
                        last?.let { "Connect to ${it.name}" } ?: "Find my strap",
                        { last?.let { BleHrService.connect(ctx, it) } ?: startScan() },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Hairline()
                Spacer(Modifier.height(12.dp))
                Text("Find my strap", style = T.bodyStrong, color = C.Text)
                Spacer(Modifier.height(4.dp))
                // The one thing this cannot do is buzz, and saying so is the whole point of the row.
                Text(
                    "Finds the strap by scanning for it and connecting, so you can tell whether it is in range and awake. " +
                        "It cannot make the strap buzz: the strap does not declare the standard alert service, and the " +
                        "buzz it does have is on Zepp's own protocol, which Aeon does not use.",
                    style = T.caption, color = C.Dim,
                )
                Spacer(Modifier.height(8.dp))
                GlassButton("Look for the strap", { startScan() }, primary = false)
                if (probe != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(probe!!, style = T.caption, color = C.Dim)
                }
                Spacer(Modifier.height(14.dp))
                Hairline()
                Spacer(Modifier.height(12.dp))
                Text("Forget this strap", style = T.bodyStrong, color = C.Text)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Aeon forgets the strap on this phone only. Nothing changes on the strap and nothing changes in Zepp.",
                    style = T.caption, color = C.Dim,
                )
                Spacer(Modifier.height(8.dp))
                GlassButton(
                    "Forget on this phone",
                    {
                        BleHrService.stop(ctx)
                        BleHr.forgetDevice(ctx)
                        last = null
                        services = emptyList()
                    },
                    primary = false,
                    enabled = last != null,
                )
            }

            AeonCard(tint = C.Teal) {
                Label("What the strap reports")
                Spacer(Modifier.height(6.dp))
                if (services.isEmpty()) {
                    Text(
                        "Not read yet. Connect once and Aeon lists the services the strap declared, as the device reported them.",
                        style = T.body, color = C.TextSoft,
                    )
                } else {
                    Text(
                        "Services this strap declared when Aeon last connected" +
                            (if (servicesAt > 0) ", " + SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(servicesAt)) else "") + ".",
                        style = T.caption, color = C.Dim,
                    )
                    Spacer(Modifier.height(6.dp))
                    services.forEachIndexed { i, u ->
                        if (i > 0) Hairline()
                        val name = serviceName(u)
                        // Known standard services carry their short number, which is meaningful. A
                        // vendor service Aeon has not identified is described, never printed as a
                        // raw 128-bit identifier on a screen a stranger is meant to read.
                        Row2(name, if (name == VENDOR) "not identified" else shortUuid(u))
                    }
                }
            }

            AeonCard(tint = C.Amber) {
                Label("Settings that stay in Zepp")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Health monitor, workout detection and alarm are settings Zepp writes to the strap over its own " +
                        "protocol. Aeon speaks only the standard Bluetooth profiles, so it cannot reach them, and they " +
                        "are not shown here rather than shown as controls that do nothing.",
                    style = T.body, color = C.TextSoft,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Heart rate zones are not in that list: the strap has no zone setting at all, so Aeon computes the " +
                        "zones itself from your heart rate. They are on the Health screen, labelled as Aeon's calculation.",
                    style = T.caption, color = C.Dim,
                )
            }
            // Clear the floating bar and the system navigation inset, the same clearance every
            // scrolling page uses: without it the last card's rows run under the bar.
            Spacer(Modifier.height(96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
        }
    }
}

/**
 * The close control every pushed page uses: a 44dp touch target with a 32dp disc inside it, sized to
 * the header band rather than to the page, and named for screen readers.
 */
@Composable
private fun CloseControl(onClose: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = "Close" }.clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).background(C.Card, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(13.dp)) {
                val w = 2.dp.toPx()
                drawLine(C.Text, Offset(0f, 0f), Offset(size.width, size.height), w, StrokeCap.Round)
                drawLine(C.Text, Offset(size.width, 0f), Offset(0f, size.height), w, StrokeCap.Round)
            }
        }
    }
}

/**
 * A neutral strap, drawn rather than photographed: a band across a disc with a clasp in the middle.
 * There is no licensed product image to use, and borrowing one from Zepp's app is not an option, so
 * this is Aeon's own mark for the device. The clasp takes the live colour when the link is up.
 */
@Composable
private fun StrapDisc(live: Boolean) {
    Box(
        Modifier
            .size(104.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(C.Card, C.Bg))),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(76.dp)) {
            val w = size.width
            val h = size.height
            val bandH = h * 0.34f
            drawRoundRect(
                color = C.Text.copy(alpha = 0.20f),
                topLeft = Offset(w * 0.04f, (h - bandH) / 2f),
                size = Size(w * 0.92f, bandH),
                cornerRadius = CornerRadius(bandH / 2f),
            )
            drawRoundRect(
                color = C.Text.copy(alpha = 0.10f),
                topLeft = Offset(w * 0.04f, (h - bandH) / 2f + bandH * 0.62f),
                size = Size(w * 0.92f, bandH * 0.38f),
                cornerRadius = CornerRadius(bandH * 0.19f),
            )
            drawCircle(
                color = if (live) C.Teal else C.Dim,
                radius = w * 0.11f,
                center = Offset(w * 0.5f, h * 0.5f),
            )
        }
    }
}

private fun connectionLabel(s: BleHrState): String = when (s) {
    is BleHrState.Live -> if (BleHr.fresh(s)) "live, ${s.bpm} bpm" else "connected, no reading"
    is BleHrState.Scanning -> "looking for it"
    is BleHrState.Found -> "found, not connected"
    is BleHrState.Connecting -> "connecting"
    is BleHrState.Refused -> "refused"
    is BleHrState.Lost -> "disconnected"
    BleHrState.BluetoothOff -> "Bluetooth off"
    BleHrState.NoPermission -> "no Bluetooth permission"
    BleHrState.Unsupported -> "no Bluetooth LE"
    BleHrState.Idle -> "not connected"
}

private fun connectionTone(s: BleHrState) = when (s) {
    is BleHrState.Live -> C.Teal
    is BleHrState.Refused, is BleHrState.Lost, BleHrState.BluetoothOff, BleHrState.NoPermission -> C.Amber
    else -> C.TextSoft
}

/**
 * A service UUID as a short number and, where the standard defines one, its name. An unrecognised
 * service keeps its raw UUID: naming a vendor service Aeon has not identified would be a guess.
 */
private fun shortUuid(u: String): String {
    val id = runCatching { UUID.fromString(u) }.getOrNull() ?: return u
    val short = id.toString().substring(4, 8).uppercase(Locale.getDefault())
    return if (id.toString().endsWith("-0000-1000-8000-00805f9b34fb")) "0x$short" else id.toString()
}

private fun serviceName(u: String): String = when (shortUuid(u)) {
    "0x1800" -> "Generic access"
    "0x1801" -> "Generic attribute"
    "0x180A" -> "Device information"
    "0x180D" -> "Heart rate"
    "0x180F" -> "Battery"
    "0x1802" -> "Immediate alert"
    "0x1811" -> "Alert notification"
    "0x1812" -> "Human interface device"
    "0x1814" -> "Running speed and cadence"
    "0x1816" -> "Cycling speed and cadence"
    "0x1805" -> "Current time"
    "0x181A" -> "Environmental sensing"
    "0x181C" -> "User data"
    else -> VENDOR
}

private const val VENDOR = "Vendor service"

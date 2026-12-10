package app.helio.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.helio.ble.BleDevice
import app.helio.ble.BleHr
import app.helio.ble.BleHrService
import app.helio.ble.BleHrState
import app.helio.ble.Contact
import kotlinx.coroutines.delay

/**
 * The live strap link, on the Health screen.
 *
 * It says what the link is doing at every moment, including the moments that matter most: refused
 * by the strap, out of range, or silent. A reading that has stopped arriving is never shown as the
 * current heart rate; the card says it has nothing rather than leaving the last number on screen.
 */
@Composable
fun LiveHrCard(onOpenStrap: () -> Unit = {}) {
    val ctx = LocalContext.current
    val state by BleHr.state.collectAsStateWithLifecycle()
    val probe by BleHr.probe.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(2_000) }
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
    val last = remember { BleHr.lastDevice(ctx) }

    // The heart rate is the one thing on Health that is happening now, so it owns the screen: the
    // number is drawn at display scale, and the state, the battery and the button sit under it.
    AeonCard(tint = C.Teal, hero = true) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Heart rate")
            Spacer(Modifier.weight(1f))
            Text("Bluetooth", style = T.caption, color = C.Dim)
        }
        Spacer(Modifier.height(Space.s))
        when (val s = state) {
            is BleHrState.Live -> {
                val fresh = BleHr.fresh(s, now)
                val age = ((now - s.atMs) / 1000).coerceAtLeast(0)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (fresh) "${s.bpm}" else "\u2014",
                        style = T.display.copy(fontSize = 96.sp, lineHeight = 100.sp, letterSpacing = (-3).sp),
                        color = if (fresh) C.Text else C.Dim, maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (fresh) "bpm, live" else "not receiving",
                        style = T.body, color = if (fresh) C.Dim else C.Amber,
                        modifier = Modifier.padding(bottom = 14.dp),
                    )
                }
                if (!fresh) {
                    Text("No heart rate for $age seconds. The strap may have gone out of range or stopped the broadcast.", style = T.caption, color = C.Amber)
                } else if (s.contact == Contact.NoContact) {
                    Text("The strap is not detecting skin contact, so this reading may be wrong.", style = T.caption, color = C.Amber)
                }
                Spacer(Modifier.height(Space.s))
                // Null means the strap exposed no Battery Service, which is a fact worth printing.
                Row2(
                    "Strap battery",
                    s.battery?.let { "$it%" } ?: "not provided",
                    valueSlot = { BatteryBar(s.battery) },
                )
                Spacer(Modifier.height(Space.m))
                GlassButton("Stop live heart rate", { BleHrService.stop(ctx) }, primary = false)

            }
            is BleHrState.Scanning -> {
                Text("Looking for your strap. Keep it close and awake.", style = T.body, color = C.TextSoft)
                Spacer(Modifier.height(Space.m))
                GlassButton("Stop looking", { BleHrService.stop(ctx) }, primary = false)
            }
            is BleHrState.Found -> {
                if (s.devices.isEmpty()) {
                    Text("Nothing found. Check that Heart Rate Broadcast is on, that the strap is awake, and that Bluetooth is on.", style = T.body, color = C.TextSoft)
                    Spacer(Modifier.height(Space.m))
                    GlassButton("Look again", { startScan() })
                } else {
                    Text("Tap your strap.", style = T.body, color = C.TextSoft)
                    Spacer(Modifier.height(Space.xs))
                    s.devices.forEachIndexed { i, d ->
                        if (i > 0) Hairline()
                        DeviceRow(d) { BleHr.rememberDevice(ctx, d); BleHrService.connect(ctx, d) }
                    }
                    Spacer(Modifier.height(Space.m))
                    GlassButton("Look again", { startScan() }, primary = false)
                }
            }
            is BleHrState.Connecting -> {
                Text("Connecting to ${s.name}…", style = T.body, color = C.TextSoft)
                Spacer(Modifier.height(Space.s))
                Text("The strap allows two Bluetooth connections. If Zepp is holding both, this one will be refused.", style = T.caption, color = C.Dim)
            }
            is BleHrState.Refused -> {
                Text(s.message, style = T.body, color = C.Amber)
                Spacer(Modifier.height(Space.m))
                GlassButton("Try again", { last?.let { BleHrService.connect(ctx, it) } ?: startScan() })
                Spacer(Modifier.height(Space.s))
                GlassButton("Device on You", { onOpenStrap() }, primary = false)
            }
            is BleHrState.Lost -> {
                Text(s.message, style = T.body, color = C.Amber)
                Spacer(Modifier.height(Space.m))
                GlassButton("Reconnect", { last?.let { BleHrService.connect(ctx, it) } ?: startScan() })
            }
            BleHrState.BluetoothOff -> {
                Text("Bluetooth is off, so the strap cannot send heart rate.", style = T.body, color = C.TextSoft)
                Spacer(Modifier.height(Space.m))
                GlassButton("Turn Bluetooth on", {
                    runCatching { ctx.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            }
            BleHrState.NoPermission -> {
                Text("Aeon needs Bluetooth permission to read the strap directly.", style = T.body, color = C.TextSoft)
                Spacer(Modifier.height(Space.m))
                GlassButton("Allow Bluetooth", { ask.launch(needed) })
            }
            BleHrState.Unsupported -> {
                Text("This phone has no Bluetooth LE, so the strap's live heart rate cannot be read here. Everything else still comes from Health Connect.", style = T.body, color = C.TextSoft)
            }
            BleHrState.Idle -> {
                // The same anchor as the live state: a big dash where the number goes. Without it
                // the card collapses to a paragraph and a button, and the screen loses the one
                // element it is supposed to be about.
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "\u2014",
                        style = T.display.copy(fontSize = 96.sp, lineHeight = 100.sp, letterSpacing = (-3).sp),
                        color = C.Dim, maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "not connected", style = T.body, color = C.Dim,
                        modifier = Modifier.padding(bottom = 14.dp),
                    )
                }
                Spacer(Modifier.height(Space.s))
                Text(
                    "The strap can send heart rate straight to Aeon over Bluetooth, without waiting for Zepp to write it. " +
                        "Heart rate only: sleep, HRV, oxygen, steps and energy stay on Health Connect.",
                    style = T.caption, color = C.TextSoft,
                )
                Spacer(Modifier.height(Space.m))
                if (last != null) {
                    GlassButton("Reconnect ${last.name}", { BleHrService.connect(ctx, last) })
                    Spacer(Modifier.height(Space.s))
                    GlassButton("Device on You", { onOpenStrap() }, primary = false)
                } else {
                    GlassButton("Find my strap", { onOpenStrap() })
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(d: BleDevice, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick).padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(d.name, style = T.bodyStrong, color = C.Text)
            Text(
                if (d.advertisesHr) "offers the heart rate service" else "no heart rate service seen",
                style = T.caption, color = if (d.advertisesHr) C.Dim else C.Amber,
            )
        }
        Text(d.address, style = T.caption, color = C.Dim)
    }
}

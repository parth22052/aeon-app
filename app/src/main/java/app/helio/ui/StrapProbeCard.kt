package app.helio.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.helio.ble.BleHr
import app.helio.ble.ProbeState
import app.helio.ble.StrapProbe

/**
 * The strap inventory, reachable from You in one tap.
 *
 * It answers one question: which services and characteristics the strap declares, and which
 * operations it says each one supports. It reads no values and holds no key, so what it produces is
 * safe to share. The screen says plainly what that does and does not prove, because a list of
 * characteristics is not a promise of data and this app has already learned what a confident number
 * with nothing behind it costs.
 */
@Composable
fun StrapProbeCard() {
    var open by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val last = remember { BleHr.lastDevice(ctx) }
    AeonCard(onClick = { open = true }, tint = C.Teal) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Strap inventory", style = T.headline, color = C.Text)
                Spacer(Modifier.height(Space.xxs))
                Text(
                    if (last == null) "Connect the strap once, then read what it advertises"
                    else "What the strap declares it can do. Reads no values.",
                    style = T.caption, color = C.Dim, maxLines = 2,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text("Open", style = T.bodyStrong, color = C.Teal)
        }
    }
    if (open) StrapInventoryScreen(onClose = { open = false })
}

@Composable
private fun StrapInventoryScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val state by StrapProbe.state.collectAsState()
    val last = remember { BleHr.lastDevice(ctx) }
    val scroll = rememberScrollState()

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) last?.let { StrapProbe.start(ctx, it.address) }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = Space.gutter),
        ) {
            Spacer(Modifier.height(Space.l))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Strap inventory", style = T.display, color = C.Text, maxLines = 1, modifier = Modifier.weight(1f))
                Text("Close", style = T.bodyStrong, color = C.Teal, modifier = Modifier.clickable { onClose() })
            }
            Spacer(Modifier.height(Space.s))
            Text(
                "Aeon connects, lists every service and characteristic the strap declares with the operations it claims for each, then disconnects. It reads no readings and sends nothing.",
                style = T.body, color = C.TextSoft,
            )
            Spacer(Modifier.height(Space.s))
            Text(
                "This shows what the strap advertises. It cannot show which daily totals the strap actually supplies: that needs real readings compared against Zepp, not a list of types.",
                style = T.caption, color = C.Dim,
            )
            Spacer(Modifier.height(Space.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                val running = state is ProbeState.Connecting || state is ProbeState.Discovering
                GlassButton(
                    when (state) {
                        is ProbeState.NeedsPermission -> "Grant Bluetooth"
                        else -> if (running) "Reading the strap" else "Run inventory"
                    },
                    {
                        if (state is ProbeState.NeedsPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } else {
                            val device = last
                            if (device == null) return@GlassButton
                            StrapProbe.start(ctx, device.address)
                        }
                    },
                    Modifier.weight(1f),
                    primary = true,
                    enabled = last != null,
                )
                if (running) {
                    GlassButton("Stop", { StrapProbe.stop() }, Modifier.weight(1f), primary = false)
                } else if (state is ProbeState.Done) {
                    // Share exists only when there is a report to share. A failed or empty run used to
                    // show a button that looked live and silently did nothing.
                    GlassButton(
                        "Share",
                        {
                            val text = when (val s = StrapProbe.state.value) {
                                is ProbeState.Done -> s.lines.joinToString("\n")
                                else -> ""
                            }
                            if (text.isNotBlank()) {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Aeon strap inventory")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                ctx.startActivity(Intent.createChooser(send, "Share inventory"))
                            }
                        },
                        Modifier.weight(1f),
                        primary = false,
                    )
                }
            }
            Spacer(Modifier.height(Space.m))
            when (val s = state) {
                is ProbeState.NeedsPermission -> Line("Bluetooth access is off for Aeon. Grant it, then run the inventory.", C.Amber)
                is ProbeState.Connecting -> Line("Connecting to the strap.", C.Teal)
                is ProbeState.Discovering -> Line("Connected. Reading the service list.", C.Teal)
                is ProbeState.Failed -> Line(s.text, C.Amber)
                else -> Unit
            }
            Spacer(Modifier.height(Space.s))
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(Radius.control)).background(C.Card)) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(Space.m)) {
                    val body = when (val s = state) {
                        is ProbeState.Done -> s.lines.joinToString("\n")
                        else -> "Nothing read yet. Run the inventory with the strap nearby and awake."
                    }
                    Text(
                        body,
                        style = T.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp),
                        color = C.TextSoft,
                    )
                }
            }
            Spacer(Modifier.height(Space.m))
        }
    }
}

@Composable
private fun Line(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, style = T.caption, color = color)
    Spacer(Modifier.height(Space.xs))
}

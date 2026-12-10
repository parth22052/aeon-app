package app.helio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.graphics.Color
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
import app.helio.data.ProfileStore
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
/**
 * The strap, on the You page rather than behind a button.
 *
 * Parth's call: "the strap control button, instead of that button the whole profile could be...
 * everything that is shown can be shown in the You page only." So the device is a section of one
 * page now: a hero that says what the device is and what it is doing, then the controls Aeon can
 * honestly offer, then what the strap actually declared.
 *
 * The rule the section is built on: a control exists only when Aeon can actually carry it out, and
 * everything else is stated in one line rather than drawn as a row that does nothing. Zepp's Device
 * page has eight rows; four of them are settings written over Zepp's own protocol, which Aeon does
 * not speak, so they are not drawn here at all. A control that lies is worse than a missing one.
 */
private class Dev(
    val name: String?,
    val batteryPercent: Int?,
    val batteryAt: Long?,
    val services: List<String>,
    val servicesAt: Long,
    val state: BleHrState,
    val probe: String?,
    val connect: () -> Unit,
    val scan: () -> Unit,
    val stop: () -> Unit,
    val forget: () -> Unit,
)

/**
 * Everything the device section reads and can do, in one place. The section is drawn as several
 * cards on You, and each one that needs the device calls this, so the connect action and the state
 * it acts on are never duplicated by hand.
 */
@Composable
private fun rememberDev(): Dev {
    val ctx = LocalContext.current
    val state by BleHr.state.collectAsStateWithLifecycle()
    val probe by BleHr.probe.collectAsStateWithLifecycle()
    var last by remember { mutableStateOf(BleHr.lastDevice(ctx)) }
    var battery by remember { mutableStateOf(BleHr.cachedBattery(ctx)) }
    var services by remember { mutableStateOf(BleHr.services(ctx)) }
    var servicesAt by remember { mutableStateOf(BleHr.servicesAt(ctx)) }
    // A connect writes battery, services and the remembered device, so the section re-reads them when
    // the link state changes rather than showing what was true when the page opened.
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
    val scan = {
        val ok = needed.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (ok) BleHrService.scan(ctx) else ask.launch(needed)
        Unit
    }
    val connect = { last?.let { BleHrService.connect(ctx, it) } ?: scan() }
    val forget = {
        BleHrService.stop(ctx)
        BleHr.forgetDevice(ctx)
        last = null
        services = emptyList()
        Unit
    }
    return Dev(
        name = last?.name,
        batteryPercent = battery?.percent,
        batteryAt = battery?.atMs,
        services = services,
        servicesAt = servicesAt,
        state = state,
        probe = probe,
        connect = connect,
        scan = scan,
        stop = { BleHrService.stop(ctx) },
        forget = forget,
    )
}

/**
 * The strap looks Aeon can draw: the Helio Strap and two band colourways. A person picks the one they
 * own, once, and the hero uses it from then on. Nothing here is a photograph: each look is the same
 * drawing with different band and module colours, which is what makes it safe to ship.
 */
data class StrapLook(
    val id: String,
    val label: String,
    val bandTop: Color,
    val bandBottom: Color,
    val moduleTop: Color,
    val moduleBottom: Color,
)

object StrapLooks {
    val all = listOf(
        StrapLook("helio", "Helio Strap", Color(0xFF3A4454), Color(0xFF11161F), Color(0xFF4A5567), Color(0xFF232B39)),
        StrapLook("sand", "Helio Strap, sand band", Color(0xFFC9B49A), Color(0xFF8A7358), Color(0xFF4A5567), Color(0xFF232B39)),
        StrapLook("midnight", "Helio Strap, midnight band", Color(0xFF2B3444), Color(0xFF0C1118), Color(0xFF3E4859), Color(0xFF1A212C)),
    )
    fun byId(id: String?): StrapLook = all.firstOrNull { it.id == id } ?: all.first()
}

/**
 * The hero: the device itself, drawn, with its name and what it is doing. The reels always open with
 * one, and a health app whose whole subject is a strap had none.
 */
@Composable
fun DeviceHero(status: SyncStatus?, modifier: Modifier = Modifier) {
    val d = rememberDev()
    val ctx = LocalContext.current
    val store = remember { ProfileStore(ctx) }
    var lookId by remember { mutableStateOf(store.strapLook()) }
    val look = StrapLooks.byId(lookId)
    AeonCard(modifier, tint = C.Teal, hero = true) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            StrapHero(live = d.state is BleHrState.Live, look = look)
            Spacer(Modifier.height(Space.l))
            Text(
                d.name ?: "No strap remembered yet",
                style = T.title, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Space.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(connectionLabel(d.state), style = T.body, color = connectionTone(d.state))
                Text("  \u00b7  ", style = T.body, color = C.Dim)
                Text(
                    d.batteryPercent?.let { "$it%" } ?: "battery not read",
                    style = T.body, color = C.TextSoft,
                )
            }
            if (d.batteryAt != null) {
                Spacer(Modifier.height(Space.xxs))
                Text(
                    "battery read " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(d.batteryAt)),
                    style = T.caption, color = C.Dim,
                )
            }
            Spacer(Modifier.height(Space.m))
            // Which strap you own, chosen once. Three looks, so the choice is provable without a
            // catalogue of device art Aeon has no right to ship.
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                StrapLooks.all.forEach { l ->
                    val on = l.id == look.id
                    Box(
                        Modifier
                            .size(if (on) 30.dp else 24.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(l.bandTop, l.bandBottom)))
                            .border(if (on) 2.dp else 1.dp, if (on) C.Teal else C.Hairline, CircleShape)
                            .semantics { contentDescription = l.label }
                            .clickable { lookId = l.id; store.saveStrapLook(l.id) }
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.l))
        Hairline()
        Row2(
            "Last sync",
            status?.lastGoodSyncMs?.let {
                SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(it))
            } ?: "not yet",
        )
        Spacer(Modifier.height(Space.m))
        when (d.state) {
            is BleHrState.Live -> GlassButton("Stop live heart rate", d.stop, Modifier.fillMaxWidth(), primary = false)
            is BleHrState.Scanning -> GlassButton("Stop looking", d.stop, Modifier.fillMaxWidth(), primary = false)
            is BleHrState.Connecting -> GlassButton("Stop", d.stop, Modifier.fillMaxWidth(), primary = false)
            else -> GlassButton(
                d.name?.let { "Connect to $it" } ?: "Find my strap",
                d.connect,
                Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The controls, what the strap reported, and the settings that stay in Zepp. One column, so You can
 * place the Health Connect card above it and still keep one rhythm between cards.
 */
@Composable
fun DeviceControls(status: SyncStatus?, modifier: Modifier = Modifier) {
    val d = rememberDev()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.cardGap)) {
        AeonCard(tint = C.Teal) {
            Label("Heart rate broadcast")
            Spacer(Modifier.height(Space.s))
            Text(
                "The strap sending heart rate over the standard Bluetooth profile is the same link Aeon " +
                    "reads, so this switch is Aeon's own connection to it.",
                style = T.body, color = C.TextSoft,
            )
            Spacer(Modifier.height(Space.l))
            Hairline()
            Spacer(Modifier.height(Space.m))
            Text("Find my strap", style = T.bodyStrong, color = C.Text)
            Spacer(Modifier.height(Space.xs))
            // The one thing this cannot do is buzz, and saying so is the whole point of the row.
            Text(
                "Scans for the strap and connects, so you can tell whether it is in range and awake. It " +
                    "cannot make the strap buzz: the strap does not declare the standard alert service, and " +
                    "the buzz it does have is on Zepp's own protocol.",
                style = T.caption, color = C.Dim,
            )
            Spacer(Modifier.height(Space.s))
            GlassButton("Look for the strap", d.scan, Modifier.fillMaxWidth(), primary = false)
            if (d.probe != null) {
                Spacer(Modifier.height(Space.s))
                Text(d.probe!!, style = T.caption, color = C.Dim)
            }
            Spacer(Modifier.height(Space.l))
            Hairline()
            Spacer(Modifier.height(Space.m))
            Text("Forget this strap", style = T.bodyStrong, color = C.Text)
            Spacer(Modifier.height(Space.xs))
            Text(
                "Aeon forgets the strap on this phone only. Nothing changes on the strap and nothing changes in Zepp.",
                style = T.caption, color = C.Dim,
            )
            Spacer(Modifier.height(Space.s))
            GlassButton(
                "Forget on this phone",
                d.forget,
                Modifier.fillMaxWidth(),
                primary = false,
                enabled = d.name != null,
            )
        }

        AeonCard(tint = C.Teal) {
            Label("What the strap reports")
            Spacer(Modifier.height(Space.s))
            if (d.services.isEmpty()) {
                Text(
                    "Not read yet. Connect once and Aeon lists the services the strap declared, as the device reported them.",
                    style = T.body, color = C.TextSoft,
                )
            } else {
                Text(
                    "Services this strap declared when Aeon last connected" +
                        (if (d.servicesAt > 0) ", " + SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(d.servicesAt)) else "") + ".",
                    style = T.caption, color = C.Dim,
                )
                Spacer(Modifier.height(Space.s))
                d.services.forEachIndexed { i, u ->
                    if (i > 0) Hairline()
                    val name = serviceName(u)
                    // Known standard services carry their short number, which is meaningful. A
                    // vendor service Aeon has not identified is described, never printed as a raw
                    // 128-bit identifier on a screen a stranger is meant to read.
                    Row2(name, if (name == VENDOR) "not identified" else shortUuid(u))
                }
            }
        }

        AeonCard(tint = C.Teal) {
            Label("Settings that stay in Zepp")
            Spacer(Modifier.height(Space.s))
            Text(
                "Health monitor, workout detection and alarm are settings Zepp writes to the strap over its own " +
                    "protocol. Aeon speaks only the standard Bluetooth profiles, so it cannot reach them, and they " +
                    "are not shown here rather than shown as controls that do nothing.",
                style = T.body, color = C.TextSoft,
            )
            Spacer(Modifier.height(Space.s))
            Text(
                "Heart rate zones are not in that list: the strap has no zone setting at all, so Aeon computes the " +
                    "zones itself from your heart rate. They are on the Health screen, labelled as Aeon's calculation.",
                style = T.caption, color = C.Dim,
            )
        }
    }
}

/**
 * The strap, drawn rather than photographed.
 *
 * There is no licensed product image to use, and borrowing Zepp's or Amazfit's photography is not an
 * option, so this is Aeon's own representation of the device: a band across the frame with the module
 * sitting on it, a soft light behind it, and the sensor mark taking the live colour when the link is
 * up. It is a drawing of the geometry the app already knows about, not a photograph of anyone's
 * product.
 */
@Composable
private fun StrapHero(live: Boolean, look: StrapLook) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(172.dp)
            .clip(SmoothCornerShape(Radius.media))
            .background(
                Brush.radialGradient(
                    listOf(C.Teal.copy(alpha = if (live) 0.18f else 0.09f), Color.Transparent),
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(132.dp).padding(horizontal = 6.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val bandH = h * 0.20f
            val bandTop = h * 0.46f
            // A soft ground shadow, so the device sits on something instead of floating in the card.
            drawOval(
                brush = Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(cx, bandTop + bandH * 2.4f),
                    radius = w * 0.42f,
                ),
                topLeft = Offset(w * 0.06f, bandTop + bandH * 0.9f),
                size = Size(w * 0.88f, bandH * 3.0f),
            )
            // The band, tapering into the module rather than running as one flat bar.
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(look.bandTop, look.bandBottom),
                    startY = bandTop,
                    endY = bandTop + bandH,
                ),
                topLeft = Offset(w * 0.02f, bandTop),
                size = Size(w * 0.96f, bandH),
                cornerRadius = CornerRadius(bandH / 2f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(w * 0.08f, bandTop + bandH * 0.14f),
                size = Size(w * 0.84f, bandH * 0.14f),
                cornerRadius = CornerRadius(bandH * 0.07f),
            )
            // The module: a body with a face on it. The face is what makes it read as a device.
            val modW = w * 0.235f
            val modH = h * 0.62f
            val modLeft = cx - modW / 2f
            val modTop = (h - modH) / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(look.moduleTop, look.moduleBottom),
                    startY = modTop,
                    endY = modTop + modH,
                ),
                topLeft = Offset(modLeft, modTop),
                size = Size(modW, modH),
                cornerRadius = CornerRadius(modH * 0.30f),
            )
            // The face: darker than the body, inset, with its own thin rim.
            val faceInset = modW * 0.13f
            val faceTop = modTop + modH * 0.13f
            val faceW = modW - faceInset * 2f
            val faceH = modH * 0.46f
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.42f),
                topLeft = Offset(modLeft + faceInset, faceTop),
                size = Size(faceW, faceH),
                cornerRadius = CornerRadius(modH * 0.14f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.07f),
                topLeft = Offset(modLeft + faceInset, faceTop),
                size = Size(faceW, faceH),
                cornerRadius = CornerRadius(modH * 0.14f),
                style = Stroke(1.2f),
            )
            // Specular along the module's top edge, the way a curved body catches light.
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(modLeft + modW * 0.16f, modTop + modH * 0.05f),
                size = Size(modW * 0.68f, modH * 0.045f),
                cornerRadius = CornerRadius(modH * 0.03f),
            )
            // The sensor mark, the one thing on this drawing that moves.
            drawCircle(
                color = if (live) C.Teal else C.Dim.copy(alpha = 0.65f),
                radius = modH * 0.075f,
                center = Offset(cx, modTop + modH * 0.79f),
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

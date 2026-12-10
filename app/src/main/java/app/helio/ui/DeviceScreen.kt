package app.helio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.helio.R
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
    val vendorChars: List<String>,
    val vendorCharsAt: Long,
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
    var vendorChars by remember { mutableStateOf(BleHr.chars(ctx)) }
    var vendorCharsAt by remember { mutableStateOf(BleHr.charsAt(ctx)) }
    // A connect writes battery, services and the remembered device, so the section re-reads them when
    // the link state changes rather than showing what was true when the page opened.
    LaunchedEffect(state) {
        last = BleHr.lastDevice(ctx)
        battery = BleHr.cachedBattery(ctx)
        services = BleHr.services(ctx)
        servicesAt = BleHr.servicesAt(ctx)
        vendorChars = BleHr.chars(ctx)
        vendorCharsAt = BleHr.charsAt(ctx)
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
        vendorChars = emptyList()
        Unit
    }
    return Dev(
        name = last?.name,
        batteryPercent = battery?.percent,
        batteryAt = battery?.atMs,
        services = services,
        servicesAt = servicesAt,
        vendorChars = vendorChars,
        vendorCharsAt = vendorCharsAt,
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
    // The six colourways the strap is sold in, all wrist loops. The names are the colourway in
    // words, because a person picks "Haze Blue", not a hex value or an index.
    val all = listOf(
        StrapLook("green", "Helio Loop, Green", Color(0xFF3E6B4F), Color(0xFF1F3A2B), Color(0xFF4A5567), Color(0xFF232B39)),
        StrapLook("black", "Helio Loop, Black", Color(0xFF2A2D33), Color(0xFF0B0D10), Color(0xFF3E4249), Color(0xFF1B1E23)),
        StrapLook("gray", "Helio Loop, Gray", Color(0xFFBEC3C8), Color(0xFF7C838B), Color(0xFF4A5567), Color(0xFF232B39)),
        StrapLook("blue", "Helio Loop, Blue", Color(0xFF35578C), Color(0xFF16294A), Color(0xFF4A5567), Color(0xFF232B39)),
        StrapLook("haze", "Helio Loop, Haze Blue", Color(0xFF9BB0C2), Color(0xFF5B7288), Color(0xFF4A5567), Color(0xFF232B39)),
        StrapLook("ink", "Helio Loop, Ink Green", Color(0xFF2B4C43), Color(0xFF12241F), Color(0xFF4A5567), Color(0xFF232B39)),
    )
    /** Green, because that is the one on his wrist. */
    const val DEFAULT = "green"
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
    var lookId by remember { mutableStateOf(store.strapLook() ?: StrapLooks.DEFAULT) }
    val look = StrapLooks.byId(lookId)
    AeonCard(modifier, tint = C.Teal, hero = true) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            StrapPhotoHero()
            Spacer(Modifier.height(Space.l))
            // Short label, and the explanation under it. The old fallback was the sentence "No
            // strap remembered yet" drawn at title size, which ran out of room and ellipsised to
            // "No strap remembere...": a truncation reads as a bug, not as a narrow screen.
            Text(
                d.name ?: "No strap yet",
                style = T.title, color = C.Text, maxLines = 2, overflow = TextOverflow.Clip,
            )
            Spacer(Modifier.height(Space.xs))
            if (d.name == null) {
                Text(
                    "Nothing paired with Aeon on this phone.",
                    style = T.caption, color = C.Dim,
                )
                Spacer(Modifier.height(Space.xs))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(connectionLabel(d.state), style = T.body, color = connectionTone(d.state))
                Text("  \u00b7  ", style = T.body, color = C.Dim)
                BatteryBar(d.batteryPercent, width = 30.dp, height = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    d.batteryPercent?.let { "$it%" } ?: "not provided",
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
            // The colourway picker lived here. It chose between six drawn loops; with Amazfit's own
            // photograph of the strap in the hero it changed nothing on screen, and a control that
            // does nothing is worse than one that is not there. The stored choice is untouched, so
            // the picker comes back the moment there is a photograph per colourway to switch between.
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

        if (d.vendorChars.isNotEmpty()) {
            AeonCard(tint = C.Teal) {
                Label("Vendor services, read-only")
                Spacer(Modifier.height(Space.s))
                Text(
                    "What the strap's own services declared when Aeon last connected" +
                        (if (d.vendorCharsAt > 0) ", " + SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(d.vendorCharsAt)) else "") +
                        ". Aeon sends nothing to them, reads nothing from them, and does not authenticate against them.",
                    style = T.caption, color = C.Dim,
                )
                Spacer(Modifier.height(Space.s))
                // Plain lines on purpose: this is an inventory for a person to read out, so the
                // identifiers are shown as the device gave them rather than prettified.
                d.vendorChars.forEach { line ->
                    Text(line, style = T.caption.copy(fontSize = 10.sp, lineHeight = 13.sp), color = C.TextSoft)
                    Spacer(Modifier.height(2.dp))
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
/**
 * The strap at hero scale, art directed rather than placed.
 *
 * One direction: a studio sweep. The photograph stands in a pool of neutral light on a dark sweep,
 * with a floor reflection under it that fades into the ground, and the whole thing arrives as the
 * product being set down: it rises through a mask from the bottom, settles, and stops.
 *
 * The motion is the styling, not a trick on top of it. It runs once each time this screen is
 * composed, takes 1.8 seconds, and settles on a still frame. Leaving the You tab disposes this
 * content, so coming back composes it again and the entrance replays; nothing moves while the screen
 * sits idle, so it costs no frames and no battery once it has finished.
 */
@Composable
private fun StrapPhotoHero() {
    val motion = LocalMotion.current
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!motion) entrance.snapTo(1f) else entrance.animateTo(1f, tween(1800, easing = Ease.out))
    }
    val v = entrance.value
    val strap = painterResource(R.drawable.helio_strap)
    Box(
        Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(SmoothCornerShape(Radius.media))
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF222933),
                    0.58f to Color(0xFF161B22),
                    1f to Color(0xFF10141A),
                )
            )
            .clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        // The pool of light the product stands in. Neutral studio light: a white pool on a dark
        // sweep, not a coloured glow behind the object.
        Canvas(Modifier.fillMaxSize()) {
            drawOval(
                brush = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.21f * v), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    radius = size.width * 0.56f,
                ),
                topLeft = Offset(size.width * 0.04f, size.height * 0.04f),
                size = Size(size.width * 0.92f, size.height * 0.84f),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = strap,
                contentDescription = "Amazfit Helio Strap",
                modifier = Modifier
                    .height(238.dp)
                    .aspectRatio(1f)
                    .drawWithContent {
                        clipRect(top = size.height * (1f - v)) { this@drawWithContent.drawContent() }
                    }
                    .graphicsLayer {
                        val s = 0.95f + 0.05f * v
                        scaleX = s
                        scaleY = s
                        alpha = 0.35f + 0.65f * v
                        translationY = (1f - v) * 16.dp.toPx()
                    },
            )
            // The floor: a contact shadow, not a mirrored copy.
            //
            // A mirror of a dark object on a dark sweep does not read as a reflection, it reads as
            // a dark rectangle with hard edges, because the copy is darker than the ground it is
            // drawn on. That is what the seam was. Weight comes from a shadow that tightens where
            // the strap meets the surface, so this is a tight contact shadow with a soft ambient
            // one under it, and no copy of the strap.
            Box(Modifier.height(56.dp).fillMaxWidth()) {
                Canvas(Modifier.fillMaxSize()) {
                    // Ambient: wide, soft, low.
                    drawOval(
                        brush = Brush.radialGradient(
                            listOf(Color.Black.copy(alpha = 0.42f * v), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.34f),
                            radius = size.width * 0.34f,
                        ),
                        topLeft = Offset(size.width * 0.18f, size.height * 0.02f),
                        size = Size(size.width * 0.64f, size.height * 0.64f),
                    )
                    // Contact: tight and darker, right where the band touches the sweep.
                    drawOval(
                        brush = Brush.radialGradient(
                            listOf(Color.Black.copy(alpha = 0.62f * v), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.26f),
                            radius = size.width * 0.19f,
                        ),
                        topLeft = Offset(size.width * 0.30f, size.height * 0.06f),
                        size = Size(size.width * 0.40f, size.height * 0.34f),
                    )
                }
            }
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

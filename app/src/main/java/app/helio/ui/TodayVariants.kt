package app.helio.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.helio.data.DailyMetrics
import app.helio.data.SyncStatus
import app.helio.domain.Readiness
import app.helio.domain.ReadinessModel
import app.helio.domain.Stats
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln

/**
 * Design variants of Today, for him to choose between. A debug switch picks one; the shipped screen
 * is variant zero and stays untouched.
 *
 * Each variant carries its own palette constants rather than going through the app's tokens. That is
 * deliberate: the point of these four is to find out which treatment he wants, and building a token
 * layer first would mean migrating two hundred call sites for a design that might lose. The winning
 * variant is what gets migrated afterwards, once.
 *
 * What every variant shares, so the only variable is the treatment: the same day, the same three
 * equal rings in the same structure, the same five destinations, and no metric that has no value.
 */
enum class TodayVariant(val label: String, val mode: String) {
    SHIPPED("Shipped", ""),
    A_FIELD_DARK("A", "Field, dark"),
    B_FIELD_LIGHT("B", "Field, light"),
    C_REFERENCE("C", "Reference, light"),
    D_MONO_DARK("D", "Mono, dark"),
    D_MONO_LIGHT("D", "Mono, light"),
    E_EDITORIAL_LIGHT("E", "Editorial, light"),
    E_EDITORIAL_DARK("E", "Editorial, dark"),
    F_GLASS_DARK("F", "Glass, dark"),
    F_GLASS_LIGHT("F", "Glass, light"),
}

/**
 * Read once per process from a global setting, the same way the surface style already is, so one
 * build can be captured every way and the shipped path is what runs when the setting is absent.
 */
@Composable
fun rememberTodayVariant(): TodayVariant {
    val ctx = LocalContext.current
    return remember(ctx) {
        runCatching {
            val i = Settings.Global.getInt(ctx.contentResolver, "aeon_today_variant", 0)
            TodayVariant.entries.getOrElse(i) { TodayVariant.SHIPPED }
        }.getOrDefault(TodayVariant.SHIPPED)
    }
}

/** One variant's palette. Every colour a variant screen uses comes from here, never from C. */
data class VPal(
    val bg: Color,
    val card: Color,
    val text: Color,
    val soft: Color,
    val dim: Color,
    val accent: Color,
    val track: Color,
    val rim: Color,
    val heroTop: Color,
    val heroBottom: Color,
    val negative: Color,
    val light: Boolean,
    /** The reference variant puts the primary control in a black disc over the stat row. */
    val floatingControl: Boolean = false,
    val shadow: Boolean = false,
    /** Editorial sets its numbers in a serif, which is most of what makes a page read as a page. */
    val serifDisplay: Boolean = false,
    /** Editorial draws rules instead of cards: no fill, no radius, a hairline above and below. */
    val hairlineRules: Boolean = false,
    /** Glass fills with a translucent white over a colour bloom, with a one-pixel rim catching it. */
    val glassCards: Boolean = false,
)

/**
 * The palette for one variant. Field moves its wash with readiness: warm ember when the body is
 * under strain, cool mineral when it is not, and it never passes through grey on the way, because a
 * desaturated midpoint is what makes a state-driven gradient look broken rather than calm.
 */
fun paletteFor(v: TodayVariant, readiness: Int?): VPal {
    val low = (readiness ?: 60) < 60
    return when (v) {
        TodayVariant.SHIPPED, TodayVariant.A_FIELD_DARK -> VPal(
            bg = Color(0xFF070A10), card = Color(0xFF131A25), text = Color(0xFFF2F5F9),
            soft = Color(0xFFC2CBD9), dim = Color(0xFF8A93A3), accent = Color(0xFF4DF0B0),
            track = Color(0xFF262B38), rim = Color(0x1FFFFFFF),
            // Not a tint. The wash is the direction, so it has to be visible crossing the card at
            // thumbnail size: ember at the top left, mineral at the bottom right, never through grey.
            heroTop = if (low) Color(0xFF7A2230) else Color(0xFF6E2A1C),
            heroBottom = if (low) Color(0xFF0B2540) else Color(0xFF0E3F35),
            negative = Negative, light = false,
        )
        TodayVariant.B_FIELD_LIGHT -> VPal(
            bg = Color(0xFFF1F3F7), card = Color(0xFFFFFFFF), text = Color(0xFF0E1420),
            soft = Color(0xFF3A4252), dim = Color(0xFF77808F), accent = Color(0xFF0E9E76),
            track = Color(0xFFE3E7EE), rim = Color(0x14000000),
            heroTop = if (low) Color(0xFFFFB48C) else Color(0xFFFFCBA8),
            heroBottom = if (low) Color(0xFFC9D6FF) else Color(0xFFA8E7D2),
            negative = Negative, light = true,
        )
        TodayVariant.C_REFERENCE -> VPal(
            bg = Color(0xFFEDEDEF), card = Color(0xFFFFFFFF), text = Color(0xFF14161A),
            soft = Color(0xFF3C414B), dim = Color(0xFF8A8F98), accent = Color(0xFF14161A),
            track = Color(0xFFE8E8EA), rim = Color(0x0F000000),
            heroTop = Color(0xFFFFB486), heroBottom = Color(0xFFFF5C7A),
            negative = Negative, light = true,
            floatingControl = true, shadow = true,
        )
        TodayVariant.D_MONO_DARK -> VPal(
            bg = Color(0xFF06070A), card = Color(0xFF0D0F14), text = Color(0xFFF4F6F9),
            soft = Color(0xFFB9C0CB), dim = Color(0xFF767E8B), accent = Color(0xFF4DF0B0),
            track = Color(0xFF1B1F27), rim = Color(0x16FFFFFF),
            heroTop = Color(0xFF06070A), heroBottom = Color(0xFF06070A),
            negative = Negative, light = false, hairlineRules = true,
        )
        TodayVariant.D_MONO_LIGHT -> VPal(
            bg = Color(0xFFF7F8FA), card = Color(0xFFFFFFFF), text = Color(0xFF0C1016),
            soft = Color(0xFF39404C), dim = Color(0xFF7C8493), accent = Color(0xFF0E7C5A),
            track = Color(0xFFE6E9EF), rim = Color(0x10000000),
            heroTop = Color(0xFFF7F8FA), heroBottom = Color(0xFFF7F8FA),
            negative = Negative, light = true, hairlineRules = true,
        )
        // Editorial: warm paper, ink, one burnt accent, and no card fills at all. The hierarchy is
        // type size and hairlines, so a section is a rule and a headline rather than a box.
        TodayVariant.E_EDITORIAL_LIGHT -> VPal(
            bg = Color(0xFFFBFAF7), card = Color(0xFFFBFAF7), text = Color(0xFF14110E),
            soft = Color(0xFF4A443C), dim = Color(0xFF8B837A), accent = Color(0xFFB4451F),
            track = Color(0xFFE5E0D8), rim = Color(0x1F14110E),
            heroTop = Color(0xFFFBFAF7), heroBottom = Color(0xFFFBFAF7),
            negative = Negative, light = true,
            serifDisplay = true, hairlineRules = true,
        )
        TodayVariant.E_EDITORIAL_DARK -> VPal(
            bg = Color(0xFF12100E), card = Color(0xFF12100E), text = Color(0xFFF6F2EB),
            soft = Color(0xFFC6BDB2), dim = Color(0xFF8C8378), accent = Color(0xFFE8763A),
            track = Color(0xFF2B2723), rim = Color(0x26F6F2EB),
            heroTop = Color(0xFF12100E), heroBottom = Color(0xFF12100E),
            negative = Negative, light = false,
            serifDisplay = true, hairlineRules = true,
        )
        // Glass: the card is a pane over a coloured bloom, so the page has depth without any card
        // being opaque. The rim is what stops it reading as a flat translucent rectangle.
        TodayVariant.F_GLASS_DARK -> VPal(
            bg = Color(0xFF05070C), card = Color(0x12FFFFFF), text = Color(0xFFF6F8FB),
            soft = Color(0xFFC7CFDB), dim = Color(0xFF8B95A4), accent = Color(0xFF6BF3C0),
            track = Color(0x22FFFFFF), rim = Color(0x44FFFFFF),
            heroTop = Color(0x2EFFFFFF), heroBottom = Color(0x0AFFFFFF),
            negative = Negative, light = false, glassCards = true,
        )
        TodayVariant.F_GLASS_LIGHT -> VPal(
            bg = Color(0xFFE7ECF5), card = Color(0x5CFFFFFF), text = Color(0xFF0B0F16),
            soft = Color(0xFF333B48), dim = Color(0xFF6C7686), accent = Color(0xFF0E9E76),
            track = Color(0x1A0B0F16), rim = Color(0x99FFFFFF),
            heroTop = Color(0xA6FFFFFF), heroBottom = Color(0x59FFFFFF),
            negative = Negative, light = true, glassCards = true,
        )
    }
}

/**
 * The page's own background. Glass gets a bloom behind everything, which is what the panes are
 * sampling; every other variant is a flat colour.
 */
private fun Modifier.pageBg(p: VPal): Modifier = if (p.glassCards) this.background(p.bg).drawBehind {
    drawRect(
        Brush.radialGradient(
            listOf(p.accent.copy(alpha = 0.55f), Color.Transparent),
            center = Offset(size.width * 0.12f, size.height * 0.02f),
            radius = size.width * 1.05f,
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFF5A6BFF).copy(alpha = if (p.light) 0.40f else 0.55f), Color.Transparent),
            center = Offset(size.width * 1.02f, size.height * 0.26f),
            radius = size.width * 1.00f,
        )
    )
} else this.background(p.bg)

/**
 * One card's surface, per variant. Editorial draws no card at all: a rule above and below, because
 * a page of rules reads as a document and a page of boxes reads as a dashboard. Glass is a
 * translucent fill with a rim. Everything else is the flat card it already was.
 */
private fun Modifier.vSurface(p: VPal, radius: Dp): Modifier = when {
    p.hairlineRules -> this.drawBehind {
        val h = 1.dp.toPx()
        drawRect(p.rim, topLeft = Offset.Zero, size = Size(size.width, h))
        drawRect(p.rim, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
    }
    p.glassCards -> this
        .clip(RoundedCornerShape(radius))
        .background(p.card)
        .border(1.dp, p.rim, RoundedCornerShape(radius))
    else -> this.clip(RoundedCornerShape(radius)).background(p.card)
}

/** The editorial face, bundled: a display serif with enough contrast to carry a page at 40sp. */
private val EditorialSerif = FontFamily(Font(app.helio.R.font.librebaskerville, weight = FontWeight.Normal))

/**
 * The one colour for a value below your usual, in every direction and both modes. A muted clay, far
 * enough from every accent in the set that a negative bar never reads as a second accent colour.
 */
private val Negative = Color(0xFFC0713F)

private fun fmtSteps(n: Int): String = "%,d".format(n)

private fun fmtSleep(m: Int?): String = if (m == null) "—" else "${m / 60}h ${m % 60}"

/**
 * The variant Today. Same sections in the same order as the shipped screen, drawn with the variant's
 * palette: hero with three equal rings, the stat chips, what moved readiness, then movement.
 */
@Composable
fun VariantToday(
    variant: TodayVariant,
    days: List<DailyMetrics>,
    status: SyncStatus?,
    missing: Set<String>,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val profile = LocalProfile.current
    val r = remember(days, profile) { ReadinessModel.compute(days, profile) }
    val sc = r as? Readiness.Scored
    val p = paletteFor(variant, sc?.score)
    val weekday = remember { SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val ink = if (p.light) p.text else p.text

    // The page background runs behind the status bar. Padding the whole column instead left a strip
    // of the app's own backdrop above a paper-coloured page, which read as a rendering fault.
    Column(Modifier.fillMaxSize().pageBg(p)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Today",
                    style = if (p.serifDisplay) T.display.copy(fontFamily = EditorialSerif) else T.display,
                    color = ink, maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${variant.label} · ${variant.mode} · $weekday",
                    style = T.caption, color = p.dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill(syncLabel(status?.state), p.dim)
        }
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HeroCard(variant, p, t, sc, go, onInfo, onScrollTop = { scope.launch { scroll.animateScrollTo(0) } })
                BreakdownCard(p, sc, onInfo)
                MovementCardVariant(p, days)
                Spacer(Modifier.height(150.dp))
            }
            // The bottom fade. A floating bar over scrolling content either dissolves what reaches it
            // or leaks words through itself, and a word legible through the bar is the one thing that
            // makes it look broken rather than deliberate. This runs from transparent to the page's
            // own colour at the very bottom edge, so content is gone before it is under the capsule,
            // whether or not the render effect applies. No pointer input, so taps pass through.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(
                        // Reaches the page colour well before the capsule's top edge, not at the very
                        // bottom: a ramp still at 50% where the bar begins leaves a word half-legible
                        // at the seam, which is the thing this is here to prevent.
                        Brush.verticalGradient(
                            0f to p.bg.copy(alpha = 0f),
                            0.26f to p.bg.copy(alpha = 0.30f),
                            0.54f to p.bg.copy(alpha = 0.95f),
                            1f to p.bg,
                        )
                    ),
            )
        }
    }
}

/**
 * The hero. Three equal rings, always three, always the same size: what changes between variants is
 * the surface they sit on, the weight of the arc, and whether a dot rides at the value.
 */
@Composable
private fun HeroCard(
    variant: TodayVariant,
    p: VPal,
    t: DailyMetrics?,
    sc: Readiness.Scored?,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
    onScrollTop: () -> Unit,
) {
    val radius = when {
        variant == TodayVariant.C_REFERENCE -> 28.dp
        p.glassCards -> 26.dp
        else -> Radius.card
    }
    val shape = RoundedCornerShape(radius)
    // The hero is the one surface that is always filled, because it carries the three numbers. Glass
    // fills it with a translucent gradient over the page bloom and a rim; editorial rules it off.
    val surface = when {
        p.hairlineRules -> Modifier.drawBehind {
            val h = 1.dp.toPx()
            drawRect(p.rim, topLeft = Offset.Zero, size = Size(size.width, h))
            drawRect(p.rim, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
        }
        p.glassCards -> Modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(p.heroTop, p.heroBottom)))
            .border(1.dp, p.rim, shape)
        // Diagonal, not vertical: a wash that only changes top to bottom reads as a tint, and the
        // field direction is a gradient crossing the card.
        else -> Modifier.clip(shape).background(Brush.linearGradient(listOf(p.heroTop, p.heroBottom)))
    }
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(surface)
                .padding(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!p.serifDisplay) {
                    Text("Today", style = T.label, color = if (p.light) p.soft else p.dim)
                }
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VRing(
                    (t?.sleepMinutes?.let { (it / 480f).coerceAtMost(1f) }), p,
                    fmtSleep(t?.sleepMinutes), "Sleep", Modifier.weight(1f),
                    onClick = { go(Tab.Sleep) }, onInfo = { onInfo("sleep") },
                )
                VRing(
                    sc?.score?.div(100f), p,
                    sc?.let { "${it.score}" } ?: "—", "Readiness", Modifier.weight(1f),
                    onClick = { go(Tab.Health) }, onInfo = { onInfo("readiness") },
                )
                VRing(
                    t?.strain?.let { (it / 21.0).toFloat() }, p,
                    t?.strain?.let { "%.1f".format(it) } ?: "—", "Strain", Modifier.weight(1f),
                    onClick = { go(Tab.Health) }, onInfo = { onInfo("strain") },
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VChip(p, "Sleep", fmtSleep(t?.sleepMinutes), Modifier.weight(1f))
                VChip(p, "Resting HR", t?.restingHr?.let { "$it" } ?: "—", Modifier.weight(1f), unit = "bpm")
                VChip(p, "Steps", t?.steps?.let { fmtSteps(it) } ?: "—", Modifier.weight(1f))
            }
            // The reference's control, and it does something: it is a scroll-to-top, which is the only
            // honest job for a primary control on a page that has no primary action. It sat at the
            // bottom centre of the card first, over the chips, and covered the resting heart rate:
            // a control that hides a value is worse than no control, so it moved below them.
            if (p.floatingControl) {
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .align(Alignment.End)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF14161A))
                        .semantics { contentDescription = "Back to top" }
                        .clickable(onClick = onScrollTop),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(15.dp)) {
                        val w = 2.dp.toPx()
                        drawLine(Color.White, Offset(size.width / 2, size.height), Offset(size.width / 2, 0f), w, StrokeCap.Round)
                        drawLine(Color.White, Offset(0f, size.height / 2), Offset(size.width / 2, 0f), w, StrokeCap.Round)
                        drawLine(Color.White, Offset(size.width, size.height / 2), Offset(size.width / 2, 0f), w, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

/** A ring in the variant's palette: same structure as the shipped one, heavier arc, dot at the value. */
@Composable
private fun VRing(
    fraction: Float?,
    p: VPal,
    centerText: String,
    caption: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onInfo: () -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val d = maxWidth
            Canvas(Modifier.fillMaxSize()) {
                val sw = (size.minDimension * 0.115f).coerceAtLeast(6.dp.toPx())
                val inset = sw / 2f
                val sz = Size(size.width - sw, size.height - sw)
                val arcColor = if (p.light && p.floatingControl) Color.White else p.accent
                val trackColor = if (p.light && p.floatingControl) Color(0x33FFFFFF) else p.track
                drawArc(trackColor, 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                val f = (fraction ?: 0f).coerceIn(0f, 1f)
                val sweep = 360f * f
                if (sweep > 1f) {
                    drawArc(arcColor, -90f, sweep, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                    val rad = Math.toRadians((-90f + sweep).toDouble())
                    val rr = sz.width / 2f
                    val head = Offset(
                        size.width / 2f + (rr * Math.cos(rad)).toFloat(),
                        size.height / 2f + (rr * Math.sin(rad)).toFloat(),
                    )
                    // The dot at the value, which every one of his references has.
                    drawCircle(arcColor, radius = sw * 0.62f, center = head)
                    drawCircle(if (p.light) Color.White else p.bg, radius = sw * 0.24f, center = head)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    caption, style = T.caption,
                    color = if (p.light) p.soft else p.dim, fontSize = 10.sp, maxLines = 1,
                )
                Text(
                    centerText, color = if (p.light) p.text else p.text,
                    fontSize = (d.value * 0.22f).coerceIn(14f, 26f).sp,
                    fontFamily = if (p.serifDisplay) EditorialSerif else FontFamily.Default,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-0.8).sp, maxLines = 1, softWrap = false,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(caption, style = T.caption, color = if (p.light) p.soft else p.dim, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Box(Modifier.clickable(onClick = onInfo)) { InfoDotPlaceholder(p) }
        }
    }
}

/** A small i in the variant's own ink, so the mark does not carry the shipped palette onto the card. */
@Composable
private fun InfoDotPlaceholder(p: VPal) {
    Box(
        Modifier.size(15.dp).clip(CircleShape).background(p.track),
        contentAlignment = Alignment.Center,
    ) {
        Text("i", style = T.caption, color = if (p.light) p.dim else p.soft, fontSize = 9.sp)
    }
}

@Composable
private fun VChip(p: VPal, label: String, value: String, modifier: Modifier = Modifier, unit: String = "") {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (p.light) Color(0x1AFFFFFF) else Color(0x14FFFFFF))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(value, style = T.bodyStrong, color = p.text, maxLines = 1)
            Text(label, style = T.caption, color = if (p.light) p.soft else p.dim, maxLines = 1, fontSize = 10.sp)
        }
        if (unit.isNotEmpty()) {
            Spacer(Modifier.width(3.dp))
            Text(unit, style = T.caption, color = if (p.light) p.soft else p.dim, fontSize = 9.sp)
        }
    }
}

/**
 * What moved readiness, from the model's own contributors. Only the inputs that actually fed the
 * score appear: on a night with no breathing rate and no skin temperature, two bars, not four. The
 * bar is each input's position against your own normal, 50 being normal, so the sign is real.
 */
@Composable
private fun BreakdownCard(p: VPal, sc: Readiness.Scored?, onInfo: (String) -> Unit) {
    val radius = if (p.floatingControl) 28.dp else Radius.card
    Column(
        Modifier
            .fillMaxWidth()
            .vSurface(p, radius)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("What moved your readiness", style = T.label, color = if (p.light) p.soft else p.dim)
            Spacer(Modifier.weight(1f))
            Box(Modifier.clickable { onInfo("readiness") }) { InfoDotPlaceholder(p) }
        }
        Spacer(Modifier.height(12.dp))
        if (sc == null) {
            Text("Not enough data for a breakdown yet.", style = T.body, color = if (p.light) p.soft else p.dim)
        } else {
            sc.contributors.forEach { (name, value) ->
                val signed = value - 50
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = T.body, color = p.text, modifier = Modifier.width(96.dp), maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.track)) {
                        val frac = (abs(signed) / 50f).coerceIn(0.04f, 1f)
                        Box(
                            Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .align(if (signed >= 0) Alignment.CenterStart else Alignment.CenterEnd)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (signed >= 0) p.accent else p.negative)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (signed >= 0) "+$signed" else "$signed",
                        style = T.caption, color = if (p.light) p.soft else p.dim,
                        textAlign = TextAlign.End, modifier = Modifier.width(34.dp), maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Movement, in the variant's palette: the day's steps and the week behind it. */
@Composable
private fun MovementCardVariant(p: VPal, days: List<DailyMetrics>) {
    val radius = if (p.floatingControl) 28.dp else Radius.card
    val week = remember(days) { days.take(7).reversed() }
    val peak = remember(week) { week.mapNotNull { it.steps }.maxOrNull() ?: 0 }
    val t = days.firstOrNull()
    Column(
        Modifier
            .fillMaxWidth()
            .vSurface(p, radius)
            .padding(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Movement", style = T.label, color = if (p.light) p.soft else p.dim)
            Spacer(Modifier.weight(1f))
            val avg = remember(week) { week.mapNotNull { it.steps }.takeIf { it.isNotEmpty() }?.average()?.toInt() }
            if (avg != null) Text("7-day avg ${fmtSteps(avg)}", style = T.caption, color = p.dim)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                t?.steps?.let { fmtSteps(it) } ?: "—",
                fontSize = 40.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.4).sp,
                fontFamily = if (p.serifDisplay) EditorialSerif else FontFamily.Default,
                color = p.text, maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text("steps today", style = T.caption, color = p.dim, modifier = Modifier.padding(bottom = 8.dp))
        }
        if (peak > 0) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().height(48.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                week.forEachIndexed { i, d ->
                    val frac = if (d.steps != null) d.steps.toFloat() / peak else 0f
                    val isToday = i == week.lastIndex
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(frac.coerceIn(0.05f, 1f))
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isToday) p.accent else p.track)
                        )
                    }
                }
            }
        }
    }
}

/** One line per variant, for the captions in the report. */
fun TodayVariant.intent(): String = when (this) {
    TodayVariant.SHIPPED -> "What shipped tonight."
    TodayVariant.A_FIELD_DARK -> "The card is the state: an ember-to-mineral wash that moves with readiness, one light numeral per ring, three chips, and a breakdown that explains the score."
    TodayVariant.B_FIELD_LIGHT -> "The same structure on white, with the wash as a real pastel gradient: the closest of the four to the references he sent."
    TodayVariant.C_REFERENCE -> "The reference taken literally: light grey page, white cards with shadows, a warm gradient hero, thick white arcs, and the floating circular control over the stat row."
    TodayVariant.D_MONO_DARK -> "No gradient anywhere. Hierarchy from type, weight and hairlines alone, with the accent used only in data. The control case for whether the wash was ever doing the work."
    TodayVariant.D_MONO_LIGHT -> "The mono treatment on white, which is the harder half: with no wash and no shadow, the type has to carry the whole card."
    TodayVariant.E_EDITORIAL_LIGHT -> "A page rather than a dashboard: warm paper, ink, serif numerals and hairline rules instead of cards, so the numbers are the only thing with weight."
    TodayVariant.E_EDITORIAL_DARK -> "The same document at night: the serif and the rules carry it, and the accent only marks data."
    TodayVariant.F_GLASS_DARK -> "The card as a pane over a coloured bloom: translucent fill, a rim that catches the light, and depth from the blur behind rather than a gradient on the card."
    TodayVariant.F_GLASS_LIGHT -> "Glass on a bright page, which is where it either works or turns to grey: the rim and the bloom have to hold the panes apart without any shadow."
}

/** Median of the inputs, exposed for the report's sanity check on the breakdown. */
internal fun medianOf(values: List<Double>): Double? = if (values.isEmpty()) null else Stats.median(values)

/** Log-HRV helper kept next to the model it mirrors, so a chart can plot the same quantity. */
internal fun logHrv(v: Double?): Double? = v?.let { ln(it) }

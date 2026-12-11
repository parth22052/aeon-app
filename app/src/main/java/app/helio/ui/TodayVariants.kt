package app.helio.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Six design directions for Today, for him to choose between. A debug switch picks one; the shipped
 * screen is entry zero and stays untouched.
 *
 * These are not six palettes. Each direction has a different hero element, a different order of
 * information and a different density, and the test of the set is that no two frames could be
 * swapped without the swap being obvious. The first set failed exactly that test: six treatments of
 * one composition. What every direction still shares, because it is not up for a vote: the three
 * equal rings, the same seeded day, no metric drawn that has no value, no explanatory sentence on
 * the surface, and no word legible under the nav capsule.
 *
 * Each direction carries its own palette constants rather than going through the app's tokens. That
 * is deliberate: the winner is what gets migrated to tokens afterwards, once.
 */
enum class VDir { SHIPPED, HERO, TILES, WEEK, RINGS, EDITORIAL, INSTRUMENT }

enum class TodayVariant(val label: String, val mode: String, val dir: VDir, val light: Boolean) {
    SHIPPED("Shipped", "", VDir.SHIPPED, false),
    HERO_DARK("1", "Hero, dark", VDir.HERO, false),
    HERO_LIGHT("1", "Hero, light", VDir.HERO, true),
    TILES_LIGHT("2", "Tiles, light", VDir.TILES, true),
    TILES_DARK("2", "Tiles, dark", VDir.TILES, false),
    WEEK_DARK("3", "Week, dark", VDir.WEEK, false),
    WEEK_LIGHT("3", "Week, light", VDir.WEEK, true),
    RINGS_DARK("4", "Rings, dark", VDir.RINGS, false),
    RINGS_LIGHT("4", "Rings, light", VDir.RINGS, true),
    EDITORIAL_LIGHT("5", "Editorial, light", VDir.EDITORIAL, true),
    EDITORIAL_DARK("5", "Editorial, dark", VDir.EDITORIAL, false),
    INSTRUMENT_DARK("6", "Instrument, dark", VDir.INSTRUMENT, false),
    INSTRUMENT_LIGHT("6", "Instrument, light", VDir.INSTRUMENT, true),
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

/** One direction's palette. Every colour a direction screen uses comes from here, never from C. */
data class VPal(
    val bg: Color,
    val card: Color,
    val text: Color,
    val soft: Color,
    val dim: Color,
    val accent: Color,
    val accent2: Color,
    val track: Color,
    val rim: Color,
    val heroTop: Color,
    val heroBottom: Color,
    val negative: Color,
    val light: Boolean,
)

/**
 * The one colour for a value below your usual, in every direction and both modes. A muted clay, far
 * enough from every accent in the set that a negative bar never reads as a second accent colour.
 */
private val Negative = Color(0xFFC0713F)

/** The editorial face, bundled: a display serif with enough contrast to carry a page at 40sp. */
private val EditorialSerif = FontFamily(Font(app.helio.R.font.librebaskerville, weight = FontWeight.Normal))

/** The technical face for the instrument direction. System mono, so digits never shift width. */
private val Mono = FontFamily.Monospace

fun paletteFor(v: TodayVariant, readiness: Int?): VPal {
    val low = (readiness ?: 60) < 60
    return when (v) {
        // The shipped screen never asks for a palette; the branch exists so this when is exhaustive
        // and a new direction cannot be added without deciding its colours.
        TodayVariant.SHIPPED -> VPal(
            bg = Color(0xFF070A10), card = Color(0xFF131A25), text = Color(0xFFF2F5F9),
            soft = Color(0xFFC2CBD9), dim = Color(0xFF8A93A3), accent = Color(0xFF4DF0B0), accent2 = Color(0xFF5AA7FF),
            track = Color(0xFF262B38), rim = Color(0x1FFFFFFF),
            heroTop = Color(0xFF10362F), heroBottom = Color(0xFF1B2A46),
            negative = Negative, light = false,
        )
        // 1 HERO. A dark field behind the gauge, a light sheet under it. The hero is a drawn
        // gradient rather than a photograph: there is no photograph of his body to put there, and a
        // stock image would be inventing content, which is the one thing this app does not do.
        TodayVariant.HERO_DARK -> VPal(
            bg = Color(0xFF0A0E15), card = Color(0xFF121A24), text = Color(0xFFF4F7FB),
            soft = Color(0xFFC4CDDB), dim = Color(0xFF8B95A5), accent = Color(0xFF4DF0B0), accent2 = Color(0xFF5AA7FF),
            track = Color(0xFF1E2734), rim = Color(0x1FFFFFFF),
            heroTop = if (low) Color(0xFF5E1F2C) else Color(0xFF10362F),
            heroBottom = if (low) Color(0xFF14243E) else Color(0xFF1B2A46),
            negative = Negative, light = false,
        )
        TodayVariant.HERO_LIGHT -> VPal(
            bg = Color(0xFFF1F4F9), card = Color(0xFFFFFFFF), text = Color(0xFF0B1220),
            soft = Color(0xFF3A4252), dim = Color(0xFF77808F), accent = Color(0xFF0E9E76), accent2 = Color(0xFF3D7BFF),
            track = Color(0xFFE4E9F1), rim = Color(0x14000000),
            heroTop = if (low) Color(0xFFFFC9B4) else Color(0xFFA9E8D3),
            heroBottom = if (low) Color(0xFFC6D4FF) else Color(0xFFBFD8FF),
            negative = Negative, light = true,
        )
        // 2 TILES. Flat page, white cards, one accent per metric so the grid reads as instruments
        // rather than as eight identical boxes.
        TodayVariant.TILES_LIGHT -> VPal(
            bg = Color(0xFFF4F6FA), card = Color(0xFFFFFFFF), text = Color(0xFF0B1220),
            soft = Color(0xFF3A4252), dim = Color(0xFF78818F), accent = Color(0xFF0E9E76), accent2 = Color(0xFF3D7BFF),
            track = Color(0xFFE6EAF1), rim = Color(0x12000000),
            heroTop = Color(0xFFFFFFFF), heroBottom = Color(0xFFFFFFFF),
            negative = Negative, light = true,
        )
        TodayVariant.TILES_DARK -> VPal(
            bg = Color(0xFF080B11), card = Color(0xFF111823), text = Color(0xFFF2F5F9),
            soft = Color(0xFFC2CBD9), dim = Color(0xFF8892A2), accent = Color(0xFF4DF0B0), accent2 = Color(0xFF5AA7FF),
            track = Color(0xFF1E2531), rim = Color(0x16FFFFFF),
            heroTop = Color(0xFF111823), heroBottom = Color(0xFF111823),
            negative = Negative, light = false,
        )
        // 3 WEEK. The chart is the surface, so the page stays quiet and the bars carry the colour.
        TodayVariant.WEEK_DARK -> VPal(
            bg = Color(0xFF06090F), card = Color(0xFF0E141D), text = Color(0xFFF2F5F9),
            soft = Color(0xFFC2CBD9), dim = Color(0xFF8892A2), accent = Color(0xFF4DF0B0), accent2 = Color(0xFF6FA8FF),
            track = Color(0xFF1B222C), rim = Color(0x14FFFFFF),
            heroTop = Color(0xFF0E141D), heroBottom = Color(0xFF0E141D),
            negative = Negative, light = false,
        )
        TodayVariant.WEEK_LIGHT -> VPal(
            bg = Color(0xFFF7F8FB), card = Color(0xFFFFFFFF), text = Color(0xFF0B1220),
            soft = Color(0xFF3A4252), dim = Color(0xFF78818F), accent = Color(0xFF0E9E76), accent2 = Color(0xFF3D7BFF),
            track = Color(0xFFE6EAF1), rim = Color(0x12000000),
            heroTop = Color(0xFFFFFFFF), heroBottom = Color(0xFFFFFFFF),
            negative = Negative, light = true,
        )
        // 4 RINGS. One dark surface, one light sheet, and the rings floating in the gap between them.
        TodayVariant.RINGS_DARK -> VPal(
            bg = Color(0xFF05070C), card = Color(0xFF0A0F16), text = Color(0xFFF5F8FC),
            soft = Color(0xFFC2CBD9), dim = Color(0xFF8792A2), accent = Color(0xFF4DF0B0), accent2 = Color(0xFF5AA7FF),
            track = Color(0xFF202834), rim = Color(0x1AFFFFFF),
            heroTop = Color(0xFF10322B), heroBottom = Color(0xFF070B11),
            negative = Negative, light = false,
        )
        TodayVariant.RINGS_LIGHT -> VPal(
            bg = Color(0xFFEEF1F6), card = Color(0xFFFFFFFF), text = Color(0xFF0B1220),
            soft = Color(0xFF3A4252), dim = Color(0xFF78818F), accent = Color(0xFF0E9E76), accent2 = Color(0xFF3D7BFF),
            track = Color(0xFFE2E7EF), rim = Color(0x12000000),
            heroTop = Color(0xFFDCF2E9), heroBottom = Color(0xFFFFFFFF),
            negative = Negative, light = true,
        )
        // 5 EDITORIAL. Warm paper, ink, one burnt accent, and no card fills at all.
        TodayVariant.EDITORIAL_LIGHT -> VPal(
            bg = Color(0xFFFBFAF7), card = Color(0xFFFBFAF7), text = Color(0xFF14110E),
            soft = Color(0xFF4A443C), dim = Color(0xFF8B837A), accent = Color(0xFFB4451F), accent2 = Color(0xFFB4451F),
            track = Color(0xFFE5E0D8), rim = Color(0x1F14110E),
            heroTop = Color(0xFFFBFAF7), heroBottom = Color(0xFFFBFAF7),
            negative = Negative, light = true,
        )
        TodayVariant.EDITORIAL_DARK -> VPal(
            bg = Color(0xFF12100E), card = Color(0xFF12100E), text = Color(0xFFF6F2EB),
            soft = Color(0xFFC6BDB2), dim = Color(0xFF8C8378), accent = Color(0xFFE8763A), accent2 = Color(0xFFE8763A),
            track = Color(0xFF2B2723), rim = Color(0x26F6F2EB),
            heroTop = Color(0xFF12100E), heroBottom = Color(0xFF12100E),
            negative = Negative, light = false,
        )
        // 6 INSTRUMENT. Near black, one cold accent, no rounded decoration beyond the panel edge.
        TodayVariant.INSTRUMENT_DARK -> VPal(
            bg = Color(0xFF04070A), card = Color(0xFF0A0F14), text = Color(0xFFE8F2F0),
            soft = Color(0xFF9FB0AE), dim = Color(0xFF6E7F7D), accent = Color(0xFF38E8B0), accent2 = Color(0xFF7FE0FF),
            track = Color(0xFF16211F), rim = Color(0x1A38E8B0),
            heroTop = Color(0xFF0A0F14), heroBottom = Color(0xFF0A0F14),
            negative = Negative, light = false,
        )
        TodayVariant.INSTRUMENT_LIGHT -> VPal(
            bg = Color(0xFFEDF1F0), card = Color(0xFFFFFFFF), text = Color(0xFF0A1512),
            soft = Color(0xFF3A4A47), dim = Color(0xFF6F807D), accent = Color(0xFF0B8F6B), accent2 = Color(0xFF1E7FA8),
            track = Color(0xFFDDE5E3), rim = Color(0x14000000),
            heroTop = Color(0xFFFFFFFF), heroBottom = Color(0xFFFFFFFF),
            negative = Negative, light = true,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Shared helpers. Anything two directions use lives here; anything only one direction uses lives
// inside that direction, so a direction cannot quietly borrow another's shape.
// ---------------------------------------------------------------------------------------------

private fun fmtSteps(n: Int): String = "%,d".format(n)

private fun fmtSleep(m: Int?): String = if (m == null) "—" else "${m / 60}h ${m % 60}"

/** A gap in minutes, said the way a person says it: "18m", "1h 40m". */
private fun fmtGap(min: Int): String {
    val a = abs(min)
    return if (a < 60) "${a}m" else "${a / 60}h ${a % 60}m"
}

/** The score for each of the last seven days, newest first. Null where that day could not be scored. */
private fun readinessWeek(days: List<DailyMetrics>): List<Int?> =
    days.indices.take(7).map { i ->
        (ReadinessModel.compute(days.subList(i, days.size)) as? Readiness.Scored)?.score
    }

private fun weekAverage(days: List<DailyMetrics>): Int? {
    val s = readinessWeek(days).mapNotNull { it }
    return if (s.isEmpty()) null else s.average().roundToInt()
}

/** One true sentence about today, built only from numbers the app already has. */
private fun storyFor(t: DailyMetrics?, sc: Readiness.Scored?, avg: Int?, needMin: Int): String {
    val out = StringBuilder()
    if (sc == null) {
        out.append("Readiness is not scored yet.")
    } else {
        val d = avg?.let { sc.score - it }
        out.append(
            when {
                d == null || abs(d) < 2 -> "Readiness is ${sc.score}, level with your 7-day average."
                d > 0 -> "Readiness is ${sc.score}, $d above your 7-day average."
                else -> "Readiness is ${sc.score}, ${-d} below your 7-day average."
            }
        )
    }
    val m = t?.sleepMinutes
    if (m != null) {
        val diff = m - needMin
        out.append(' ').append(
            when {
                abs(diff) < 10 -> "You slept ${fmtSleep(m)}, about your usual night."
                diff < 0 -> "You slept ${fmtSleep(m)}, ${fmtGap(diff)} short of your ${needMin / 60}h need."
                else -> "You slept ${fmtSleep(m)}, ${fmtGap(diff)} past your ${needMin / 60}h need."
            }
        )
    }
    return out.toString()
}

/** The frame's own label, so every capture says which direction and which mode it is. */
@Composable
private fun FrameTag(v: TodayVariant, p: VPal, weekday: String, align: TextAlign = TextAlign.End) {
    Text(
        "${v.label} · ${v.mode} · $weekday",
        style = T.caption, color = p.dim, fontSize = 10.sp, maxLines = 1,
        overflow = TextOverflow.Ellipsis, textAlign = align,
    )
}

/**
 * The bottom fade. A floating bar over scrolling content either dissolves what reaches it or leaks
 * words through itself, and a word legible through the bar is the one thing that makes it look
 * broken rather than deliberate. It runs from transparent to the page's own colour well before the
 * capsule's top edge, so content is gone before it is under the bar, whether or not the render
 * effect applies. No pointer input, so taps pass through.
 */
@Composable
private fun BottomFade(color: Color, height: Dp = 200.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0f to color.copy(alpha = 0f),
                    0.26f to color.copy(alpha = 0.30f),
                    0.54f to color.copy(alpha = 0.95f),
                    1f to color,
                )
            )
    )
}

/** A tiny ring, used where a direction needs a mark small enough to sit beside a number. */
@Composable
private fun MiniRing(frac: Float?, color: Color, track: Color, size: Dp = 16.dp, stroke: Dp = 2.dp) {
    Canvas(Modifier.size(size)) {
        val sw = stroke.toPx()
        val inset = sw / 2f
        val sz = Size(this.size.width - sw, this.size.height - sw)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
        val f = (frac ?: 0f).coerceIn(0f, 1f)
        if (f > 0.01f) drawArc(color, -90f, 360f * f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** A seven-point line. Nulls break the line rather than being drawn as zero. */
@Composable
private fun Spark(values: List<Double?>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val v = values.filterNotNull()
        if (v.size < 2) return@Canvas
        val lo = v.minOrNull() ?: return@Canvas
        val hi = v.maxOrNull() ?: lo
        val span = (hi - lo).takeIf { it > 0.0001 } ?: 1.0
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        var started = false
        var last = Offset.Zero
        values.forEachIndexed { i, raw ->
            if (raw == null) { started = false; return@forEachIndexed }
            val x = stepX * i
            val y = (size.height - ((raw - lo) / span * size.height).toFloat()).coerceIn(0f, size.height)
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
            last = Offset(x, y)
        }
        drawPath(path, color, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, radius = 2.2.dp.toPx(), center = last)
    }
}

/** A hairline. The only separator the editorial and instrument directions use. */
@Composable
private fun Rule(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** A dash where there is no value, never a sentence. */
private fun orDash(s: String?): String = s ?: "—"

// ---------------------------------------------------------------------------------------------
// The dispatcher. One place that decides which composition a variant index means, so the enum and
// the screens cannot drift apart.
// ---------------------------------------------------------------------------------------------

@Composable
fun VariantToday(
    variant: TodayVariant,
    days: List<DailyMetrics>,
    status: SyncStatus?,
    missing: Set<String>,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val profile = LocalProfile.current
    val r = remember(days, profile) { ReadinessModel.compute(days, profile) }
    val sc = r as? Readiness.Scored
    val p = paletteFor(variant, sc?.score)
    val weekday = remember { SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()) }
    val week = remember(days) { readinessWeek(days) }
    val avg = remember(days) { weekAverage(days) }
    when (variant.dir) {
        VDir.HERO -> HeroDirection(variant, p, days, sc, avg, weekday, profile.sleepNeedMin, go, onInfo)
        VDir.TILES -> TilesDirection(variant, p, days, sc, avg, weekday, go, onInfo)
        VDir.WEEK -> WeekDirection(variant, p, days, week, avg, weekday, go, onInfo)
        VDir.RINGS -> RingsDirection(variant, p, days, sc, weekday, go, onInfo)
        VDir.EDITORIAL -> EditorialDirection(variant, p, days, sc, avg, weekday, profile.sleepNeedMin, onInfo)
        VDir.INSTRUMENT -> InstrumentDirection(variant, p, days, sc, weekday, onInfo)
        VDir.SHIPPED -> Unit
    }
}

// ---------------------------------------------------------------------------------------------
// 1 HERO. The reference structure: a full bleed field at the top with a greeting written over it,
// one large gauge on that field, three glass pills straddling the seam, and a sheet below carrying
// the day's story. The hero is drawn, not photographed, because there is no photograph of his body
// to put there and a stock image would be inventing content.
// ---------------------------------------------------------------------------------------------

@Composable
private fun HeroDirection(
    v: TodayVariant,
    p: VPal,
    days: List<DailyMetrics>,
    sc: Readiness.Scored?,
    avg: Int?,
    weekday: String,
    needMin: Int,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(415.dp)) {
                HeroField(p, Modifier.fillMaxSize(), scrimTo = p.bg)
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 22.dp)) {
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.fillMaxWidth()) {
                            FrameTag(v, p, weekday, TextAlign.Start)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Good morning, Parth",
                                fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                                color = p.text, letterSpacing = (-0.4).sp, maxLines = 1,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(weekday, style = T.caption, color = p.soft.copy(alpha = 0.75f), maxLines = 1)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Gauge(sc?.score, p, 210.dp)
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
            // The sheet. background(shape) rather than clip(), so the pills that straddle the seam
            // are not cut off by the sheet's own rounded corner.
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset(y = (-26).dp)
                    .background(p.bg, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(9.dp))
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(p.track)
                )
                Spacer(Modifier.height(6.dp))
                // The three pills, sitting on the seam between the field and the sheet.
                Row(
                    Modifier.fillMaxWidth().offset(y = (-44).dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HeroPill(
                        p, PillIconKind.MOON, fmtSleep(t?.sleepMinutes), "Sleep", Modifier.weight(1f),
                    ) { go(Tab.Sleep) }
                    HeroPill(
                        p, PillIconKind.HEART, orDash(sc?.score?.toString()), "Readiness", Modifier.weight(1f),
                    ) { go(Tab.Health) }
                    HeroPill(
                        p, PillIconKind.FOOT,
                        t?.strain?.let { "%.1f".format(it) } ?: "—", "Strain", Modifier.weight(1f),
                    ) { go(Tab.Health) }
                }
                Spacer(Modifier.height(6.dp))
                SleepStages(p, t)
                Spacer(Modifier.height(20.dp))
                Text(
                    storyFor(t, sc, avg, needMin),
                    style = T.body, color = p.soft, lineHeight = 22.sp,
                )
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HeroStat(p, "HRV", t?.hrvMs?.let { "${it.roundToInt()}" } ?: "—", "ms", Modifier.weight(1f)) { onInfo("hrv") }
                    HeroStat(p, "Resting HR", t?.restingHr?.let { "$it" } ?: "—", "bpm", Modifier.weight(1f)) { onInfo("rhr") }
                }
                Spacer(Modifier.height(160.dp))
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

/** The gauge: one arc, the score inside it, and nothing else. */
@Composable
private fun Gauge(score: Int?, p: VPal, d: Dp) {
    Box(Modifier.size(d), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 13.dp.toPx()
            val inset = sw / 2f
            val sz = Size(size.width - sw, size.height - sw)
            drawArc(p.track.copy(alpha = 0.45f), 130f, 280f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
            val f = (score?.let { it / 100f } ?: 0f).coerceIn(0f, 1f)
            if (f > 0.01f) {
                val sweep = 280f * f
                drawArc(
                    Brush.linearGradient(listOf(p.accent2, p.accent), start = Offset(0f, 0f), end = Offset(size.width, size.height)),
                    130f, sweep, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round),
                )
                val rad = Math.toRadians((130f + sweep).toDouble())
                val rr = sz.width / 2f
                val head = Offset(
                    size.width / 2f + (rr * cos(rad)).toFloat(),
                    size.height / 2f + (rr * sin(rad)).toFloat(),
                )
                drawCircle(p.accent, sw * 0.60f, head)
                drawCircle(p.bg, sw * 0.22f, head)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "READINESS", fontSize = 10.sp, letterSpacing = 1.6.sp,
                color = p.soft.copy(alpha = 0.85f), fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
            Text(
                orDash(score?.toString()), fontSize = 64.sp, lineHeight = 68.sp,
                fontWeight = FontWeight.Light, color = p.text, letterSpacing = (-2.4).sp, maxLines = 1,
            )
            Text("/ 100", fontSize = 11.sp, color = p.dim, maxLines = 1)
        }
    }
}

/** One glass pill on the seam: a drawn mark, a number, a caption. */
@Composable
private fun HeroPill(p: VPal, icon: PillIconKind, value: String, caption: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(p.card.copy(alpha = if (p.light) 0.88f else 0.82f))
            .border(1.dp, p.rim, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillIcon(icon, p.accent, 17.dp)
        Spacer(Modifier.width(7.dp))
        Column {
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1, softWrap = false)
            Text(caption, fontSize = 9.sp, color = p.dim, maxLines = 1)
        }
    }
}

/** The night as one bar, then the three stages that have a length. No legend word salad. */
@Composable
private fun SleepStages(p: VPal, t: DailyMetrics?) {
    val deep = t?.deepMin
    val light = t?.lightMin
    val rem = t?.remMin
    val total = listOfNotNull(deep, light, rem).sum()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep stages", style = T.label, color = p.dim)
            Spacer(Modifier.weight(1f))
            Text(total.takeIf { it > 0 }?.let { fmtGap(it) } ?: "—", style = T.caption, color = p.dim, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(p.track),
        ) {
            if (total > 0) {
                val dW = (deep ?: 0).toFloat() / total
                val lW = (light ?: 0).toFloat() / total
                val rW = (rem ?: 0).toFloat() / total
                Box(Modifier.weight(dW.coerceAtLeast(0.001f)).fillMaxHeight().background(p.accent2))
                Box(Modifier.weight(lW.coerceAtLeast(0.001f)).fillMaxHeight().background(p.accent.copy(alpha = 0.45f)))
                Box(Modifier.weight(rW.coerceAtLeast(0.001f)).fillMaxHeight().background(p.accent))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            StageKey(p, "Deep", deep)
            StageKey(p, "Light", light)
            StageKey(p, "REM", rem)
        }
    }
}

@Composable
private fun StageKey(p: VPal, label: String, min: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = T.caption, color = p.dim, maxLines = 1)
        Spacer(Modifier.width(5.dp))
        Text(min?.let { fmtGap(it) } ?: "—", style = T.caption, color = p.soft, maxLines = 1)
    }
}

/** A plain two-line stat with the reason one tap away. */
@Composable
private fun HeroStat(p: VPal, label: String, value: String, unit: String, modifier: Modifier = Modifier, onInfo: () -> Unit) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = T.caption, color = p.dim, maxLines = 1)
            Spacer(Modifier.width(5.dp))
            Box(Modifier.clickable(onClick = onInfo)) { MiniRing(null, p.dim, p.track, 12.dp, 1.dp) }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = T.metric, fontSize = 30.sp, color = p.text, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(unit, style = T.caption, color = p.dim, modifier = Modifier.padding(bottom = 5.dp), maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 2 TILES. No hero at all. A compact score strip, then a grid of tiles that each carry one number
// with its own seven-day shape, then a trend. The question it answers is "what are all my numbers
// right now", so it is the densest of the six on purpose.
// ---------------------------------------------------------------------------------------------

private data class Delta(val text: String, val good: Boolean)

private fun deltaOf(today: Double?, prev: List<Double?>, fmt: String = "%.1f", lowerBetter: Boolean = false): Delta? {
    val pv = prev.filterNotNull()
    if (today == null || pv.isEmpty()) return null
    val d = today - pv.average()
    if (abs(d) < 0.05) return Delta("level", true)
    return Delta((if (d > 0) "+" else "−") + fmt.format(abs(d)), if (lowerBetter) d < 0 else d > 0)
}

@Composable
private fun TilesDirection(
    v: TodayVariant,
    p: VPal,
    days: List<DailyMetrics>,
    sc: Readiness.Scored?,
    avg: Int?,
    weekday: String,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val scroll = rememberScrollState()
    // Oldest first, so a sparkline reads left to right like a week.
    val week = remember(days) { days.take(7).reversed() }
    val scoreDelta = sc?.let { s -> avg?.let { a -> if (s.score == a) Delta("level", true) else Delta((if (s.score > a) "+" else "−") + abs(s.score - a), s.score > a) } }
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Today", style = T.title, color = p.text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                FrameTag(v, p, weekday)
            }
            Spacer(Modifier.height(14.dp))

            // The score strip. One number, its unit, and what it did against the week.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.card)
                    .border(1.dp, p.rim, RoundedCornerShape(20.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "READINESS", fontSize = 10.sp, letterSpacing = 1.4.sp,
                        color = p.dim, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            orDash(sc?.score?.toString()), fontSize = 42.sp, lineHeight = 46.sp,
                            fontWeight = FontWeight.Bold, color = p.text, letterSpacing = (-1.6).sp, maxLines = 1,
                        )
                        Text("/100", style = T.caption, color = p.dim, modifier = Modifier.padding(bottom = 7.dp, start = 4.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        scoreDelta?.let { "${it.text} vs your 7-day average" } ?: "—",
                        style = T.caption, color = if (scoreDelta?.good == false) p.negative else p.dim, maxLines = 1,
                    )
                }
                MiniRing(sc?.score?.div(100f), p.accent, p.track, 52.dp, 5.dp)
            }
            Spacer(Modifier.height(12.dp))

            // The grid. Two by two, then a three-up row of the remaining numbers.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    p, "HRV", orDash(t?.hrvMs?.roundToInt()?.toString()), "ms",
                    week.map { it.hrvMs }, p.accent,
                    deltaOf(t?.hrvMs, week.dropLast(1).map { it.hrvMs }),
                    Modifier.weight(1f),
                ) { onInfo("hrv") }
                MetricTile(
                    p, "Resting HR", orDash(t?.restingHr?.toString()), "bpm",
                    week.map { it.restingHr?.toDouble() }, p.accent2,
                    deltaOf(t?.restingHr?.toDouble(), week.dropLast(1).map { it.restingHr?.toDouble() }, "%.0f", lowerBetter = true),
                    Modifier.weight(1f),
                ) { onInfo("rhr") }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    p, "Sleep", fmtSleep(t?.sleepMinutes), "",
                    week.map { it.sleepMinutes?.toDouble() }, p.accent,
                    deltaOf(t?.sleepMinutes?.toDouble(), week.dropLast(1).map { it.sleepMinutes?.toDouble() }, "%.0f"),
                    Modifier.weight(1f),
                ) { go(Tab.Sleep) }
                MetricTile(
                    p, "Steps", t?.steps?.let { fmtSteps(it) } ?: "—", "",
                    week.map { it.steps?.toDouble() }, p.accent2,
                    deltaOf(t?.steps?.let { it / 1000.0 }, week.dropLast(1).map { d -> d.steps?.let { it / 1000.0 } }, "%.1f"),
                    Modifier.weight(1f),
                ) { go(Tab.Health) }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallTile(p, "SpO₂", t?.spo2Pct?.let { "${it.roundToInt()}%" } ?: "—", Modifier.weight(1f)) { onInfo("spo2") }
                SmallTile(p, "Breathing", t?.respRate?.let { "%.1f".format(it) } ?: "—", Modifier.weight(1f)) { onInfo("breathing") }
                SmallTile(p, "Strain", t?.strain?.let { "%.1f".format(it) } ?: "—", Modifier.weight(1f)) { go(Tab.Health) }
            }
            Spacer(Modifier.height(12.dp))

            // The trend. The tiles say where you are; this says which way it is going.
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.card)
                    .border(1.dp, p.rim, RoundedCornerShape(20.dp)).padding(16.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Heart rate variability", style = T.label, color = p.soft, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Text("7 days", style = T.caption, color = p.dim, maxLines = 1)
                }
                Spacer(Modifier.height(14.dp))
                Spark(week.map { it.hrvMs }, p.accent, Modifier.fillMaxWidth().height(64.dp))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    val hv = week.mapNotNull { it.hrvMs }
                    Text(hv.minOrNull()?.let { "low %.0f".format(it) } ?: "—", style = T.caption, color = p.dim, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Text(hv.maxOrNull()?.let { "high %.0f".format(it) } ?: "—", style = T.caption, color = p.dim, maxLines = 1)
                }
            }
            Spacer(Modifier.height(170.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

@Composable
private fun MetricTile(
    p: VPal,
    label: String,
    value: String,
    unit: String,
    series: List<Double?>,
    tint: Color,
    delta: Delta?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .border(1.dp, p.rim, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The mark: a tinted square holding a ring at the value. No icon font, no borrowed set.
            Box(
                Modifier.size(26.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { MiniRing(0.72f, tint, tint.copy(alpha = 0.28f), 13.dp, 2.dp) }
            Spacer(Modifier.weight(1f))
            if (delta != null) {
                Text(
                    delta.text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    color = if (delta.good) p.dim else p.negative, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold,
                color = p.text, letterSpacing = (-0.8).sp, maxLines = 1, softWrap = false,
            )
            if (unit.isNotEmpty()) {
                Text(unit, style = T.caption, color = p.dim, modifier = Modifier.padding(bottom = 4.dp, start = 3.dp))
            }
        }
        Text(label, style = T.caption, color = p.dim, maxLines = 1)
        Spacer(Modifier.height(10.dp))
        Spark(series, tint, Modifier.fillMaxWidth().height(26.dp))
    }
}

@Composable
private fun SmallTile(p: VPal, label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .border(1.dp, p.rim, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(label, style = T.caption, color = p.dim, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1, softWrap = false)
    }
}

// ---------------------------------------------------------------------------------------------
// 3 WEEK. The week is the hero. One large chart of seven daily readiness scores, today filled, an
// average line across it, a range control above and four plain rows below. The question it answers
// is "how is this week going", which none of the other five lead with.
// ---------------------------------------------------------------------------------------------

@Composable
private fun WeekDirection(
    v: TodayVariant,
    p: VPal,
    days: List<DailyMetrics>,
    week: List<Int?>,
    avg: Int?,
    weekday: String,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    val chrono = remember(week) { week.reversed() }
    val labels = remember(days) { days.take(7).reversed().map { dayLabel(it.day) } }
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("This week", style = T.title, color = p.text, maxLines = 1)
                    Spacer(Modifier.height(2.dp))
                    Text("Readiness, seven days", style = T.caption, color = p.dim, maxLines = 1)
                }
                FrameTag(v, p, weekday)
            }
            Spacer(Modifier.height(18.dp))
            Segmented(p, listOf("Week", "Month", "Year"), 0)
            Spacer(Modifier.height(26.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        orDash(avg?.toString()), fontSize = 40.sp, lineHeight = 44.sp,
                        fontWeight = FontWeight.Bold, color = p.text, letterSpacing = (-1.4).sp, maxLines = 1,
                    )
                    Text("avg", style = T.caption, color = p.dim, modifier = Modifier.padding(bottom = 7.dp, start = 5.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${chrono.filterNotNull().minOrNull() ?: 0} to ${chrono.filterNotNull().maxOrNull() ?: 0}",
                    style = T.caption, color = p.dim, maxLines = 1,
                )
            }
            Spacer(Modifier.height(14.dp))

            Box(Modifier.fillMaxWidth().height(210.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val n = chrono.size.coerceAtLeast(1)
                    val slot = size.width / n
                    val barW = slot * 0.46f
                    val base = size.height
                    // The average line, drawn under the bars so a bar always wins where they cross.
                    avg?.let {
                        val y = base - (it / 100f) * (base - 6.dp.toPx())
                        var x = 0f
                        while (x < size.width) {
                            drawLine(p.dim.copy(alpha = 0.55f), Offset(x, y), Offset((x + 6.dp.toPx()).coerceAtMost(size.width), y), 1.dp.toPx())
                            x += 11.dp.toPx()
                        }
                    }
                    chrono.forEachIndexed { i, s ->
                        val cx = slot * i + slot / 2f
                        val isToday = i == chrono.lastIndex
                        if (s == null) {
                            drawLine(p.track, Offset(cx - barW / 2, base - 2.dp.toPx()), Offset(cx + barW / 2, base - 2.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                        } else {
                            val h = (s / 100f) * (base - 6.dp.toPx())
                            val top = base - h
                            if (isToday) {
                                drawRoundRect(
                                    Brush.verticalGradient(listOf(p.accent2, p.accent), startY = top, endY = base),
                                    topLeft = Offset(cx - barW / 2, top), size = Size(barW, h),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2.6f),
                                )
                            } else {
                                drawRoundRect(
                                    p.track, topLeft = Offset(cx - barW / 2, top), size = Size(barW, h),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2.6f),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                labels.forEachIndexed { i, l ->
                    Text(
                        l, style = T.caption, fontSize = 10.sp, maxLines = 1,
                        color = if (i == labels.lastIndex) p.text else p.dim,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(26.dp))
            WeekRow(p, "Sleep a night", avgOf(days) { it.sleepMinutes?.toDouble() }?.let { fmtSleep(it.roundToInt()) } ?: "—", "7 days")
            WeekRow(p, "Resting heart rate", avgOf(days) { it.restingHr?.toDouble() }?.let { "%.0f".format(it) } ?: "—", "bpm")
            WeekRow(p, "Steps a day", avgOf(days) { it.steps?.toDouble() }?.let { fmtSteps(it.roundToInt()) } ?: "—", "7 days")
            WeekRow(p, "Breathing", avgOf(days) { it.respRate }?.let { "%.1f".format(it) } ?: "—", "/min")
            WeekRow(p, "Strain", avgOf(days) { it.strain }?.let { "%.1f".format(it) } ?: "—", "0-21")
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Open Health", style = T.bodyStrong, color = p.accent, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Box(Modifier.clickable { onInfo("readiness") }) { MiniRing(null, p.dim, p.track, 13.dp, 1.dp) }
            }
            Spacer(Modifier.height(170.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

private fun avgOf(days: List<DailyMetrics>, pick: (DailyMetrics) -> Double?): Double? {
    val v = days.take(7).mapNotNull(pick)
    return if (v.isEmpty()) null else v.average()
}

private fun dayLabel(day: String): String = runCatching {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day)?.let { SimpleDateFormat("EEE", Locale.getDefault()).format(it) }
}.getOrNull() ?: "—"

@Composable
private fun Segmented(p: VPal, items: List<String>, selected: Int) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(p.track).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items.forEachIndexed { i, s ->
            Text(
                s, style = T.label, fontSize = 12.sp, maxLines = 1,
                color = if (i == selected) p.text else p.dim,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (i == selected) p.card else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun WeekRow(p: VPal, label: String, value: String, unit: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = T.body, color = p.soft, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(value, style = T.value, color = p.text, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(unit, style = T.caption, color = p.dim, maxLines = 1)
        }
        Rule(p.rim)
    }
}

// ---------------------------------------------------------------------------------------------
// 4 RINGS. His three equal rings, kept exactly as they are, but composed the way the references
// compose a hero: one dark surface, the rings large and central with their labels and values inside
// them, and a sheet sitting above that surface with the breakdown on it. This is the direction that
// has to prove the rings can look premium without being dropped into a card.
// ---------------------------------------------------------------------------------------------

@Composable
private fun RingsDirection(
    v: TodayVariant,
    p: VPal,
    days: List<DailyMetrics>,
    sc: Readiness.Scored?,
    weekday: String,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().height(510.dp)) {
                HeroField(p, Modifier.fillMaxSize(), scrimTo = p.card)
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Today", style = T.label, color = p.dim, maxLines = 1)
                        Spacer(Modifier.weight(1f))
                        FrameTag(v, p, weekday)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigRing(
                            p, t?.sleepMinutes?.let { (it / 480f).coerceAtMost(1f) },
                            fmtSleep(t?.sleepMinutes), "Sleep", Modifier.weight(1f),
                        ) { go(Tab.Sleep) }
                        BigRing(
                            p, sc?.score?.div(100f), orDash(sc?.score?.toString()), "Readiness", Modifier.weight(1f),
                        ) { go(Tab.Health) }
                        BigRing(
                            p, t?.strain?.let { (it / 21.0).toFloat() },
                            t?.strain?.let { "%.1f".format(it) } ?: "—", "Strain", Modifier.weight(1f),
                        ) { go(Tab.Health) }
                    }
                    Spacer(Modifier.height(26.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Text(
                            sc?.phase?.replaceFirstChar { it.uppercase() } ?: "—",
                            style = T.caption, color = p.dim, maxLines = 1,
                        )
                    }
                    Spacer(Modifier.weight(0.55f))
                }
            }
            // The sheet. It is a lighter surface than the field above it, with its own top edge, so
            // the two layers have a real boundary instead of one flat page with rings on it.
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset(y = (-36).dp)
                    .background(p.card, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.align(Alignment.CenterHorizontally).size(width = 40.dp, height = 4.dp)
                        .clip(CircleShape).background(p.track)
                )
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("What moved readiness", style = T.label, color = p.soft, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.clickable { onInfo("readiness") }) { MiniRing(null, p.dim, p.track, 13.dp, 1.dp) }
                }
                Spacer(Modifier.height(16.dp))
                if (sc == null) {
                    Text("—", style = T.metric, color = p.dim, maxLines = 1)
                } else {
                    sc.contributors.forEach { (name, value) ->
                        ContributorRow(p, name, value)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Rule(p.rim)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp).clickable { go(Tab.Health) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Health", style = T.bodyStrong, color = p.accent, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Text("${sc?.contributors?.size ?: 0} inputs", style = T.caption, color = p.dim, maxLines = 1)
                }
                Rule(p.rim)
                Spacer(Modifier.height(180.dp))
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

/** One ring, large, with its value and its label inside the circle. */
@Composable
private fun BigRing(p: VPal, frac: Float?, value: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().aspectRatio(1f).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 10.dp.toPx()
            val inset = sw / 2f
            val sz = Size(size.width - sw, size.height - sw)
            drawArc(p.track.copy(alpha = 0.55f), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
            val f = (frac ?: 0f).coerceIn(0f, 1f)
            if (f > 0.01f) {
                drawArc(
                    Brush.linearGradient(listOf(p.accent, p.accent2), start = Offset(0f, 0f), end = Offset(size.width, size.height)),
                    -90f, 360f * f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                value, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Light,
                color = p.text, letterSpacing = (-0.6).sp, maxLines = 1, softWrap = false,
            )
            Text(label, fontSize = 8.sp, color = p.dim, maxLines = 1)
        }
    }
}

@Composable
private fun ContributorRow(p: VPal, name: String, value: Int) {
    val signed = value - 50
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = T.body, color = p.soft, modifier = Modifier.width(96.dp), maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.track)) {
            val frac = (abs(signed) / 50f).coerceIn(0.05f, 1f)
            Box(
                Modifier.fillMaxWidth(frac).fillMaxHeight()
                    .align(if (signed >= 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (signed >= 0) p.accent else p.negative)
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            if (signed >= 0) "+$signed" else "$signed",
            style = T.caption, color = p.dim, textAlign = TextAlign.End,
            modifier = Modifier.width(34.dp), maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// 5 EDITORIAL. Type led, single column, no cards at all. The numbers are the only thing with weight
// and a hairline is the only separator. It reads as a page rather than a dashboard.
// ---------------------------------------------------------------------------------------------

@Composable
private fun EditorialDirection(
    v: TodayVariant,
    p: VPal,
    days: List<DailyMetrics>,
    sc: Readiness.Scored?,
    avg: Int?,
    weekday: String,
    needMin: Int,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val scroll = rememberScrollState()
    val date = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date()) }
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding()
                .padding(horizontal = 26.dp),
        ) {
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    date.uppercase(Locale.getDefault()), fontSize = 10.sp, letterSpacing = 1.8.sp,
                    color = p.dim, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                FrameTag(v, p, weekday)
            }
            Spacer(Modifier.height(30.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    orDash(sc?.score?.toString()),
                    fontFamily = EditorialSerif, fontSize = 96.sp, lineHeight = 100.sp,
                    color = p.text, maxLines = 1,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.padding(bottom = 18.dp)) {
                    Text("readiness", fontFamily = EditorialSerif, fontStyle = FontStyle.Italic, fontSize = 16.sp, color = p.soft, maxLines = 1)
                    Text(
                        avg?.let { "seven-day average $it" } ?: "—",
                        fontSize = 10.sp, letterSpacing = 0.6.sp, color = p.dim, maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Rule(p.rim)
            EditRow(p, "Heart rate variability", orDash(t?.hrvMs?.roundToInt()?.toString()), "ms")
            EditRow(p, "Resting heart rate", orDash(t?.restingHr?.toString()), "bpm")
            EditRow(p, "Sleep", fmtSleep(t?.sleepMinutes), "")
            EditRow(p, "Oxygen saturation", orDash(t?.spo2Pct?.roundToInt()?.toString()), "%")
            EditRow(p, "Breathing", orDash(t?.respRate?.let { "%.1f".format(it) }), "/min")
            Spacer(Modifier.height(26.dp))
            Text(
                storyFor(t, sc, avg, needMin),
                fontFamily = EditorialSerif, fontSize = 19.sp, lineHeight = 30.sp, color = p.text,
            )
            Spacer(Modifier.height(26.dp))
            Rule(p.rim)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text("The night", fontFamily = EditorialSerif, fontSize = 26.sp, color = p.text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text(
                    bedWake(t),
                    fontSize = 11.sp, letterSpacing = 0.6.sp, color = p.dim, maxLines = 1,
                )
            }
            Spacer(Modifier.height(14.dp))
            NightLine(p, t)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                StageKey(p, "Deep", t?.deepMin)
                StageKey(p, "Light", t?.lightMin)
                StageKey(p, "REM", t?.remMin)
                StageKey(p, "Awake", t?.awakeMin)
            }
            Spacer(Modifier.height(190.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

@Composable
private fun EditRow(p: VPal, label: String, value: String, unit: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.Bottom) {
            Text(value, fontFamily = EditorialSerif, fontSize = 27.sp, lineHeight = 30.sp, color = p.text, maxLines = 1)
            if (unit.isNotEmpty()) {
                Text(unit, fontSize = 11.sp, color = p.dim, modifier = Modifier.padding(bottom = 4.dp, start = 4.dp), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Text(
                label, fontSize = 10.sp, letterSpacing = 1.2.sp, color = p.dim,
                fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
        }
        Rule(p.rim)
    }
}

/** A night drawn as one line of stage blocks, the way a hypnogram reads at a glance. */
@Composable
private fun NightLine(p: VPal, t: DailyMetrics?) {
    val total = listOfNotNull(t?.deepMin, t?.lightMin, t?.remMin, t?.awakeMin).sum()
    Row(Modifier.fillMaxWidth().height(20.dp)) {
        if (total <= 0) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(p.track))
        } else {
            listOf(
                (t?.lightMin ?: 0) to p.accent.copy(alpha = 0.35f),
                (t?.deepMin ?: 0) to p.accent2,
                (t?.remMin ?: 0) to p.accent,
                (t?.awakeMin ?: 0) to p.dim.copy(alpha = 0.45f),
            ).forEach { (m, c) ->
                if (m > 0) Box(Modifier.weight(m.toFloat()).fillMaxHeight().background(c))
            }
        }
    }
}

private fun bedWake(t: DailyMetrics?): String {
    fun hm(min: Int?): String? = min?.let { m ->
        val mm = m % 1440
        "%02d:%02d".format(mm / 60, mm % 60)
    }
    val b = hm(t?.bedMinute)
    val w = hm(t?.wakeMinute)
    return if (b != null && w != null) "$b — $w" else "—"
}

// ---------------------------------------------------------------------------------------------
// 6 INSTRUMENT. Dark, technical, mono. Rings with tick marks, a scale with a needle, and a readout
// table where every number sits on the same grid. Closer to a gauge cluster than to a phone app.
// ---------------------------------------------------------------------------------------------

@Composable
private fun InstrumentDirection(
    v: TodayVariant,
    p: VPal,
    days: List<DailyMetrics>,
    sc: Readiness.Scored?,
    weekday: String,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding()
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "AEON / TODAY", fontFamily = Mono, fontSize = 10.sp, letterSpacing = 2.sp,
                    color = p.dim, maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                FrameTag(v, p, weekday)
            }
            Spacer(Modifier.height(20.dp))

            // The panel. A faint grid behind the dials, so the surface reads as an instrument face.
            Box(Modifier.fillMaxWidth().height(280.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val step = 24.dp.toPx()
                    var x = 0f
                    while (x < size.width) {
                        drawLine(p.rim.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), 1f)
                        x += step
                    }
                    var y = 0f
                    while (y < size.height) {
                        drawLine(p.rim.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1f)
                        y += step
                    }
                }
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TickRing(
                        p, t?.sleepMinutes?.let { (it / 480f).coerceAtMost(1f) },
                        fmtSleep(t?.sleepMinutes), "SLEEP",
                    ) { onInfo("sleep") }
                    TickRing(p, sc?.score?.div(100f), orDash(sc?.score?.toString()), "READY") { onInfo("readiness") }
                    TickRing(
                        p, t?.strain?.let { (it / 21.0).toFloat() },
                        t?.strain?.let { "%.1f".format(it) } ?: "—", "STRAIN",
                    ) { onInfo("strain") }
                }
            }
            Spacer(Modifier.height(22.dp))

            // The scale: a plain 0-100 rule with a needle at the score.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("0", fontFamily = Mono, fontSize = 9.sp, color = p.dim, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).height(22.dp)) {
                    Canvas(Modifier.fillMaxSize()) {
                        val mid = size.height / 2f
                        drawLine(p.track, Offset(0f, mid), Offset(size.width, mid), 2.dp.toPx())
                        var x = 0f
                        while (x <= size.width) {
                            drawLine(p.dim.copy(alpha = 0.7f), Offset(x, mid - 5.dp.toPx()), Offset(x, mid + 5.dp.toPx()), 1.dp.toPx())
                            x += size.width / 10f
                        }
                        sc?.let {
                            val nx = size.width * (it.score / 100f).coerceIn(0f, 1f)
                            drawLine(p.accent, Offset(nx, mid - 9.dp.toPx()), Offset(nx, mid + 9.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                            drawCircle(p.accent, 3.dp.toPx(), Offset(nx, mid))
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text("100", fontFamily = Mono, fontSize = 9.sp, color = p.dim, maxLines = 1)
            }
            Spacer(Modifier.height(22.dp))

            // The readout. Every value on one right edge.
            ReadoutRow(p, "HRV", orDash(t?.hrvMs?.let { "%.0f".format(it) }), "ms")
            ReadoutRow(p, "RESTING HR", orDash(t?.restingHr?.toString()), "bpm")
            ReadoutRow(p, "SPO2", orDash(t?.spo2Pct?.let { "%.0f".format(it) }), "%")
            ReadoutRow(p, "BREATHING", orDash(t?.respRate?.let { "%.1f".format(it) }), "/min")
            ReadoutRow(p, "SLEEP", fmtSleep(t?.sleepMinutes), "h m")
            ReadoutRow(p, "STEPS", t?.steps?.let { fmtSteps(it) } ?: "—", "")
            ReadoutRow(p, "DEEP", t?.deepMin?.let { fmtGap(it) } ?: "—", "")
            ReadoutRow(p, "REM", t?.remMin?.let { fmtGap(it) } ?: "—", "")
            Spacer(Modifier.height(26.dp))
            Text(
                "SCORED ON ${sc?.contributors?.size ?: 0} INPUTS",
                fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.6.sp, color = p.dim, maxLines = 1,
            )
            Spacer(Modifier.height(190.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

/** A ring with sixty ticks around it: filled to the value, empty past it. */
@Composable
private fun TickRing(p: VPal, frac: Float?, value: String, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val f = (frac ?: 0f).coerceIn(0f, 1f)
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outer = size.minDimension / 2f - 1.dp.toPx()
                val inner = outer - 7.dp.toPx()
                val ticks = 60
                for (i in 0 until ticks) {
                    val a = Math.toRadians((-90f + 360f * i / ticks).toDouble())
                    val on = i.toFloat() / ticks <= f
                    val ca = cos(a).toFloat()
                    val sa = sin(a).toFloat()
                    drawLine(
                        if (on) p.accent else p.track,
                        Offset(cx + ca * inner, cy + sa * inner),
                        Offset(cx + ca * outer, cy + sa * outer),
                        (if (on) 1.6.dp else 1.2.dp).toPx(),
                        StrokeCap.Round,
                    )
                }
            }
            Text(
                value, fontFamily = Mono, fontSize = 17.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Medium, color = p.text, maxLines = 1, softWrap = false,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(label, fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.4.sp, color = p.dim, maxLines = 1)
    }
}

@Composable
private fun ReadoutRow(p: VPal, label: String, value: String, unit: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label, fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.4.sp,
                color = p.dim, maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(value, fontFamily = Mono, fontSize = 15.sp, color = p.text, maxLines = 1, softWrap = false)
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(unit, fontFamily = Mono, fontSize = 9.sp, color = p.dim, maxLines = 1)
            }
        }
        Rule(p.rim)
    }
}

/** One line per direction, for the report that goes with the frames. */
fun TodayVariant.intent(): String = when (this.dir) {
    VDir.SHIPPED -> "What shipped tonight."
    VDir.HERO -> "The reference structure built for Aeon: a full bleed field, a greeting over it, one large gauge, three pills on the seam, and a sheet with the day's story."
    VDir.TILES -> "No hero. A score strip, then a grid of tiles each with its own seven-day shape, then a trend. Dense and data first."
    VDir.WEEK -> "The week is the hero: seven daily readiness bars, today filled, an average line, a range control and four plain rows."
    VDir.RINGS -> "The three equal rings kept exactly as they are, large on a dark field with their values inside them, and the breakdown on a sheet above it."
    VDir.EDITORIAL -> "Type led and single column: serif numerals, hairline rules, no cards. A page you read rather than a dashboard you scan."
    VDir.INSTRUMENT -> "Dark and technical: tick marked rings, a ruled scale with a needle, mono figures and a readout table on one grid."
}

/**
 * The hero field. Not a gradient: four colour centres over a base, a fine grain so the surface does
 * not band at 1x, and a slow falloff into the sheet colour so the seam is a transition rather than a
 * line. Drawn rather than photographed, because there is no photograph of his body to put here and a
 * stock image would be inventing content in the one app whose claim is that it invents nothing.
 */
@Composable
private fun HeroField(p: VPal, modifier: Modifier, scrimTo: Color?) {
    val grain = remember {
        val w = 128
        val h = 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rnd = java.util.Random(11L)
        val px = IntArray(w * h)
        for (i in px.indices) {
            val a = rnd.nextInt(20)
            px[i] = (a shl 24) or 0x00FFFFFF
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        bmp.asImageBitmap()
    }
    val grainBrush = remember(grain) { ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated)) }
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(p.heroTop, p.heroBottom)))
        // A local bloom, so the four centres stay one expression each rather than four copies of a
        // radial gradient with the numbers changed.
        fun bloom(c: Color, a: Float, cx: Float, cy: Float, r: Float) {
            val centre = Offset(size.width * cx, size.height * cy)
            val radius = size.width * r
            drawCircle(
                Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), center = centre, radius = radius),
                radius = radius, center = centre,
            )
        }
        // Four centres, not two: a cool one top left, a second cool one right, a warm one low left,
        // and a specular near the top edge. Two centres read as a gradient with a second hue; the
        // fourth is what makes the surface look lit rather than filled.
        bloom(p.accent, if (p.light) 0.55f else 0.34f, 0.14f, 0.10f, 0.95f)
        bloom(p.accent2, if (p.light) 0.45f else 0.30f, 0.92f, 0.34f, 0.85f)
        bloom(p.negative, if (p.light) 0.20f else 0.15f, 0.10f, 0.78f, 0.75f)
        bloom(if (p.light) Color.White else p.text, if (p.light) 0.55f else 0.10f, 0.55f, -0.05f, 0.55f)
        drawRect(grainBrush)
        if (scrimTo != null) {
            drawRect(
                Brush.verticalGradient(
                    0.42f to Color.Transparent,
                    0.78f to scrimTo.copy(alpha = 0.72f),
                    1f to scrimTo,
                )
            )
        }
    }
}

private enum class PillIconKind { MOON, HEART, FOOT }

/**
 * Three marks, drawn as paths. No icon dependency, and no borrowed icon set: a moon for sleep, a
 * heart for readiness, a footprint for strain.
 */
@Composable
private fun PillIcon(kind: PillIconKind, color: Color, side: Dp) {
    Canvas(Modifier.size(side)) {
        val w = this.size.width
        val h = this.size.height
        when (kind) {
            PillIconKind.MOON -> {
                val r = w * 0.46f
                val outer = Path().apply { addOval(Rect(center = Offset(w * 0.5f, h * 0.5f), radius = r)) }
                val bite = Path().apply { addOval(Rect(center = Offset(w * 0.70f, h * 0.34f), radius = r * 0.90f)) }
                val moon = Path()
                moon.op(outer, bite, PathOperation.Difference)
                drawPath(moon, color)
            }
            PillIconKind.HEART -> {
                val heart = Path().apply {
                    moveTo(w * 0.50f, h * 0.88f)
                    cubicTo(w * 0.04f, h * 0.54f, w * 0.14f, h * 0.08f, w * 0.50f, h * 0.32f)
                    cubicTo(w * 0.86f, h * 0.08f, w * 0.96f, h * 0.54f, w * 0.50f, h * 0.88f)
                    close()
                }
                drawPath(heart, color)
            }
            PillIconKind.FOOT -> {
                drawOval(color, topLeft = Offset(w * 0.24f, h * 0.34f), size = Size(w * 0.44f, h * 0.58f))
                drawCircle(color, w * 0.085f, Offset(w * 0.34f, h * 0.20f))
                drawCircle(color, w * 0.075f, Offset(w * 0.50f, h * 0.13f))
                drawCircle(color, w * 0.065f, Offset(w * 0.65f, h * 0.17f))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The second screen. Each direction renders Sleep in its own idiom, from the same night, so the set
// can be judged as a system rather than as one pretty screen. Sleep is the hard test on purpose: it
// has a stage timeline, per-stage rows and a nightly number, so a direction that only works when the
// content happens to be one big score falls apart here.
// ---------------------------------------------------------------------------------------------

@Composable
fun VariantSleep(
    v: TodayVariant,
    days: List<DailyMetrics>,
    go: (Tab) -> Unit,
    onInfo: (String) -> Unit,
) {
    val t = days.firstOrNull()
    val p = paletteFor(v, null)
    val weekday = remember { SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()) }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            when (v.dir) {
                VDir.HERO -> SleepHero(v, p, days, t, weekday, onInfo)
                VDir.TILES -> SleepTiles(v, p, days, t, weekday, onInfo)
                VDir.WEEK -> SleepWeek(v, p, days, t, weekday, onInfo)
                VDir.RINGS -> SleepRings(v, p, t, weekday, onInfo)
                VDir.EDITORIAL -> SleepEditorial(v, p, days, t, weekday, onInfo)
                VDir.INSTRUMENT -> SleepInstrument(v, p, t, weekday, onInfo)
                VDir.SHIPPED -> Unit
            }
            Spacer(Modifier.height(170.dp))
        }
        Box(Modifier.align(Alignment.BottomCenter)) { BottomFade(p.bg) }
    }
}

private fun sleepFrac(m: Int?): Float? = m?.let { (it / 480f).coerceIn(0f, 1f) }

/** The night as one band of stage blocks. */
@Composable
private fun StageBand(p: VPal, t: DailyMetrics?, height: Dp = 16.dp) {
    val total = listOfNotNull(t?.lightMin, t?.deepMin, t?.remMin, t?.awakeMin).sum()
    Row(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2))) {
        if (total <= 0) {
            Box(Modifier.fillMaxWidth().fillMaxHeight().background(p.track))
        } else {
            listOf(
                (t?.lightMin ?: 0) to p.accent.copy(alpha = 0.40f),
                (t?.deepMin ?: 0) to p.accent2,
                (t?.remMin ?: 0) to p.accent,
                (t?.awakeMin ?: 0) to p.dim.copy(alpha = 0.45f),
            ).forEach { (m, c) ->
                if (m > 0) Box(Modifier.weight(m.toFloat()).fillMaxHeight().background(c))
            }
        }
    }
}

@Composable
private fun SleepHero(v: TodayVariant, p: VPal, days: List<DailyMetrics>, t: DailyMetrics?, weekday: String, onInfo: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().height(430.dp)) {
        HeroField(p, Modifier.fillMaxSize(), scrimTo = p.bg)
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text("Sleep", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                FrameTag(v, p, weekday)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("LAST NIGHT", fontSize = 10.sp, letterSpacing = 1.6.sp, color = p.soft.copy(alpha = 0.85f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    fmtSleep(t?.sleepMinutes), fontSize = 62.sp, lineHeight = 66.sp,
                    fontWeight = FontWeight.Light, color = p.text, letterSpacing = (-2.4).sp, maxLines = 1,
                )
                Text(bedWake(t), style = T.caption, color = p.soft.copy(alpha = 0.75f), maxLines = 1)
            }
            Spacer(Modifier.height(34.dp))
        }
    }
    Column(
        Modifier.fillMaxWidth().offset(y = (-26).dp).background(p.bg, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(9.dp))
        Box(Modifier.align(Alignment.CenterHorizontally).size(width = 40.dp, height = 4.dp).clip(CircleShape).background(p.track))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().offset(y = (-44).dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroPill(p, PillIconKind.MOON, t?.deepMin?.let { fmtGap(it) } ?: "—", "Deep", Modifier.weight(1f)) { onInfo("sleep") }
            HeroPill(p, PillIconKind.MOON, t?.lightMin?.let { fmtGap(it) } ?: "—", "Light", Modifier.weight(1f)) { onInfo("sleep") }
            HeroPill(p, PillIconKind.MOON, t?.remMin?.let { fmtGap(it) } ?: "—", "REM", Modifier.weight(1f)) { onInfo("sleep") }
        }
        Spacer(Modifier.height(4.dp))
        StageBand(p, t)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroStat(p, "Deep", t?.deepMin?.let { fmtGap(it) } ?: "—", "", Modifier.weight(1f)) { onInfo("sleep") }
            HeroStat(p, "REM", t?.remMin?.let { fmtGap(it) } ?: "—", "", Modifier.weight(1f)) { onInfo("sleep") }
        }
    }
}

@Composable
private fun SleepTiles(v: TodayVariant, p: VPal, days: List<DailyMetrics>, t: DailyMetrics?, weekday: String, onInfo: (String) -> Unit) {
    val week = remember(days) { days.take(7).reversed() }
    Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep", style = T.title, color = p.text, maxLines = 1)
            Spacer(Modifier.weight(1f))
            FrameTag(v, p, weekday)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.card).border(1.dp, p.rim, RoundedCornerShape(20.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LAST NIGHT", fontSize = 10.sp, letterSpacing = 1.4.sp, color = p.dim, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(fmtSleep(t?.sleepMinutes), fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, color = p.text, letterSpacing = (-1.6).sp, maxLines = 1)
                Text(bedWake(t), style = T.caption, color = p.dim, maxLines = 1)
            }
            MiniRing(sleepFrac(t?.sleepMinutes), p.accent, p.track, 52.dp, 5.dp)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricTile(p, "Deep", t?.deepMin?.let { fmtGap(it) } ?: "—", "", week.map { it.deepMin?.toDouble() }, p.accent2, null, Modifier.weight(1f)) { onInfo("sleep") }
            MetricTile(p, "REM", t?.remMin?.let { fmtGap(it) } ?: "—", "", week.map { it.remMin?.toDouble() }, p.accent, null, Modifier.weight(1f)) { onInfo("sleep") }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricTile(p, "Light", t?.lightMin?.let { fmtGap(it) } ?: "—", "", week.map { it.lightMin?.toDouble() }, p.accent.copy(alpha = 0.55f), null, Modifier.weight(1f)) { onInfo("sleep") }
            MetricTile(p, "Awake", t?.awakeMin?.let { fmtGap(it) } ?: "—", "", week.map { it.awakeMin?.toDouble() }, p.dim, null, Modifier.weight(1f)) { onInfo("sleep") }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.card).border(1.dp, p.rim, RoundedCornerShape(20.dp)).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Sleep a night", style = T.label, color = p.soft, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text("7 days", style = T.caption, color = p.dim, maxLines = 1)
            }
            Spacer(Modifier.height(14.dp))
            Spark(week.map { it.sleepMinutes?.toDouble() }, p.accent, Modifier.fillMaxWidth().height(64.dp))
        }
    }
}

@Composable
private fun SleepWeek(v: TodayVariant, p: VPal, days: List<DailyMetrics>, t: DailyMetrics?, weekday: String, onInfo: (String) -> Unit) {
    val chrono = remember(days) { days.take(7).reversed() }
    val labels = remember(days) { chrono.map { dayLabel(it.day) } }
    val peak = remember(chrono) { chrono.mapNotNull { it.sleepMinutes }.maxOrNull() ?: 480 }
    Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("Sleep", style = T.title, color = p.text, maxLines = 1)
                Text("Seven nights", style = T.caption, color = p.dim, maxLines = 1)
            }
            FrameTag(v, p, weekday)
        }
        Spacer(Modifier.height(18.dp))
        Segmented(p, listOf("Week", "Month", "Year"), 0)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(fmtSleep(t?.sleepMinutes), fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, color = p.text, letterSpacing = (-1.4).sp, maxLines = 1)
            Text("last night", style = T.caption, color = p.dim, modifier = Modifier.padding(bottom = 7.dp, start = 6.dp))
            Spacer(Modifier.weight(1f))
            Text("need 8h", style = T.caption, color = p.dim, maxLines = 1)
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val n = chrono.size.coerceAtLeast(1)
                val slot = size.width / n
                val barW = slot * 0.46f
                val base = size.height
                val needY = base - (480f / peak.toFloat()).coerceIn(0.15f, 1f) * (base - 6.dp.toPx())
                var x = 0f
                while (x < size.width) {
                    drawLine(p.dim.copy(alpha = 0.55f), Offset(x, needY), Offset((x + 6.dp.toPx()).coerceAtMost(size.width), needY), 1.dp.toPx())
                    x += 11.dp.toPx()
                }
                chrono.forEachIndexed { i, d ->
                    val cx = slot * i + slot / 2f
                    val m = d.sleepMinutes
                    if (m == null) {
                        drawLine(p.track, Offset(cx - barW / 2, base - 2.dp.toPx()), Offset(cx + barW / 2, base - 2.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                    } else {
                        val h = (m / peak.toFloat()).coerceIn(0.04f, 1f) * (base - 6.dp.toPx())
                        val top = base - h
                        val shape = androidx.compose.ui.geometry.CornerRadius(barW / 2.6f)
                        if (i == chrono.lastIndex) {
                            drawRoundRect(Brush.verticalGradient(listOf(p.accent2, p.accent), startY = top, endY = base), topLeft = Offset(cx - barW / 2, top), size = Size(barW, h), cornerRadius = shape)
                        } else {
                            drawRoundRect(p.track, topLeft = Offset(cx - barW / 2, top), size = Size(barW, h), cornerRadius = shape)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, l ->
                Text(l, style = T.caption, fontSize = 10.sp, color = if (i == labels.lastIndex) p.text else p.dim, textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
            }
        }
        Spacer(Modifier.height(22.dp))
        WeekRow(p, "Average", avgOf(days) { it.sleepMinutes?.toDouble() }?.let { fmtSleep(it.roundToInt()) } ?: "—", "a night")
        WeekRow(p, "Deep", avgOf(days) { it.deepMin?.toDouble() }?.let { fmtGap(it.roundToInt()) } ?: "—", "a night")
        WeekRow(p, "REM", avgOf(days) { it.remMin?.toDouble() }?.let { fmtGap(it.roundToInt()) } ?: "—", "a night")
        WeekRow(p, "Awake", avgOf(days) { it.awakeMin?.toDouble() }?.let { fmtGap(it.roundToInt()) } ?: "—", "a night")
    }
}

@Composable
private fun SleepRings(v: TodayVariant, p: VPal, t: DailyMetrics?, weekday: String, onInfo: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().height(470.dp)) {
        HeroField(p, Modifier.fillMaxSize(), scrimTo = p.card)
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Sleep", style = T.label, color = p.dim, maxLines = 1)
                Spacer(Modifier.weight(1f))
                FrameTag(v, p, weekday)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val sw = 12.dp.toPx()
                        val inset = sw / 2f
                        val sz = Size(size.width - sw, size.height - sw)
                        drawArc(p.track.copy(alpha = 0.5f), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                        val f = sleepFrac(t?.sleepMinutes) ?: 0f
                        if (f > 0.01f) {
                            drawArc(Brush.linearGradient(listOf(p.accent, p.accent2), start = Offset(0f, 0f), end = Offset(size.width, size.height)), -90f, 360f * f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(fmtSleep(t?.sleepMinutes), fontSize = 30.sp, fontWeight = FontWeight.Light, color = p.text, letterSpacing = (-1.2).sp, maxLines = 1)
                        Text(bedWake(t), fontSize = 9.sp, color = p.dim, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                BigRing(p, (t?.deepMin ?: 0) / 480f, t?.deepMin?.let { fmtGap(it) } ?: "—", "Deep") { onInfo("sleep") }
                BigRing(p, (t?.lightMin ?: 0) / 480f, t?.lightMin?.let { fmtGap(it) } ?: "—", "Light") { onInfo("sleep") }
                BigRing(p, (t?.remMin ?: 0) / 480f, t?.remMin?.let { fmtGap(it) } ?: "—", "REM") { onInfo("sleep") }
            }
            Spacer(Modifier.weight(0.5f))
        }
    }
    Column(Modifier.fillMaxWidth().offset(y = (-36).dp).background(p.card, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(10.dp))
        Box(Modifier.align(Alignment.CenterHorizontally).size(width = 40.dp, height = 4.dp).clip(CircleShape).background(p.track))
        Spacer(Modifier.height(20.dp))
        StageBand(p, t, 20.dp)
        Spacer(Modifier.height(18.dp))
        WeekRow(p, "Deep", t?.deepMin?.let { fmtGap(it) } ?: "—", "")
        WeekRow(p, "Light", t?.lightMin?.let { fmtGap(it) } ?: "—", "")
        WeekRow(p, "REM", t?.remMin?.let { fmtGap(it) } ?: "—", "")
        WeekRow(p, "Awake", t?.awakeMin?.let { fmtGap(it) } ?: "—", "")
    }
}

@Composable
private fun SleepEditorial(v: TodayVariant, p: VPal, days: List<DailyMetrics>, t: DailyMetrics?, weekday: String, onInfo: (String) -> Unit) {
    val date = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date()) }
    Column(Modifier.statusBarsPadding().padding(horizontal = 26.dp)) {
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(date.uppercase(Locale.getDefault()), fontSize = 10.sp, letterSpacing = 1.8.sp, color = p.dim, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.weight(1f))
            FrameTag(v, p, weekday)
        }
        Spacer(Modifier.height(30.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmtSleep(t?.sleepMinutes), fontFamily = EditorialSerif, fontSize = 82.sp, lineHeight = 88.sp, color = p.text, maxLines = 1)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.padding(bottom = 16.dp)) {
                Text("asleep", fontFamily = EditorialSerif, fontStyle = FontStyle.Italic, fontSize = 16.sp, color = p.soft, maxLines = 1)
                Text(bedWake(t), fontSize = 10.sp, letterSpacing = 0.6.sp, color = p.dim, maxLines = 1)
            }
        }
        Spacer(Modifier.height(18.dp))
        Rule(p.rim)
        EditRow(p, "Deep", t?.deepMin?.let { fmtGap(it) } ?: "—", "")
        EditRow(p, "Light", t?.lightMin?.let { fmtGap(it) } ?: "—", "")
        EditRow(p, "REM", t?.remMin?.let { fmtGap(it) } ?: "—", "")
        EditRow(p, "Awake", t?.awakeMin?.let { fmtGap(it) } ?: "—", "")
        Spacer(Modifier.height(26.dp))
        Text("The night", fontFamily = EditorialSerif, fontSize = 26.sp, color = p.text, maxLines = 1)
        Spacer(Modifier.height(14.dp))
        StageBand(p, t, 20.dp)
        Spacer(Modifier.height(24.dp))
        Text(
            "Seven nights, averaged: " + (avgOf(days) { it.sleepMinutes?.toDouble() }?.let { fmtSleep(it.roundToInt()) } ?: "—") + ".",
            fontFamily = EditorialSerif, fontSize = 18.sp, lineHeight = 28.sp, color = p.soft,
        )
    }
}

@Composable
private fun SleepInstrument(v: TodayVariant, p: VPal, t: DailyMetrics?, weekday: String, onInfo: (String) -> Unit) {
    Column(Modifier.statusBarsPadding().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("AEON / SLEEP", fontFamily = Mono, fontSize = 10.sp, letterSpacing = 2.sp, color = p.dim, maxLines = 1)
            Spacer(Modifier.weight(1f))
            FrameTag(v, p, weekday)
        }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val step = 24.dp.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(p.rim.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), 1f)
                    x += step
                }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                TickRing(p, sleepFrac(t?.sleepMinutes), fmtSleep(t?.sleepMinutes), "ASLEEP") { onInfo("sleep") }
                TickRing(p, (t?.deepMin ?: 0) / 480f, t?.deepMin?.let { fmtGap(it) } ?: "—", "DEEP") { onInfo("sleep") }
                TickRing(p, (t?.remMin ?: 0) / 480f, t?.remMin?.let { fmtGap(it) } ?: "—", "REM") { onInfo("sleep") }
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("STAGE TIMELINE", fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.6.sp, color = p.dim, maxLines = 1)
        Spacer(Modifier.height(10.dp))
        StageBand(p, t, 18.dp)
        Spacer(Modifier.height(22.dp))
        ReadoutRow(p, "BED", bedWake(t).substringBefore(" —"), "")
        ReadoutRow(p, "WAKE", bedWake(t).substringAfter(" — "), "")
        ReadoutRow(p, "ASLEEP", fmtSleep(t?.sleepMinutes), "h m")
        ReadoutRow(p, "DEEP", t?.deepMin?.let { fmtGap(it) } ?: "—", "")
        ReadoutRow(p, "LIGHT", t?.lightMin?.let { fmtGap(it) } ?: "—", "")
        ReadoutRow(p, "REM", t?.remMin?.let { fmtGap(it) } ?: "—", "")
        ReadoutRow(p, "AWAKE", t?.awakeMin?.let { fmtGap(it) } ?: "—", "")
    }
}

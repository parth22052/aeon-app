package app.helio.ui

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Palette. Base surfaces stay dark so the glass layers have something to sit on. */
object C {
    val Bg = Color(0xFF070A10); val Card = Color(0xFF131A25); val Text = Color(0xFFF2F5F9)
    val Dim = Color(0xFF8A93A3); val Teal = Color(0xFF4DF0B0); val Blue = Color(0xFF5AA7FF)
    val Amber = Color(0xFFF7B63E); val Red = Color(0xFFF26A6A); val Track = Color(0xFF262B38)

    /** Secondary text that still passes contrast on glass. */
    val TextSoft = Color(0xFFC2CBD9)
    /** Ink for text sitting on the bright primary fill. */
    val OnAccent = Color(0xFF04140D)
    /** Glass layers: fill gradient, specular rim, hairline. */
    val GlassTop = Color(0x1FFFFFFF)
    val GlassBottom = Color(0x0AFFFFFF)
    // The rim used to be a quarter-white line, and with every card carrying one the app read as a
    // wireframe: the line was doing the separating instead of space and weight. It is a glint now.
    val RimTop = Color(0x24FFFFFF)
    val RimBottom = Color(0x08FFFFFF)
    val Hairline = Color(0x14FFFFFF)
}

/**
 * Spacing. One 4dp ladder, and every gap in the app comes off it.
 *
 * The screens were each improved separately, so the numbers drifted: a card gap of 12 here and 14
 * there, a top padding of 10 on one page and 14 on another. None of those choices is wrong on its
 * own, which is exactly why an app assembled that way reads as five apps. The ladder is the fix, and
 * a raw dp in a screen is now a bug.
 */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 28.dp
    /** Inside a card. */
    val cardPad = 20.dp
    /** Between two cards on one screen. */
    val cardGap = 14.dp
    /** Between a screen's edge and its content. */
    val gutter = 20.dp
    /** Between two groups of cards. */
    val section = 28.dp
}

/**
 * Corner radii. A card, a control, a capsule, a media block. Nothing else: a radius that appears
 * once is a screen inventing its own shape.
 */
object Radius {
    val card = 26.dp
    val control = 16.dp
    val media = 22.dp
    val capsule = 50.dp
}

/**
 * How heavy a surface is. There is no drop shadow in this app: weight is fill alpha, the light across
 * the top edge, and the rim. Naming the two ranks is what stops every card weighing the same.
 */
object Elev {
    const val cardSheen = 0.10f
    const val heroSheen = 0.14f
    const val cardBody = 0.85f
    const val heroBody = 1.15f
}

/** Type scale. One place, so screens stop inventing sizes. */
object T {
    // tnum on the three styles that carry numbers: proportional digits change width per glyph, so a
    // counting value or a value that changes reflows its row on every frame.
    // Tracking tightens as the size goes up. At 34-40sp the default spacing reads loose and a little
    // cheap, and the correction is a function of size rather than a taste per screen, so it lives in
    // the scale. Tabular figures on every style that can carry a number: proportional digits change
    // width per glyph, so a value that updates reflows its whole row.
    val display = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp, fontFeatureSettings = "tnum")
    val metric = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.4).sp, fontFeatureSettings = "tnum")
    val title = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 22.sp)
    val bodyStrong = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 17.sp)
    val value = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, fontFeatureSettings = "tnum")
}

/** Motion tokens. Every animation in the app picks one of these. */
object Motion {

    // Apple parameterises a spring by damping ratio and response (seconds to reach the target);
    // Compose takes a stiffness. For unit mass, stiffness = (2*PI/response)^2, so a pair quoted in a
    // design conversation can be checked against the code without arithmetic. The pair is in the
    // comment above each one. See docs/APPLE_DESIGN_SPEC.md section 4.

    /** Position and size changes. Critically damped, so no overshoot. (d 1.0, r 0.34) */
    val move: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 340f)
    /** Small travel such as a press scale. Same response, snappier. (d 1.0, r 0.25) */
    val press: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 640f)
    /**
     * Ordinary interface change: a chip moving, a sheet edge settling, a bar changing height. About
     * 200ms with a slight overshoot, which is the difference between something arriving and
     * something being switched on. Nothing in the app uses a linear curve.
     */
    val ui: SpringSpec<Float> = spring(dampingRatio = 0.84f, stiffness = 560f)
    /** A panel travelling a long distance, thrown by a gesture. (d 0.8, r 0.35) */
    val sheet: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 322f)
    /** Value sweeps: ring fills, counters. Flat so the number stays readable. (d 0.95, r 0.47) */
    val sweep: SpringSpec<Float> = spring(dampingRatio = 0.95f, stiffness = 180f)
    /** Only for a release that carried momentum. Never for a tap or a timed entrance. (d 0.8, r 0.3) */
    val flick: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 439f)

    /** Entrance and exit lengths for scripted transitions. Exit stays shorter than enter. */
    const val enterMs = 220
    const val exitMs = 160
}

/**
 * Easing curves for the transitions that are scripted rather than driven by a finger.
 * There is no ease-in on purpose: it delays the first movement, which is the frame the user is
 * watching. See docs/APPLE_DESIGN_SPEC.md section 4.
 */
object Ease {
    /** Entrances: fast start, long settle. cubic-bezier(0.23, 1, 0.32, 1). */
    val out: Easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    /** On-screen movement between two visible states. cubic-bezier(0.77, 0, 0.175, 1). */
    val inOut: Easing = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
    /** iOS-like drawer curve, for a pushed panel. cubic-bezier(0.32, 0.72, 0, 1). */
    val drawer: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
}

/** False when the user turned animations off in system settings. */
val LocalMotion = compositionLocalOf { true }

/**
 * The accessibility signals a composable needs, in one read. `motion` is the system animation scale,
 * `contrast` is the high-text-contrast setting, and `transparency` is false whenever contrast is on:
 * Android has no separate reduce-transparency switch, and a see-through surface is exactly what high
 * contrast is asking the app to stop doing.
 */
data class Effects(val motion: Boolean, val contrast: Boolean, val transparency: Boolean)

val LocalEffects = compositionLocalOf { Effects(motion = true, contrast = false, transparency = true) }

/**
 * How surfaces are painted. CURRENT is the shipped glass: a tinted sheen over a translucent fill.
 * FLAT removes every decorative gradient, keeping only a flat fill per rank and a flat rim.
 * FALLBACK keeps the structural fill ramp and drops the sheen and the backdrop blobs, which is the
 * smaller change if the full flatten costs the glass read. The mode is read from a global setting so
 * one build can be captured all three ways; production runs at FALLBACK, which is the default when
 * the setting is unset, and the other two stay reachable for comparison.
 */
enum class SurfaceStyle { CURRENT, FLAT, FALLBACK }

val LocalSurfaceStyle = compositionLocalOf { SurfaceStyle.CURRENT }

/**
 * How far the screen on display has scrolled: 0 at the top, 1 once there is content under the
 * floating bar. The bottom scrim reads it, so the fade is only painted where it is doing work
 * instead of dimming content that is not behind the bar.
 */
class ScrollProgress {
    private val state = androidx.compose.runtime.mutableStateOf(0f)
    var value: Float
        get() = state.value
        set(v) { state.value = v }
}

val LocalScrollFraction = compositionLocalOf { ScrollProgress() }

@Composable
fun rememberMotionEnabled(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
}

@Composable
fun rememberEffects(): Effects {
    val ctx = LocalContext.current
    val motion = rememberMotionEnabled()
    val contrast = remember(ctx) {
        // The documented global setting rather than an AccessibilityManager method, which is not
        // available on every API level the app supports.
        runCatching {
            Settings.Global.getInt(ctx.contentResolver, "high_text_contrast_enabled", 0) == 1
        }.getOrDefault(false)
    }
    return Effects(motion = motion, contrast = contrast, transparency = !contrast)
}

private val AeonScheme = darkColorScheme(
    primary = C.Teal,
    onPrimary = C.OnAccent,
    primaryContainer = Color(0xFF11362A),
    onPrimaryContainer = C.Teal,
    secondary = C.Blue,
    onSecondary = C.OnAccent,
    secondaryContainer = Color(0xFF14304F),
    onSecondaryContainer = C.Blue,
    tertiaryContainer = Color(0xFF11362A),
    onTertiaryContainer = C.Teal,
    background = C.Bg,
    onBackground = C.Text,
    surface = C.Card,
    onSurface = C.Text,
    surfaceVariant = C.Track,
    onSurfaceVariant = C.TextSoft,
    outline = Color(0xFF2C3444),
    error = C.Red,
    onError = Color(0xFF200505),
)

private val AeonTypography = Typography(
    displaySmall = T.display,
    headlineSmall = T.title,
    titleMedium = T.headline,
    bodyLarge = T.body,
    bodyMedium = T.body,
    labelLarge = T.bodyStrong,
    labelSmall = T.label,
)

@Composable
fun AeonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AeonScheme, typography = AeonTypography, content = content)
}

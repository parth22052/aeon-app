package app.helio.ui

import android.provider.Settings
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
    val RimTop = Color(0x40FFFFFF)
    val RimBottom = Color(0x0FFFFFFF)
    val Hairline = Color(0x14FFFFFF)
}

/** Type scale. One place, so screens stop inventing sizes. */
object T {
    val display = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
    val metric = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp)
    val title = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 22.sp)
    val bodyStrong = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 17.sp)
    val value = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
}

/** Motion tokens. Every animation in the app picks one of these. */
object Motion {
    val settle: SpringSpec<Float> = spring<Float>(dampingRatio = 0.85f, stiffness = 340f)
    val snappy: SpringSpec<Float> = spring<Float>(dampingRatio = 0.7f, stiffness = 640f)
    val bouncy: SpringSpec<Float> = spring<Float>(dampingRatio = 0.45f, stiffness = 520f)
    val gentle: SpringSpec<Float> = spring<Float>(dampingRatio = 0.95f, stiffness = 180f)
    const val staggerMs = 55
}

/** False when the user turned animations off in system settings. */
val LocalMotion = compositionLocalOf { true }

@Composable
fun rememberMotionEnabled(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
    }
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

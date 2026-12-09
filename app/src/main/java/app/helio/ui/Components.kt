package app.helio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Press feedback: springs to 97% while held, with a haptic tick so the touch lands. */
fun Modifier.pressable(onClick: () -> Unit, haptic: Boolean = true): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val motion = LocalMotion.current
    val s by animateFloatAsState(if (pressed) 0.972f else 1f, Motion.snappy, label = "press")
    this.scale(if (motion) s else 1f).clickable(src, null) {
        if (haptic) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onClick()
    }
}

/** Counter so cards on one page fade and slide in one after another. */
val LocalReveal = compositionLocalOf { intArrayOf(0) }

/**
 * The one card shape in the app. Staggered reveal on first composition, glass surface, optional
 * tap. tint is the light colour that falls through the top-left of the panel.
 */
@Composable
fun AeonCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    tint: Color = C.Teal,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val counter = LocalReveal.current
    val idx = remember { counter[0]++ }
    val motion = LocalMotion.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!motion) {
            a.snapTo(1f)
        } else {
            kotlinx.coroutines.delay(idx * Motion.staggerMs.toLong())
            a.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
    }
    var m = modifier
        .fillMaxWidth()
        .graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 16.dp.toPx() }
        .glass(26.dp, tint)
    if (onClick != null) m = m.pressable(onClick)
    Column(m.padding(padding), content = content)
}

@Composable
fun Label(t: String) = Text(t.uppercase(), style = T.label, color = C.Dim, maxLines = 1)

/**
 * Ring gauge. Sizes itself to the space it is given, so three of them fit a narrow phone without
 * clipping, and scales the stroke and centre text with that width.
 */
@Composable
fun Ring(
    fraction: Float?,
    color: Color,
    centerText: String,
    caption: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val anim = remember { Animatable(0f) }
    val motion = LocalMotion.current
    LaunchedEffect(fraction, motion) {
        val target = (fraction ?: 0f).coerceIn(0f, 1f)
        if (!motion) anim.snapTo(target) else anim.animateTo(target, Motion.gentle)
    }
    val base = if (onClick != null) modifier.pressable(onClick, haptic = false) else modifier
    Column(
        base.semantics(mergeDescendants = true) { contentDescription = "$caption $centerText" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val d = maxWidth
            Canvas(Modifier.fillMaxSize()) {
                val sw = (size.minDimension * 0.10f).coerceAtLeast(4.dp.toPx())
                val inset = sw / 2f
                val sz = Size(size.width - sw, size.height - sw)
                drawArc(C.Track.copy(alpha = 0.6f), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw))
                val sweep = 360f * anim.value
                if (sweep > 1f) {
                    drawArc(color, -90f, sweep, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                    val rad = Math.toRadians((-90f + sweep).toDouble())
                    val r = sz.width / 2f
                    val head = Offset(
                        size.width / 2f + (r * Math.cos(rad)).toFloat(),
                        size.height / 2f + (r * Math.sin(rad)).toFloat(),
                    )
                    drawCircle(color.copy(alpha = 0.32f), radius = sw * 0.85f, center = head)
                }
            }
            Text(
                centerText,
                color = C.Text,
                fontSize = (d.value * 0.20f).coerceIn(12f, 22f).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(caption, style = T.caption, color = C.Dim, maxLines = 1)
    }
}

/**
 * Label on the left, value on the right. The label takes the slack and wraps, the value keeps its
 * width, so a long label can never squeeze the number to nothing.
 */
@Composable
fun Row2(label: String, value: String, valueColor: Color = C.Text, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = T.body, color = C.TextSoft)
            if (sub != null) Text(sub, style = T.caption, color = C.Dim)
        }
        Spacer(Modifier.width(14.dp))
        Text(value, style = T.value, color = valueColor, textAlign = TextAlign.End, maxLines = 2)
    }
}

/** Pulsing placeholder block for loading states: a slow sweep instead of a blink. */
@Composable
fun SkeletonBlock(height: Dp, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val t = rememberInfiniteTransition(label = "sk")
    val x = if (motion) {
        val v by t.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "sx")
        v
    } else 0.5f
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    listOf(C.Card, Color(0xFF1B2434), C.Card),
                    start = Offset(x * 900f, 0f),
                    end = Offset(x * 900f + 520f, 240f),
                )
            )
    )
}

@Composable
fun SkeletonPage() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(6.dp))
        SkeletonBlock(14.dp, Modifier.width(90.dp))
        SkeletonBlock(34.dp, Modifier.width(170.dp))
        Spacer(Modifier.height(4.dp))
        SkeletonBlock(190.dp)
        SkeletonBlock(96.dp)
        SkeletonBlock(84.dp)
    }
}

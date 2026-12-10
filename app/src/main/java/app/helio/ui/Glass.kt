package app.helio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Backdrop: three slow-drifting colour fields under a dark base, with a vignette so text on top
 * keeps its contrast. This is what the glass panels are lit by, so it has to move slowly enough
 * to read as light rather than as an animation.
 */
@Composable
fun AuroraBackdrop(modifier: Modifier = Modifier) {
    val effects = LocalEffects.current
    // High text contrast stops the backdrop moving: a drifting surface behind text is exactly what
    // the setting is asking the app to give up.
    val motion = LocalMotion.current && !effects.contrast
    val t = rememberInfiniteTransition(label = "aurora")
    val drift = if (motion) {
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
        v
    } else 0.35f
    val breath = if (motion) {
        val v by t.animateFloat(0.82f, 1f, infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Reverse), label = "breath")
        v
    } else 1f
    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF070A10), Color(0xFF0A1019), Color(0xFF05070C))))
        val w = size.width
        val h = size.height
        auroraBlob(w * (0.06f + 0.26f * drift), h * 0.04f, w * 1.05f, Color(0xFF12705A), 0.34f * breath)
        auroraBlob(w * (0.98f - 0.22f * drift), h * 0.26f, w * 0.85f, Color(0xFF15407E), 0.30f * breath)
        auroraBlob(w * (0.42f + 0.10f * drift), h * 0.78f, w * 1.10f, Color(0xFF3A2468), 0.26f * breath)
        drawRect(Brush.verticalGradient(listOf(Color(0x8803070C), Color(0x2203070C), Color(0xCC03070C))))
    }
}

private fun DrawScope.auroraBlob(cx: Float, cy: Float, r: Float, color: Color, alpha: Float) {
    drawCircle(
        brush = Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center = Offset(cx, cy), radius = r),
        radius = r,
        center = Offset(cx, cy),
    )
}

/**
 * A glass panel: translucent gradient body, an even tinted light across the top edge, and a 1dp
 * specular rim. The top light is a vertical gradient on purpose: a radial one reads as a blob. No drop shadow: on a dark backdrop the rim does the
 * separating, and stacked shadows muddy the surfaces behind.
 */
fun Modifier.glass(radius: Dp = 26.dp, tint: Color = C.Teal, sheen: Float = 0.10f, body: Float = 1f): Modifier =
    this.clip(RoundedCornerShape(radius)).drawWithCache {
        val r = radius.toPx()
        val edge = 1.dp.toPx()
        // Every layer below is drawn inside this outline, not merely under a modifier clip. A
        // clip modifier alone left a lighter rounded blob escaping a card corner on a real phone
        // at ~2.75x density: the sheen was painting outside the card's own shape. Drawing inside
        // an explicit outline makes that impossible at any density or radius.
        val outline = Path().apply {
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
        }
        // The rim is stroked on a path inset by half its width so the whole 1dp line sits inside
        // the card at any density. A centred stroke loses its outer half to the clip, which reads
        // as a thicker, brighter arc right at the corners.
        val rimPath = Path().apply {
            addRoundRect(
                RoundRect(
                    edge / 2f, edge / 2f, size.width - edge / 2f, size.height - edge / 2f,
                    CornerRadius(r - edge / 2f, r - edge / 2f),
                )
            )
        }
        val rim = Brush.verticalGradient(listOf(C.RimTop, C.RimBottom))
        val fill = Brush.verticalGradient(
            listOf(C.GlassTop.copy(alpha = C.GlassTop.alpha * body), C.GlassBottom.copy(alpha = C.GlassBottom.alpha * body))
        )
        // Even top light, not a radial glow: a radial sheen centred at 12% of the width put a
        // round brighter patch on the top-left corner of every card, which is the blob he saw.
        // Measured on the render: the top row ran 63 -> 50 in luminance from left to right with
        // its peak at 10-20% width. A vertical gradient keeps the light falling through the top
        // edge with no local hotspot anywhere along it.
        val light = Brush.verticalGradient(
            0f to tint.copy(alpha = sheen),
            0.45f to Color.Transparent,
            startY = 0f,
            endY = size.height,
        )
        onDrawBehind {
            clipPath(outline) {
                drawRect(fill)
                drawRect(light)
            }
            drawPath(rimPath, rim, style = Stroke(edge))
        }
    }

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(C.Hairline))
}

/** Small status chip. Tone carries the meaning, the tint stays quiet enough to sit on glass. */
@Composable
fun StatusPill(text: String, tone: Color = C.Dim, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(tone.copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = T.caption, color = tone, maxLines = 1)
    }
}

/** Primary or secondary action. 48dp tall so it is a comfortable tap target at any font scale. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val base = modifier.heightIn(min = 48.dp)
    val skin: Modifier = if (primary) {
        base.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(C.Teal, Color(0xFF35CE97))))
    } else {
        base.glass(16.dp, C.Text, 0.07f)
    }
    val m = if (enabled) skin.pressable(onClick) else skin
    Row(
        m.padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = T.bodyStrong, color = if (primary) C.OnAccent else C.Text, maxLines = 1)
    }
}

/** Counts up to the value. Used for the one number a screen is actually about. */
@Composable
fun AnimCount(value: Int, style: TextStyle, color: Color, suffix: String = "", modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(value) {
        if (!motion) a.snapTo(value.toFloat()) else a.animateTo(value.toFloat(), Motion.move)
    }
    // Tabular figures: a proportional digit changes width as the number climbs, so the whole row
    // jitters while it counts.
    Text(
        "${a.value.toInt()}$suffix",
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color, maxLines = 1, modifier = modifier,
    )
}

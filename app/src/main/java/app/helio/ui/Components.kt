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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Press feedback: springs to 97% on touch-down, with an optional haptic on commit.
 *
 * The scale starts on press, not on release, which is the one rule that matters most: a control that
 * only reacts when the finger lifts feels dead. The press is held for a floor of [PressFloorMs] so a
 * fast tap still shows a visible state instead of snapping back before the frame is seen, and the
 * transform is a graphicsLayer so no child recomposes and no layout runs per frame.
 */
fun Modifier.pressable(onClick: () -> Unit, haptic: HapticFeedbackType? = null): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val motion = LocalMotion.current
    val s = remember { Animatable(1f) }
    LaunchedEffect(pressed, motion) {
        when {
            !motion -> s.snapTo(if (pressed) PressScale else 1f)
            pressed -> s.animateTo(PressScale, Motion.press)
            else -> {
                kotlinx.coroutines.delay(PressFloorMs)
                s.animateTo(1f, Motion.press)
            }
        }
    }
    this.graphicsLayer { scaleX = s.value; scaleY = s.value }
        .clickable(src, null) {
            // The haptic belongs on the commit, and its pattern belongs to the action: Confirm for a
            // save or a grant, SegmentTick for a selection, none for a card that merely navigates.
            haptic?.let { haptics.performHapticFeedback(it) }
            onClick()
        }
}

private const val PressScale = 0.972f
private const val PressFloorMs = 90L

/**
 * Reveal state for the cards on one screen: a counter so they arrive in order, and whether they
 * should animate at all. A screen that has already been seen appears complete, because a reveal
 * that re-runs on every tab switch is an animation a user meets twenty times a day.
 */
class RevealState(val animate: Boolean = true) { var index = 0 }

val LocalReveal = compositionLocalOf { RevealState() }

/**
 * Stagger between cards, non-uniform and capped: the first waits longest, the fourth onward share
 * the last step. Four steps plus the entrance is 350ms, which is as much arriving content as a
 * screen can carry before it reads as slow.
 */
private val StaggerMs = intArrayOf(40, 34, 30, 26)

private fun staggerFor(idx: Int): Long =
    (0 until idx.coerceAtMost(StaggerMs.size)).sumOf { StaggerMs[it] }.toLong()

/**
 * The one card shape in the app. Staggered reveal on first composition, glass surface, optional
 * tap. tint is the light colour that falls through the top-left of the panel.
 */
@Composable
fun AeonCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    tint: Color = C.Teal,
    padding: Dp = Space.cardPad,
    // Material weight carries hierarchy. The one card a screen is about is heavier than the cards
    // that support it, so the ranking is visible before a number is read. Without this every card
    // weighed the same and the only thing saying "this one matters" was a bigger font.
    hero: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reveal = LocalReveal.current
    val idx = remember { reveal.index++ }
    val motion = LocalMotion.current
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!motion || !reveal.animate) {
            a.snapTo(1f)
        } else {
            kotlinx.coroutines.delay(staggerFor(idx))
            // Ease.out, not FastOutSlowInEasing: an ease-in-out starts slowly, which is the frame
            // the user is already watching.
            a.animateTo(1f, tween(Motion.enterMs, easing = Ease.out))
        }
    }
    var m = modifier
        .fillMaxWidth()
        // 8dp, not 16: at 16 the card reads as arriving from off-screen rather than settling in.
        .graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 8.dp.toPx() }
        .glass(
            Radius.card, tint,
            sheen = if (hero) Elev.heroSheen else Elev.cardSheen,
            body = if (hero) Elev.heroBody else Elev.cardBody,
        )
    if (onClick != null) m = m.pressable(onClick)
    Column(m.padding(padding), content = content)
}

/**
 * The quiet line that names what a card holds. Sentence case at label size: the tracked uppercase
 * version shouted every card's name at the same volume, which is the opposite of hierarchy. The
 * weight and the dim colour carry it now, so the size stays small and the card's content leads.
 */
@Composable
fun Label(t: String) = Text(t, style = T.label, color = C.Dim, maxLines = 1)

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
    infoKey: String? = null,
    onInfo: (String) -> Unit = {},
) {
    val anim = remember { Animatable(0f) }
    val motion = LocalMotion.current
    LaunchedEffect(fraction, motion) {
        val target = (fraction ?: 0f).coerceIn(0f, 1f)
        if (!motion) anim.snapTo(target) else anim.animateTo(target, Motion.sweep)
    }
    val base = if (onClick != null) modifier.pressable(onClick) else modifier
    Column(
        base.semantics(mergeDescendants = true) { contentDescription = "$caption $centerText" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val d = maxWidth
            Canvas(Modifier.fillMaxSize()) {
                // Thicker than the first pass, with round caps and a soft inner line. A thin flat
                // stroke reads as a progress bar bent into a circle; a heavier one with a lit inner
                // edge reads as an instrument. The three rings stay the same size and the same
                // weight as each other: this is a paint change, not a hierarchy.
                val sw = (size.minDimension * 0.135f).coerceAtLeast(6.dp.toPx())
                val inset = sw / 2f
                val sz = Size(size.width - sw, size.height - sw)
                drawArc(C.Track.copy(alpha = 0.6f), 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                val sweep = 360f * anim.value
                if (sweep > 1f) {
                    // The glow sits just inside the stroke rather than behind it, so it lights the
                    // inner edge of the arc without haloing outside the ring's bounds.
                    val g = sw * 0.20f
                    drawArc(
                        color.copy(alpha = 0.30f), -90f, sweep, false,
                        Offset(inset + g, inset + g), Size(sz.width - g * 2f, sz.height - g * 2f),
                        style = Stroke(sw * 0.30f, cap = StrokeCap.Round),
                    )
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
                fontSize = (d.value * (if (centerText.length >= 5) 0.18f else 0.21f) /
                    androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).coerceIn(9f, 23f).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.height(Space.s))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(caption, style = T.caption, color = C.Dim, maxLines = 1)
            if (infoKey != null) {
                Spacer(Modifier.width(4.dp))
                InfoDot(infoKey, onInfo)
            }
        }
    }
}

/**
 * Label on the left, value on the right. The label takes the slack and wraps, the value keeps its
 * width, so a long label can never squeeze the number to nothing.
 */
@Composable
fun Row2(
    label: String,
    value: String,
    valueColor: Color = C.Text,
    sub: String? = null,
    infoKey: String? = null,
    onInfo: (String) -> Unit = {},
    /** Drawn to the left of the value, for a value that is a shape rather than words. */
    valueSlot: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = T.body, color = C.TextSoft)
                if (infoKey != null) {
                    Spacer(Modifier.width(6.dp))
                    InfoDot(infoKey, onInfo)
                }
            }
            if (sub != null) Text(sub, style = T.caption, color = C.Dim)
        }
        Spacer(Modifier.width(14.dp))
        if (valueSlot != null) {
            valueSlot()
            Spacer(Modifier.width(6.dp))
        }
        // One line: a value that wraps breaks the row's alignment against its label. A value too long
        // for the row is a bug the screenshot catches, not something the layout should absorb.
        Text(value, style = T.value, color = valueColor, textAlign = TextAlign.End, maxLines = 1)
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
    // With animations off the block used to sit still, which reads as a frozen app rather than as
    // loading. Reduced motion means gentler, not absent: no travel, a slow opacity breath instead.
    val breath = if (motion) 1f else {
        val v by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "sb")
        v
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = breath }
            .clip(RoundedCornerShape(Radius.card))
            .background(
                if (LocalSurfaceStyle.current == SurfaceStyle.FLAT) {
                    // No travelling sweep: the opacity breath above still says "loading" without a
                    // gradient moving under the placeholder.
                    SolidColor(C.Card)
                } else {
                    Brush.linearGradient(
                        listOf(C.Card, Color(0xFF1B2434), C.Card),
                        start = Offset(x * 900f, 0f),
                        end = Offset(x * 900f + 520f, 240f),
                    )
                }
            )
    )
}

@Composable
fun SkeletonPage() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(Space.s))
        SkeletonBlock(14.dp, Modifier.width(90.dp))
        SkeletonBlock(34.dp, Modifier.width(170.dp))
        Spacer(Modifier.height(Space.xs))
        SkeletonBlock(190.dp)
        SkeletonBlock(96.dp)
        SkeletonBlock(84.dp)
    }
}

/**
 * The header every pushed page uses: a 56dp band with the page's title on the left and one close
 * control on the right, on the same 20dp margin as the cards below. Two pages with two different
 * headers is the seam that reads as unfinished, so there is one implementation and no page owns its
 * own copy.
 */
@Composable
fun PushedHeader(title: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = T.title, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        CloseControl(onClose)
    }
}

/**
 * The close control: a 44dp touch target with a 32dp disc inside it, sized to the header band rather
 * than to the page, named for screen readers, and drawn rather than set in a font.
 */
@Composable
fun CloseControl(onClose: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = "Close" }.clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).background(C.Card, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(13.dp)) {
                val w = 2.dp.toPx()
                drawLine(C.Text, Offset(0f, 0f), Offset(size.width, size.height), w, StrokeCap.Round)
                drawLine(C.Text, Offset(size.width, 0f), Offset(0f, size.height), w, StrokeCap.Round)
            }
        }
    }
}


/**
 * iPhone-style battery: an outlined body with a nub, filled in proportion.
 *
 * The reading is the strap's own, over the standard Bluetooth Battery Service. When the strap has
 * reported nothing the bar is drawn empty and grey, and the words beside it say so; a full-looking
 * bar with no reading behind it would be the one lie this row could tell.
 */
@Composable
fun BatteryBar(percent: Int?, modifier: Modifier = Modifier, width: Dp = 26.dp, height: Dp = 13.dp) {
    val known = percent != null
    val pct = percent ?: 0
    val tone = when {
        !known -> C.Dim.copy(alpha = 0.45f)
        pct <= 15 -> C.Amber
        else -> C.Teal
    }
    val outline = if (known) C.TextSoft.copy(alpha = 0.75f) else C.Dim.copy(alpha = 0.45f)
    Canvas(modifier.size(width, height)) {
        val stroke = 1.3.dp.toPx()
        val nubW = (size.width * 0.07f).coerceAtLeast(1.5f)
        val bodyW = size.width - nubW - stroke
        val r = size.height * 0.32f
        drawRoundRect(
            color = outline, topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(bodyW - stroke, size.height - stroke),
            cornerRadius = CornerRadius(r), style = Stroke(stroke),
        )
        drawRoundRect(
            color = outline, topLeft = Offset(bodyW + stroke / 2f, size.height * 0.34f),
            size = Size(nubW, size.height * 0.32f), cornerRadius = CornerRadius(nubW / 2f),
        )
        val fill = pct.coerceIn(0, 100) / 100f
        if (fill > 0f) {
            val inset = stroke + 1.2.dp.toPx()
            val fw = ((bodyW - stroke) - inset * 2f) * fill
            if (fw > 0.5f) {
                drawRoundRect(
                    color = tone, topLeft = Offset(inset, inset),
                    size = Size(fw, size.height - inset * 2f),
                    cornerRadius = CornerRadius(r * 0.5f),
                )
            }
        }
    }
}

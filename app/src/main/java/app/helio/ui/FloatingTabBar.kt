package app.helio.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.selected as semSelected

enum class Tab(val label: String) { Today("Today"), Sleep("Sleep"), Age("Age"), Health("Health"), You("You") }

/** Height of the capsule. The corner radius is half of it, so the ends are true semicircles. */
private val BarHeight = 64.dp

/** Width the selected item grows to, enough for its icon plus its label. */
private val PillWidth = 112.dp

/** The capsule outline at a given inset, for the rim, the rings and the inner shadow. */
private fun capsulePath(w: Float, h: Float, inset: Float = 0f): Path {
    val p = smoothRoundRectPath(w - inset * 2f, h - inset * 2f, (h - inset * 2f) / 2f)
    if (inset > 0f) p.translate(Offset(inset, inset))
    return p
}

/**
 * Floating navigation capsule.
 *
 * Detached from every edge: inset left and right, lifted above the gesture area, and carrying a soft
 * shadow underneath so it reads as hovering over the page rather than being the page's floor. The
 * selected destination expands into a pill that holds its icon and its label; the other four stay
 * icon-only and take an even share of what is left, so the row redistributes as the pill moves.
 *
 * The surface is real glass, not a translucent fill. The caller records the screen behind the bar
 * into a GraphicsLayer and passes it in; every frame this draws that recording through a RenderEffect
 * blur, shifted so the part under the capsule lands in the capsule's own canvas. Content scrolling
 * underneath is genuinely refracted, and it moves with the content because it is re-sampled each
 * frame rather than baked into an image.
 *
 * Order is why the earlier attempt showed nothing: the tint and the highlight are painted over the
 * blur inside drawBehind, and the pill and the labels are children, so they draw after it. Anything
 * painted before the blur would be swallowed by it.
 */
@Composable
fun FloatingTabBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    /** The recorded screen behind the bar. Null falls back to a plain tinted capsule. */
    backdrop: GraphicsLayer? = null,
    /** The same content, already blurred, recorded by the caller. Null means no blur available. */
    blur: GraphicsLayer? = null,
) {
    val motion = LocalMotion.current
    val view = LocalView.current
    var at by remember { mutableStateOf(Offset.Zero) }
    val source = backdrop
    val capsule = RoundedCornerShape(percent = 50)
    // One spring for both the width change and the colour, so the expansion and the label arriving
    // are one movement instead of two.
    val slide: AnimationSpec<Dp> = if (motion) spring(dampingRatio = 0.84f, stiffness = 560f) else tween(0)
    // The capsule lifts a couple of dp as the pill expands and settles back, so the movement has
    // weight instead of sliding flat. Small on purpose: 3dp of travel, and it always returns to 0.
    val lift = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        if (!motion) return@LaunchedEffect
        lift.snapTo(3f)
        lift.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 150f))
    }
    BoxWithConstraints(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .height(BarHeight)
            .offset(y = (-lift.value).dp)
            .onGloballyPositioned { c -> at = c.positionInRoot() }
            // The lift. A dark surface on a dark page needs a shadow that reads as distance, not as a
            // grey smudge, so the colour is black rather than the default ambient tint. The shadow
            // grows a little while the capsule is lifted, which is what sells the movement.
            .shadow((22f + lift.value * 3f).dp, capsule, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(capsule)
            .drawBehind {
                // The base, and it comes first. On hardware where the render effect does not apply
                // there is nothing behind this capsule but page text, and text reading straight
                // through the bar is the one outcome that looks like a bug. So the capsule is a
                // solid, dark object on its own merits, and the blurred copy is an enhancement drawn
                // over it, never the thing holding it up. Neither state looks unfinished.
                drawRect(C.Bg.copy(alpha = 0.90f))
                // RenderEffect needs API 31. Checked here rather than in a remember so the branch
                // reads as what it is: either there is a real blur or there is nothing to add.
                if (Build.VERSION.SDK_INT >= 31 && blur != null) {
                    // The blurred copy is recorded by the caller, in the pass where the content is
                    // drawn, and only drawn here: drawing it is what a layer is for. Recording one
                    // layer into another produced nothing, which is why the first build showed a
                    // tint with sharp text reading straight through it.
                    translate(-at.x, -at.y) { drawLayer(blur, alpha = 0.55f) }
                    // Refraction at the edge. A uniformly blurred rectangle is what makes glass read
                    // as frosted plastic, so the same blurred copy is drawn again, magnified about
                    // the capsule's centre, inside two thin rings near the rim. Content there bends
                    // and compresses the way it does through a real lens, and the middle stays a
                    // plain blur. Two rings read as a bend; a third adds nothing visible.
                    val w = size.width
                    val h = size.height
                    val ring1 = 8.dp.toPx()
                    val ring2 = 18.dp.toPx()
                    val outerRing = Path().apply { op(capsulePath(w, h), capsulePath(w, h, ring1), PathOperation.Difference) }
                    val innerRing = Path().apply { op(capsulePath(w, h, ring1), capsulePath(w, h, ring2), PathOperation.Difference) }
                    clipPath(innerRing) {
                        scale(1.02f, 1.02f, center) { translate(-at.x, -at.y) { drawLayer(blur, alpha = 0.55f) } }
                    }
                    clipPath(outerRing) {
                        scale(1.06f, 1.06f, center) { translate(-at.x, -at.y) { drawLayer(blur, alpha = 0.55f) } }
                    }
                }
                // Specular: light falling through the top edge, brightest near the centre of that
                // edge and falling away towards both ends, so the surface reads as lit from above
                // rather than evenly filled. Centred on the top edge, not on the panel: a radial
                // highlight centred in the middle is the blob this replaced.
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.17f), Color.Transparent),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.width * 0.62f,
                    )
                )
                // Hairline rim, stroked at twice the width and clipped to the shape, so exactly 1dp of
                // it lands inside the capsule and the edge catches light all the way round.
                drawPath(
                    smoothRoundRectPath(size.width, size.height, size.height / 2f),
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.06f))
                    ),
                    style = Stroke(2.dp.toPx()),
                )
            }
            .padding(horizontal = 6.dp)
    ) {
        // The four unselected items share what the pill does not use, so the row is always exactly
        // the width of the capsule and nothing jumps when the selection moves.
        val iconSlot = (maxWidth - PillWidth) / (Tab.entries.size - 1)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val w by animateDpAsState(if (on) PillWidth else iconSlot, slide, label = "w")
                val src = remember { MutableInteractionSource() }
                val held by src.collectIsPressedAsState()
                val col by animateColorAsState(
                    if (on) C.Teal else if (held) C.TextSoft else C.Dim,
                    tween(if (motion) 160 else 0), label = "c",
                )
                val sc by animateFloatAsState(
                    if (held) 0.92f else 1f,
                    if (motion) Motion.press else tween(0), label = "s",
                )
                Box(
                    Modifier
                        .width(w)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp)
                        .clip(capsule)
                        .then(
                            if (on) Modifier.background(
                                Brush.verticalGradient(
                                    listOf(C.Teal.copy(alpha = 0.22f), C.Teal.copy(alpha = 0.07f))
                                )
                            ) else Modifier
                        )
                        .clickable(src, null) {
                            if (!on) {
                                // A selection, not a long press: the bar answers the finger before the
                                // screen changes.
                                view.hapticSelect()
                                onSelect(t)
                            }
                        }
                        // Named, because an icon-only item has no text to be found by: a screen
                        // reader, a UI test and a UI dump all need the destination's name, and the
                        // label is only on screen for the selected one.
                        .semantics {
                            role = Role.Tab
                            semSelected = on
                            contentDescription = t.label
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TabIcon(t, col, 21.dp, Modifier.scale(sc))
                        // The label fades in rather than popping, and only once there is room for it.
                        AnimatedVisibility(
                            visible = on,
                            enter = fadeIn(tween(if (motion) 170 else 0)),
                            exit = fadeOut(tween(if (motion) 90 else 0)),
                        ) {
                            Row {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    t.label,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    color = col,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

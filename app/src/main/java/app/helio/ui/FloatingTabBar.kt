package app.helio.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Tab(val label: String) { Today("Today"), Sleep("Sleep"), Age("Age"), Health("Health") }

internal fun tabPosition(x: Float, width: Float, rtl: Boolean): Float {
    val last = Tab.entries.lastIndex.toFloat()
    val pos = (x / width.coerceAtLeast(1f) * Tab.entries.size - 0.5f).coerceIn(0f, last)
    return if (rtl) last - pos else pos
}

private val NavigationCapsule = RoundedCornerShape(50)

private fun DrawScope.drawNavigationTint() {
    drawRect(Brush.verticalGradient(listOf(Color(0xB4202F3B), Color(0xD10C141F))))
}

private fun DrawScope.drawNavigationLens(lens: Path, rect: Rect, slot: Float) {
    val cx = rect.center.x
    val height = rect.height
    drawPath(lens, Brush.verticalGradient(
        listOf(Color(0xBD45877D), Color(0xCB15483F), Color(0xDF205C56)), rect.top, rect.bottom))
    drawPath(lens, Brush.radialGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Transparent),
        Offset(cx - slot * 0.18f, rect.top), height * 0.58f))
    drawPath(lens, Brush.verticalGradient(listOf(Color(0xDBDCFFF6), Color(0x204DF0B0), Color(0x8766EDD6)),
        rect.top, rect.bottom), style = Stroke(1.dp.toPx()))
}

private fun DrawScope.drawNavigationRim(radius: Float) {
    drawRoundRect(Brush.verticalGradient(listOf(Color(0x75FFFFFF), Color(0x19FFFFFF), Color(0x46CCFFF5))),
        cornerRadius = CornerRadius(radius), style = Stroke(2.dp.toPx()))
}

/** The date sits on a stationary header. Use the bar's optics without sampling the layer
 * that contains the header itself. The expanded panel retains the bar's 34 dp end radius. */
@Composable
internal fun Modifier.dateGlass(calendar: Boolean = false): Modifier {
    val shape = if (calendar) RoundedCornerShape(34.dp) else NavigationCapsule
    val transparency = LocalEffects.current.transparency
    return shadow(if (calendar) 16.dp else 8.dp, shape, clip = false).clip(shape).drawBehind {
        if (calendar || !transparency) drawRect(C.Bg)
        drawNavigationTint()
        if (!calendar) {
            val inset = 4.dp.toPx()
            val side = 42.dp.toPx().coerceAtMost(size.width * .28f)
            val rect = Rect(side, inset, size.width - side, size.height - inset)
            val lens = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(rect.height / 2))) }
            drawNavigationLens(lens, rect, rect.width)
        }
        drawNavigationRim(if (calendar) minOf(34.dp.toPx(), center.y) else center.y)
    }
}

/** Two springs track one destination. Their separation stretches the lens along its travel. */
@Composable
fun FloatingTabBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    blur: GraphicsLayer? = null,
    pagePosition: () -> Float? = { null },
) {
    val motion = LocalMotion.current
    val transparent = LocalEffects.current.transparency
    val view = LocalView.current
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val at = remember { mutableStateOf(Offset.Zero) }
    val capsule = NavigationCapsule
    var drag by remember { mutableStateOf<Float?>(null) }
    val currentSelection by rememberUpdatedState(selected)
    val choose by rememberUpdatedState(onSelect)
    fun commit(tab: Tab) {
        if (tab != currentSelection) {
            view.hapticSelect()
            choose(tab)
        }
    }
    val tracking = drag ?: pagePosition()
    val target = tracking?.coerceIn(0f, Tab.entries.lastIndex.toFloat()) ?: selected.ordinal.toFloat()
    val lead = animateFloatAsState(target,
        if (!motion || tracking != null) tween(0) else spring(0.83f, 570f), label = "Lens")
    val trail = animateFloatAsState(target,
        if (!motion) tween(0) else spring(0.91f, 245f), label = "Trailing edge")
    val zoom = animateFloatAsState(if (drag != null) 1f else 0f,
        if (motion) Motion.press else tween(0), label = "Touch")
    val showText = LocalDensity.current.fontScale <= 1.35f
    Box(
        modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp)
            .widthIn(max = 500.dp).fillMaxWidth().height(68.dp)
            .onGloballyPositioned { at.value = it.positionInRoot() }
            .shadow(16.dp, capsule, clip = false).clip(capsule)
            .drawBehind {
                val layer = blur?.takeIf { transparent && Build.VERSION.SDK_INT >= 31 }
                drawRect(C.Bg)
                if (layer != null) translate(-at.value.x, -at.value.y) { drawLayer(layer) }
                drawNavigationTint()
                val inset = 6.dp.toPx()
                val slot = (size.width - 2 * inset) / Tab.entries.size
                val travel = (lead.value - trail.value).coerceIn(-1.2f, 1.2f)
                val stretch = abs(travel)
                val width = slot * (1f + stretch * 0.47f)
                val height = size.height - 2 * inset + (4f * zoom.value - 4f * stretch).dp.toPx()
                val logical = lead.value - travel * 0.24f
                val pos = if (rtl) Tab.entries.lastIndex - logical else logical
                val cx = (inset + slot * (pos + 0.5f)).coerceIn(width / 2 + inset, size.width - width / 2 - inset)
                val rect = Rect(Offset(cx - width / 2, center.y - height / 2), Size(width, height))
                val lens = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(height / 2))) }
                if (layer != null) clipPath(lens) {
                    scale(1.19f + 0.09f * zoom.value, 1.16f, rect.center) {
                        translate(-at.value.x, -at.value.y) { drawLayer(layer) }
                    }
                }
                drawNavigationLens(lens, rect, slot)
                drawNavigationRim(center.y)
            }.padding(horizontal = 6.dp)
    ) {
        Row(Modifier.fillMaxSize().selectableGroup().pointerInput(rtl) {
            detectHorizontalDragGestures(
                onDragStart = { drag = tabPosition(it.x, size.width.toFloat(), rtl) },
                onDragCancel = { drag = null },
                onDragEnd = {
                    drag?.let { commit(Tab.entries[it.roundToInt()]) }
                    drag = null
                },
            ) { change, _ ->
                change.consume()
                drag = tabPosition(change.position.x, size.width.toFloat(), rtl)
            }
        }) {
            Tab.entries.forEach { tab ->
                val active = tab.ordinal == target.roundToInt()
                val interaction = remember { MutableInteractionSource() }
                val down by interaction.collectIsPressedAsState()
                val color by animateColorAsState(if (active || down) Color.White else C.TextSoft,
                    tween(if (motion) 140 else 0), label = "Ink")
                val scale = animateFloatAsState(when {
                    down -> 0.9f
                    active -> 1.07f
                    else -> 1f
                }, if (motion) Motion.press else tween(0), label = "Tab press")
                Column(Modifier.weight(1f).fillMaxHeight()
                    .selectable(tab == selected, interactionSource = interaction, indication = null,
                        role = Role.Tab) { commit(tab) }
                    .semantics { if (!showText) contentDescription = tab.label },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    TabIcon(tab, color, if (showText) 21.dp else 25.dp,
                        Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value })
                    if (showText) {
                        Spacer(Modifier.height(3.dp))
                        Text(tab.label, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, color = color,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

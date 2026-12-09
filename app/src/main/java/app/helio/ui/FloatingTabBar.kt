package app.helio.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.selected as semSelected

enum class Tab(val label: String) { Today("Today"), Sleep("Sleep"), Age("Age"), Health("Health"), You("You") }

/**
 * Floating glass pill. The selection is a translucent capsule that springs between items, the
 * active icon pops, and the whole bar is a single panel rather than five buttons in a box.
 */
@Composable
fun FloatingTabBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GraphicsLayer? = null,
) {
    val motion = LocalMotion.current
    val haptics = LocalHapticFeedback.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier
            .onGloballyPositioned { origin = it.positionInRoot() }
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(66.dp)
            .glass(33.dp, C.Teal, 0.08f)
            .padding(6.dp)
    ) {
        // Real backdrop: the page content behind the bar, blurred and clipped to the pill. Below
        // API 31 blur is a no-op, so the bar falls back to plain translucency rather than failing.
        if (backdrop != null && backdrop.size.width > 0) {
            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.blur(28.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            } else Modifier
            Canvas(Modifier.matchParentSize().then(blurMod)) {
                withTransform({ translate(-origin.x, -origin.y) }) { drawLayer(backdrop) }
            }
        }
        val itemW = maxWidth / Tab.entries.size
        val slide: AnimationSpec<Dp> = if (motion) spring(dampingRatio = 0.82f, stiffness = 420f) else tween(0)
        val x by animateDpAsState(itemW * selected.ordinal, slide, label = "pill")
        Box(
            Modifier
                .offset(x = x)
                .width(itemW)
                .fillMaxHeight()
                .clip(RoundedCornerShape(27.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(C.Teal.copy(alpha = 0.20f), C.Teal.copy(alpha = 0.06f))
                    )
                )
        ) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.55f)
                    .height(1.dp)
                    .background(C.Teal.copy(alpha = 0.35f))
            )
        }
        Row(Modifier.fillMaxSize()) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val col by animateColorAsState(if (on) C.Teal else C.Dim, tween(240), label = "c")
                val sc by animateFloatAsState(if (on) 1.12f else 1f, if (motion) Motion.bouncy else tween(0), label = "s")
                Column(
                    Modifier
                        .width(itemW)
                        .fillMaxHeight()
                        .semantics { role = Role.Tab; semSelected = on }
                        .clickable(remember { MutableInteractionSource() }, null) {
                            if (!on) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSelect(t)
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    TabIcon(t, col, 22.dp, Modifier.scale(sc))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        t.label,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        color = col,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

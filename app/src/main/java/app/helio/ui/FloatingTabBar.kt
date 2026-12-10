package app.helio.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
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
) {
    val motion = LocalMotion.current
    val view = LocalView.current
    BoxWithConstraints(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(66.dp)
            // A dark base under the glass. The fill alone is 12% white, which let the page's own
            // cards read straight through the bar: card text sat under the tab labels and the bar
            // stopped saying which tab was which. The rim and the tint still do the glass work, but
            // nothing behind the bar is legible through it now.
            .background(C.Bg.copy(alpha = 0.90f), SmoothCornerShape(33.dp))
            .glass(33.dp, C.Teal, 0.08f)
            .padding(6.dp)
    ) {
        val itemW = maxWidth / Tab.entries.size
        // The pill is a position change between two known points, not a throw, so it takes
        // Motion.move's pair (damping 1.0, response 0.34) expressed for a Dp value.
        val slide: AnimationSpec<Dp> = if (motion) spring(dampingRatio = 1.0f, stiffness = 340f) else tween(0)
        val x by animateDpAsState(itemW * selected.ordinal, slide, label = "pill")
        Box(
            Modifier
                .offset(x = x)
                .width(itemW)
                .fillMaxHeight()
                .clip(RoundedCornerShape(Radius.card))
                .background(
                    if (LocalSurfaceStyle.current == SurfaceStyle.FLAT) {
                        SolidColor(C.Teal.copy(alpha = 0.12f))
                    } else {
                        Brush.verticalGradient(
                            listOf(C.Teal.copy(alpha = 0.20f), C.Teal.copy(alpha = 0.06f))
                        )
                    }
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
                // The bar answers the finger before the screen changes. An unselected tab used to give
                // nothing at all on touch-down and only react when it committed, which is the one rule
                // both design skills put first.
                val src = remember { MutableInteractionSource() }
                val held by src.collectIsPressedAsState()
                val col by animateColorAsState(
                    if (on) C.Teal else if (held) C.TextSoft else C.Dim,
                    tween(if (motion) 160 else 0), label = "c",
                )
                val sc by animateFloatAsState(
                    if (held) 0.94f else if (on) 1.12f else 1f,
                    if (motion) Motion.move else tween(0), label = "s",
                )
                Column(
                    Modifier
                        .width(itemW)
                        .fillMaxHeight()
                        .semantics { role = Role.Tab; semSelected = on }
                        .clickable(src, null) {
                            if (!on) {
                                // A selection, not a long press: LongPress was the only pattern the
                                // Compose type offered and it reads as the wrong gesture entirely.
                                view.hapticSelect()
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

package app.helio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Press feedback: springs to 97% while held. */
fun Modifier.pressable(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
    this.scale(s).clickable(src, null, onClick = onClick)
}

/** Counter so cards on one page fade and slide in one after another. */
val LocalReveal = compositionLocalOf { intArrayOf(0) }

@Composable
fun AeonCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val counter = LocalReveal.current
    val idx = remember { counter[0]++ }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(idx * 60L); a.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
    var m = modifier.fillMaxWidth().graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 24.dp.toPx() }
    if (onClick != null) m = m.pressable(onClick)
    Column(m.background(C.Card, RoundedCornerShape(26.dp)).padding(20.dp), content = content)
}

@Composable fun Label(t: String) = Text(t.uppercase(), color = C.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)

/** Ring that fills from 0. fraction null = no data: empty track and a dash. Optional tap. */
@Composable
fun Ring(fraction: Float?, color: Color, centerText: String, caption: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction ?: 0f, tween(900, easing = FastOutSlowInEasing)) }
    Column((if (onClick != null) modifier.pressable(onClick) else modifier).semantics(mergeDescendants = true) { contentDescription = "$caption $centerText" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 10.dp.toPx(); val inset = sw / 2
                val sz = Size(size.width - sw, size.height - sw)
                drawArc(C.Track, 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw))
                drawArc(color, -90f, 360f * anim.value, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Text(centerText, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp)); Text(caption, color = C.Dim, fontSize = 14.sp)
    }
}

@Composable
fun Row2(label: String, value: String, valueColor: Color = C.Text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = C.Text, fontSize = 16.sp); Spacer(Modifier.width(12.dp))
        Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f, fill = false))
    }
}

/** Pulsing placeholder block for loading states. */
@Composable
fun SkeletonBlock(height: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ska")
    Box(modifier.fillMaxWidth().height(height).alpha(a).background(C.Card, RoundedCornerShape(26.dp)))
}

@Composable
fun SkeletonPage() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SkeletonBlock(40.dp, Modifier.width(160.dp))
        SkeletonBlock(190.dp); SkeletonBlock(110.dp); SkeletonBlock(90.dp); SkeletonBlock(130.dp)
    }
}

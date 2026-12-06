package app.helio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AeonCard(modifier: Modifier = Modifier, border: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(26.dp))
    Column(if (border != null) m.then(Modifier.padding(0.dp)) else m, content = {
        Column(Modifier.padding(20.dp), content = content)
    })
}

@Composable fun Label(t: String) = Text(t.uppercase(), color = C.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)

/** Ring that fills from 0 on first composition. fraction null = no data, draws empty track and a dash. */
@Composable
fun Ring(fraction: Float?, color: Color, centerText: String, caption: String, modifier: Modifier = Modifier) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction ?: 0f, tween(900, easing = FastOutSlowInEasing)) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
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
        Text(label, color = C.Text, fontSize = 16.sp); Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

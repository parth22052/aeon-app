package app.helio.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected as semSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

enum class Tab(val label: String) { Today("Today"), Sleep("Sleep"), Age("Age"), Health("Health"), You("You") }

/** Floating translucent pill; highlight slides (spring) and the active icon pops. */
@Composable
fun FloatingTabBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth()
        .height(68.dp).background(Color(0xE6131A25), RoundedCornerShape(34.dp)).padding(6.dp)) {
        val itemW = maxWidth / Tab.entries.size
        val x by animateDpAsState(itemW * selected.ordinal, spring(dampingRatio = 0.75f, stiffness = 400f), label = "pill")
        Box(Modifier.offset(x = x).width(itemW).fillMaxHeight().background(Color(0xFF1E2C3A), RoundedCornerShape(28.dp)))
        Row(Modifier.fillMaxSize()) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val col by animateColorAsState(if (on) C.Teal else C.Dim, label = "c")
                val sc by animateFloatAsState(if (on) 1.15f else 1f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "s")
                Column(Modifier.width(itemW).fillMaxHeight().semantics { role = Role.Tab; semSelected = on; contentDescription = t.label }.clickable(remember { MutableInteractionSource() }, null) { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    TabIcon(t, col, 22.dp, Modifier.scale(sc))
                    Text(t.label, fontSize = 11.sp, color = col, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

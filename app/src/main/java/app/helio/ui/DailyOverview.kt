package app.helio.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.helio.data.DailyMetrics
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Calendar slots stay in place when a writer skips a day. */
internal fun calendarWeek(end: LocalDate): List<LocalDate> =
    (6 downTo 0).map { end.minusDays(it.toLong()) }

@Composable
internal fun StepWeek(dates: List<LocalDate>, days: List<DailyMetrics>) {
    val values = remember(dates, days) {
        val counts = days.associate { it.day to it.steps }
        dates.map { counts[it.toString()] }
    }
    val peak = values.filterNotNull().maxOrNull() ?: return
    Spacer(Modifier.height(Space.l))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        dates.forEachIndexed { index, date ->
            val steps = values[index]
            val selected = index == dates.lastIndex
            val color = if (selected) C.Blue else C.Blue.copy(alpha = 0.44f)
            val fraction by animateFloatAsState(
                targetValue = (steps ?: 0).toFloat() / peak.coerceAtLeast(1),
                animationSpec = tween(if (LocalMotion.current) 260 else 0), label = "Steps",
            )
            val description = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) +
                (steps?.let { ", $it steps" } ?: ", no reading")
            Column(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.BottomCenter) {
                    if (steps == null) {
                        Text("—", style = T.caption, color = C.Dim)
                    } else {
                        Box(Modifier.fillMaxWidth().height((48.dp * fraction).coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(Space.xs)).background(color))
                    }
                }
                Spacer(Modifier.height(Space.xs))
                Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = T.caption, color = if (selected) C.Text else C.Dim)
            }
        }
    }
}

@Composable
internal fun Disclosure(title: String, detail: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val motion = LocalMotion.current
    Column(
        Modifier.fillMaxWidth().then(if (motion) Modifier.animateContentSize(tween(220)) else Modifier),
        verticalArrangement = Arrangement.spacedBy(Space.cardGap),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control)).background(C.Card)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button) { expanded = !expanded }.padding(Space.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = T.headline, color = C.Text)
                Text(detail, style = T.caption, color = C.Dim)
            }
            Spacer(Modifier.width(Space.s))
            Text(if (expanded) "Hide" else "Show", style = T.bodyStrong, color = C.Teal)
        }
        if (expanded) content()
    }
}

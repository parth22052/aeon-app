package app.helio.ui

import androidx.compose.animation.animateContentSize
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.helio.data.DailyMetrics
import java.time.LocalDate

/** Calendar slots stay in place when a writer skips a day. */
internal fun calendarWeek(end: LocalDate): List<LocalDate> =
    (6 downTo 0).map { end.minusDays(it.toLong()) }

/** The selected day drives the entire Movement card, including its data source and energy. */
internal class StepHistory(today: LocalDate, weeksAgo: Int, index: Int, days: List<DailyMetrics>) {
    val dates = calendarWeek(today.minusWeeks(weeksAgo.toLong()))
    val selected = dates[index]
    private val records = days.associateBy { it.day }
    val record = records[selected.toString()]
    val counts = dates.map { records[it.toString()]?.steps?.toDouble() }
    val hasEarlier = days.any { it.day < dates.first().toString() && it.steps != null }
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

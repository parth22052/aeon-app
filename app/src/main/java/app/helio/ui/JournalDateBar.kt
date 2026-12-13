package app.helio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalFrame(nav: JournalNavigation?, content: @Composable ColumnScope.() -> Unit) {
    if (nav == null) {
        Column(Modifier.fillMaxSize(), content = content)
        return
    }
    val pull = rememberPullToRefreshState()
    var calendar by rememberSaveable { mutableStateOf(false) }
    val running = nav.cue == SyncCue.Running
    Column(Modifier.fillMaxSize().pullToRefresh(
        isRefreshing = running, state = pull, onRefresh = nav.refresh,
    )) {
        DateBar(nav, { pull.distanceFraction }) { calendar = true }
        content()
    }
    if (calendar) {
        ModalBottomSheet(
            onDismissRequest = { calendar = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = C.Card, contentColor = C.Text,
        ) {
            CalendarGrid(nav.dates) {
                nav.select(it)
                calendar = false
            }
        }
    }
}

@Composable
private fun DateBar(nav: JournalNavigation, progress: () -> Float, open: () -> Unit) {
    val dates = nav.dates
    val day = dates.selected
    val view = LocalView.current
    val motion = LocalMotion.current
    fun label(date: LocalDate) = date.format(DateTimeFormatter.ofPattern(
        if (date.year == dates.today.year) "EEE, d MMM" else "d MMM yyyy"))
    val pull = progress().coerceIn(0f, 1f)
    val pulling = pull > 0f && nav.cue == SyncCue.Date
    val busy = nav.cue == SyncCue.Running
    Box(Modifier.fillMaxWidth().padding(horizontal = Space.gutter).padding(bottom = Space.m),
        contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 360.dp).fillMaxWidth().glass(radius = 24.dp, tint = C.Teal),
            verticalAlignment = Alignment.CenterVertically) {
            DirectionButton(false, "Previous day", day > dates.earliest) {
                view.hapticSelect()
                nav.select(day.minusDays(1))
            }
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Open calendar", onClick = open)
                .semantics {
                    contentDescription = day.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy"))
                    liveRegion = LiveRegionMode.Polite
                    if (nav.cue != SyncCue.Date) stateDescription = nav.cue.label
                    if (!busy) customActions = listOf(CustomAccessibilityAction("Sync Health Connect") {
                        nav.refresh()
                        true
                    })
                }, contentAlignment = Alignment.Center) {
                AnimatedContent(nav.cue, transitionSpec = {
                    val ms = if (motion) 165 else 0
                    (fadeIn(tween(ms)) + scaleIn(tween(ms), initialScale = 0.95f)) togetherWith fadeOut(tween(ms / 2))
                }, label = "Sync feedback") { cue ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        when {
                            cue == SyncCue.Running && motion -> CircularProgressIndicator(
                                modifier = Modifier.size(17.dp), color = C.Teal, strokeWidth = 2.dp)
                            cue == SyncCue.Done -> CheckMark()
                            cue == SyncCue.Date && pulling -> CircularProgressIndicator(
                                progress = { pull }, modifier = Modifier.size(17.dp), color = C.Teal, strokeWidth = 2.dp)
                            cue == SyncCue.Date -> CalendarIcon()
                        }
                        if (cue == SyncCue.Date) {
                            AnimatedContent(day, transitionSpec = {
                                val dir = if (targetState > initialState) 1 else -1
                                val ms = if (motion) 175 else 0
                                (slideInHorizontally(tween(ms, easing = Ease.out)) { dir * it / 5 } + fadeIn(tween(ms))) togetherWith
                                    (slideOutHorizontally(tween(ms)) { -dir * it / 5 } + fadeOut(tween(ms / 2)))
                            }, label = "Journal day") { date ->
                                Text(label(date),
                                    style = T.bodyStrong, color = C.Text)
                            }
                        } else Text(cue.label, style = T.bodyStrong,
                            color = if (cue == SyncCue.Done || cue == SyncCue.Running) C.Teal else C.Amber)
                    }
                }
            }
            DirectionButton(true, "Next day", day < dates.today) {
                view.hapticSelect()
                nav.select(day.plusDays(1))
            }
        }
    }
}

@Composable
private fun DirectionButton(next: Boolean, label: String, enabled: Boolean, click: () -> Unit) {
    IconButton(onClick = click, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) {
        Canvas(Modifier.size(18.dp)) {
            val tint = if (enabled) C.TextSoft else C.Dim.copy(alpha = 0.4f)
            val dx = size.width * (if (next) 0.15f else -0.15f)
            val tip = Offset(center.x + dx, center.y)
            for (sign in listOf(-1, 1)) drawLine(tint, tip,
                Offset(center.x - dx, center.y + sign * size.height * 0.30f), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun CalendarIcon() {
    Canvas(Modifier.size(18.dp)) {
        val s = size.width
        val w = 1.5.dp.toPx()
        drawRoundRect(C.Teal, Offset(s * .09f, s * .17f), Size(s * .82f, s * .74f),
            CornerRadius(s * .14f), style = Stroke(w))
        drawLine(C.Teal, Offset(s * .1f, s * .41f), Offset(s * .9f, s * .41f), w)
        for (x in listOf(.3f, .7f)) drawLine(C.Teal, Offset(x * s, s * .06f),
            Offset(x * s, s * .26f), w, StrokeCap.Round)
        drawCircle(C.Teal, s * .085f, Offset(s * .35f, s * .65f))
    }
}

@Composable
private fun CheckMark() {
    Canvas(Modifier.size(19.dp)) {
        val s = size.width
        drawCircle(C.Teal)
        val joint = Offset(.42f * s, .68f * s)
        drawLine(C.OnAccent, Offset(.24f * s, .5f * s), joint, 2.dp.toPx(), StrokeCap.Round)
        drawLine(C.OnAccent, joint, Offset(.76f * s, .32f * s), 2.dp.toPx(), StrokeCap.Round)
    }
}

internal fun monthCells(month: YearMonth, locale: Locale): List<LocalDate?> {
    val first = month.atDay(1)
    val gap = Math.floorMod(first.dayOfWeek.value - WeekFields.of(locale).firstDayOfWeek.value, 7)
    val size = ((gap + month.lengthOfMonth() + 6) / 7) * 7
    return List(size) { i -> (i - gap + 1).takeIf(month::isValidDay)?.let(month::atDay) }
}

@Composable
internal fun CalendarGrid(dates: JournalDates, pick: (LocalDate) -> Unit) {
    val locale = Locale.getDefault()
    var page by rememberSaveable { mutableStateOf(YearMonth.from(dates.selected).toString()) }
    val month = YearMonth.parse(page)
    val view = LocalView.current
    val motion = LocalMotion.current
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(horizontal = Space.m).padding(bottom = Space.xl)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            DirectionButton(false, "Previous month", month > YearMonth.from(dates.earliest)) {
                page = month.minusMonths(1).toString()
            }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), style = T.headline, color = C.Text)
            DirectionButton(true, "Next month", month < YearMonth.from(dates.today)) {
                page = month.plusMonths(1).toString()
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = Space.s)) {
            repeat(7) { i ->
                val name = WeekFields.of(locale).firstDayOfWeek.plus(i.toLong()).getDisplayName(TextStyle.NARROW, locale)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(name, color = C.Dim, style = T.label)
                }
            }
        }
        Crossfade(month, animationSpec = tween(if (motion) 145 else 0), label = "Calendar month") { shown ->
            Column {
                monthCells(shown, locale).chunked(7).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { date ->
                            if (date == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                val available = date in dates.earliest..dates.today
                                val active = date == dates.selected
                                val recorded = date in dates.recordedDays
                                val tint = when {
                                    active -> C.OnAccent
                                    !available -> C.Dim.copy(alpha = .42f)
                                    date == dates.today -> C.Teal
                                    else -> C.Text
                                }
                                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                                    .clickable(enabled = available, role = Role.Button) { view.hapticSelect(); pick(date) }
                                    .semantics {
                                        selected = active
                                        contentDescription = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy"))
                                        if (available) stateDescription = if (recorded) "Data recorded" else "No saved readings"
                                    }, contentAlignment = Alignment.Center) {
                                    Column(Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp)
                                        .background(if (active) C.Teal else Color.Transparent, CircleShape),
                                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(date.dayOfMonth.toString(), style = T.bodyStrong, color = tint)
                                        Spacer(Modifier.height(Space.xxs))
                                        Box(Modifier.size(4.dp).background(when {
                                            !recorded -> Color.Transparent
                                            active -> C.OnAccent
                                            else -> C.Teal
                                        }, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = C.Hairline, modifier = Modifier.padding(vertical = Space.s))
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.m), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(C.Teal, CircleShape))
            Spacer(Modifier.width(Space.s))
            Text("Recorded days", style = T.caption, color = C.TextSoft, modifier = Modifier.weight(1f))
            TextButton(onClick = { pick(dates.today) }) { Text("Today", style = T.bodyStrong, color = C.Teal) }
        }
    }
}

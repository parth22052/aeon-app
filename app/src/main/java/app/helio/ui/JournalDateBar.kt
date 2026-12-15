package app.helio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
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

internal val LocalPageActive = compositionLocalOf { true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalFrame(nav: JournalNavigation?, title: String, content: @Composable ColumnScope.() -> Unit) {
    if (nav == null) {
        Column(Modifier.fillMaxSize(), content = content)
        return
    }
    val pull = rememberPullToRefreshState()
    val active = LocalPageActive.current
    var calendar by remember(active) { mutableStateOf(false) }
    if (calendar) BackHandler { calendar = false }
    BoxWithConstraints(Modifier.fillMaxSize().pullToRefresh(
        isRefreshing = nav.cue == SyncCue.Running, enabled = !calendar, state = pull, onRefresh = nav.refresh,
    )) {
        val inner = maxWidth - Space.l * 2
        val stacked = inner < 300.dp || LocalDensity.current.fontScale > 1.5f
        val pillWidth = if (stacked) inner.coerceAtMost(262.dp) else (inner * .5f).coerceIn(168.dp, 222.dp)
        val titleHeight = if (stacked) 56.dp else 0.dp
        Column(if (calendar) Modifier.clearAndSetSemantics {} else Modifier) {
            DateBar(nav, title, pillWidth, titleHeight, { pull.distanceFraction }, calendar) { calendar = true }
            Column(Modifier.fillMaxSize(), content = content)
        }
        CalendarOverlay(nav, calendar, pillWidth, titleHeight) { calendar = false }
    }
}

@Composable
private fun BoxScope.CalendarOverlay(nav: JournalNavigation, open: Boolean, pillWidth: Dp, titleHeight: Dp, close: () -> Unit) {
    val motion = LocalMotion.current
    val reveal = animateFloatAsState(if (open) 1f else 0f,
        tween(if (!motion) 0 else if (open) 340 else 230, easing = Ease.drawer), label = "Calendar reveal")
    val visible by remember { derivedStateOf { reveal.value > 0f } }
    if (!visible && !open) return
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }
        .background(C.Bg.copy(alpha = .72f))
        .clickable(remember { MutableInteractionSource() }, indication = null,
            onClickLabel = "Close calendar", onClick = close))
    // Measure the month once at full width. The glass mask grows from the pill without
    // reflowing the calendar or displacing the journal underneath.
    Box(Modifier.align(Alignment.TopCenter).padding(horizontal = Space.l)
        .padding(top = Space.m + titleHeight, bottom = 92.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        .widthIn(max = 440.dp)
        .graphicsLayer { alpha = (reveal.value * 4f).coerceAtMost(1f) }
        .dateGlass(calendar = true)
        .layout { measurable, constraints ->
            val month = measurable.measure(constraints)
            val t = reveal.value
            val w = lerp(pillWidth.roundToPx().coerceAtMost(month.width), month.width, t * (2f - t))
            val h = lerp(48.dp.roundToPx().coerceAtMost(month.height), month.height, t)
            layout(w, h) { month.place((w - month.width) / 2, 0) }
        }
        .graphicsLayer { alpha = ((reveal.value - .22f) / .78f).coerceIn(0f, 1f) }
        .semantics { paneTitle = "Calendar" }) {
        CalendarGrid(nav.dates, close) {
            nav.select(it)
            close()
        }
    }
}

@Composable
private fun DateBar(nav: JournalNavigation, title: String, width: Dp, titleHeight: Dp, progress: () -> Float, expanded: Boolean, toggle: () -> Unit) {
    val dates = nav.dates
    val day = dates.selected
    val view = LocalView.current
    val motion = LocalMotion.current
    val pull = progress().coerceIn(0f, 1f)
    val pulling = pull > 0f && nav.cue == SyncCue.Date
    val busy = nav.cue == SyncCue.Running
    val measure = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(top = Space.m, bottom = Space.m)) {
        val density = LocalDensity.current
        val side = if (titleHeight > 0.dp) maxWidth - 56.dp else (maxWidth - width) / 2 - 6.dp
        val style = remember(measure, title, side, density) {
            val base = T.display.copy(fontFamily = FontFamily.Serif)
            val limit = with(density) { side.toPx() }
            // Actual shaped text can be wider than proportional estimates at large font scales.
            val cap = with(density) { 34.dp.toPx().toSp().value.toInt() }.coerceIn(10, 34)
            var low = 10
            var high = cap
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (measure.measure(title, base.copy(fontSize = mid.sp)).size.width <= limit - 1f) low = mid
                else high = mid - 1
            }
            base.copy(fontSize = low.sp, lineHeight = low.sp * 1.18f)
        }
        val labelStyle = if (width < 221.dp) T.label else T.bodyStrong
        fun fits(text: String) = measure.measure(text, labelStyle).size.width <= with(density) { (width - 124.dp).toPx() }
        fun label(date: LocalDate): String {
            val formats = if (date.year == dates.today.year) listOf("EEE, d MMM", "d MMM", "d/M")
                else listOf("d MMM yy", "d/M/yy", "d/M")
            return formats.map { date.format(DateTimeFormatter.ofPattern(it)) }.firstOrNull { fits(it) } ?: date.dayOfMonth.toString()
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.TopCenter).height(48.dp).fillMaxWidth()) {
                Text(title, Modifier.align(Alignment.CenterStart).widthIn(max = side.coerceAtLeast(0.dp)),
                    style = style, color = C.Text, maxLines = 1)
                Box(Modifier.align(Alignment.CenterEnd)) { ProfileButton() }
            }
            Row(Modifier.padding(top = titleHeight).width(width).dateGlass(),
                verticalAlignment = Alignment.CenterVertically) {
                DirectionButton(false, "Previous day", !expanded && day > dates.earliest) {
                    view.hapticSelect()
                    nav.select(day.minusDays(1))
                }
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "Close calendar" else "Open calendar",
                        onClick = { view.hapticSelect(); toggle() })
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
                                cue == SyncCue.Running -> Text("↻", color = C.Teal, style = T.label)
                                else -> Text("!", color = C.Amber, style = T.label)
                            }
                            if (cue == SyncCue.Date) {
                                AnimatedContent(day, transitionSpec = {
                                    val dir = if (targetState > initialState) 1 else -1
                                    val ms = if (motion) 175 else 0
                                    (slideInHorizontally(tween(ms, easing = Ease.out)) { dir * it / 5 } + fadeIn(tween(ms))) togetherWith
                                        (slideOutHorizontally(tween(ms)) { -dir * it / 5 } + fadeOut(tween(ms / 2)))
                                }, label = "Journal day") { date ->
                                    val text = label(date)
                                    if (text.isNotEmpty()) Text(text, style = labelStyle, color = C.Text, maxLines = 1)
                                }
                            } else if (fits(cue.label)) Text(cue.label, style = labelStyle,
                                color = if (cue == SyncCue.Done || cue == SyncCue.Running) C.Teal else C.Amber)
                        }
                    }
                }
                DirectionButton(true, "Next day", !expanded && day < dates.today) {
                    view.hapticSelect()
                    nav.select(day.plusDays(1))
                }
            }
        }
    }
}

@Composable
internal fun DirectionButton(next: Boolean, label: String, enabled: Boolean, click: () -> Unit) {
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
internal fun CalendarGrid(dates: JournalDates, close: () -> Unit, pick: (LocalDate) -> Unit) {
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
        val compact = LocalDensity.current.fontScale > 1.15f
        if (compact) RecordedDaysKey()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!compact) RecordedDaysKey()
            Spacer(Modifier.weight(1f))
            TextButton(onClick = close) { Text("Close", style = T.bodyStrong, color = C.TextSoft) }
            TextButton(onClick = { pick(dates.today) }) { Text("Today", style = T.bodyStrong, color = C.Teal) }
        }
    }
}

@Composable
private fun RecordedDaysKey() {
    Row(Modifier.padding(start = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(C.Teal, CircleShape))
        Spacer(Modifier.width(Space.s))
        Text("Recorded days", style = T.caption, color = C.TextSoft)
    }
}

package app.helio.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.helio.data.DailyMetrics
import app.helio.data.SyncStatus
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay

/** All three journals use the same seven slots. Picking a point never moves it under the finger. */
internal class JournalDates(val today: LocalDate, recorded: Set<LocalDate>, requested: LocalDate?) {
    val weeksBack: Int
    val selected: LocalDate
    val recordedDays = recorded.filterTo(mutableSetOf()) { it <= today }
    private val oldest = minOf(today.minusDays(29), recordedDays.minOrNull() ?: today)
    val earliest = today.minusDays(ChronoUnit.DAYS.between(oldest, today) / 7 * 7 + 6)
    init {
        selected = (requested ?: today).coerceIn(earliest, today)
        weeksBack = (ChronoUnit.DAYS.between(selected, today) / 7).toInt()
    }
    val week = calendarWeek(today.minusWeeks(weeksBack.toLong()))
    val index = week.indexOf(selected)
    val isToday get() = selected == today
    val weekLabel: String
        get() {
            val start = week.first()
            val end = week.last()
            val left = start.format(DateTimeFormatter.ofPattern(if (start.month == end.month) "d" else "d MMM"))
            return "$left – " + end.format(DateTimeFormatter.ofPattern("d MMM"))
        }
}

internal enum class SyncCue(val label: String) {
    Date(""), Running("Syncing"), Done("Synced"), Partial("Partial sync"), Empty("No data"), Access("Check access"), Failed("Sync failed")
}

/** A cached successful sync on app launch is not a new completion. */
internal fun syncTransition(previous: SyncStatus?, current: SyncStatus?, pending: Boolean): SyncCue {
    if (current?.state == "SYNCING") return SyncCue.Running
    val fresh = previous != null && current?.lastGoodSyncMs != null &&
        (current.lastGoodSyncMs > (previous.lastGoodSyncMs ?: 0))
    if (!pending && previous?.state != "SYNCING" && !fresh) return SyncCue.Date
    return when (current?.state) {
        "IDLE" -> if (fresh) SyncCue.Done else SyncCue.Date
        "HC_EMPTY" -> SyncCue.Empty
        "CANCELLED" -> SyncCue.Date
        "PARTIAL" -> SyncCue.Partial
        "NO_PERMISSION", "HC_UNAVAILABLE" -> SyncCue.Access
        else -> SyncCue.Failed
    }
}

internal class JournalNavigation(
    val dates: JournalDates,
    val select: (LocalDate) -> Unit,
    val cue: SyncCue,
    val refresh: () -> Unit,
)

internal val LocalJournal = compositionLocalOf<JournalNavigation?> { null }

@Composable
internal fun rememberJournal(
    days: List<DailyMetrics>, status: SyncStatus? = null, onSync: () -> Unit = {},
): JournalNavigation {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    LaunchedEffect(today) {
        val midnight = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        delay((midnight - System.currentTimeMillis()).coerceAtLeast(1))
        today = LocalDate.now()
    }
    // Null follows the local day across midnight. A deliberately selected past date stays pinned.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val recorded = remember(days) { days.mapTo(mutableSetOf()) { LocalDate.parse(it.day) } }
    val dates = remember(today, recorded, picked) { JournalDates(today, recorded, picked?.let(LocalDate::parse)) }
    var previous by remember { mutableStateOf<SyncStatus?>(null) }
    var cue by remember { mutableStateOf(SyncCue.Date) }
    LaunchedEffect(status) {
        cue = syncTransition(previous, status, cue == SyncCue.Running)
        previous = status
    }
    LaunchedEffect(cue) {
        when (cue) {
            SyncCue.Date -> Unit
            SyncCue.Running -> {
                delay(90_000)
                cue = SyncCue.Failed
            }
            else -> {
                delay(if (cue == SyncCue.Done) 1050 else 2200)
                cue = SyncCue.Date
            }
        }
    }
    return JournalNavigation(dates, { day ->
        picked = day.coerceIn(dates.earliest, today).takeUnless { it == today }?.toString()
    }, cue, {
        if (cue != SyncCue.Running) {
            cue = SyncCue.Running
            onSync()
        }
    })
}

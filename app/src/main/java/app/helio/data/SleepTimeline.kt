package app.helio.data

import androidx.health.connect.client.records.SleepSessionRecord
import androidx.room.TypeConverter
import kotlin.math.roundToInt

enum class SleepPhase(val label: String) {
    Awake("Awake"), Rem("REM"), Light("Light"), Deep("Deep"), Sleeping("Unstaged");

    companion object {
        fun from(stage: Int) = when (stage) {
            SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> Awake
            SleepSessionRecord.STAGE_TYPE_REM -> Rem
            SleepSessionRecord.STAGE_TYPE_LIGHT -> Light
            SleepSessionRecord.STAGE_TYPE_DEEP -> Deep
            SleepSessionRecord.STAGE_TYPE_SLEEPING -> Sleeping
            else -> null
        }
    }
}

data class SleepInterval(
    val start: Long, val end: Long, val phase: SleepPhase,
    val heartRate: Double? = null, val breathing: Double? = null,
)

/** Epoch milliseconds preserve stage boundaries across midnight and clock changes. */
data class SleepTimeline(val start: Long, val end: Long, val intervals: List<SleepInterval>) {
    val duration get() = end - start

    fun timeAt(fraction: Float): Long = start +
        (duration * fraction.coerceIn(0f, 1f)).toLong().coerceAtMost((duration - 1).coerceAtLeast(0))

    fun intervalAt(time: Long) = intervals.indexOfFirst { time >= it.start && time < it.end }

    fun durationOf(phase: SleepPhase) = intervals.sumOf { if (it.phase == phase) it.end - it.start else 0L }
    val asleepMillis get() = duration - durationOf(SleepPhase.Awake)
    val asleepMinutes get() = (asleepMillis / 60_000.0).roundToInt()
    fun minutes(phase: SleepPhase): Int? {
        if (intervals.isEmpty()) return null
        if (phase != SleepPhase.Awake && intervals.none {
                it.phase == SleepPhase.Deep || it.phase == SleepPhase.Light || it.phase == SleepPhase.Rem
            }) return null
        return (durationOf(phase) / 60_000.0).roundToInt()
    }

    companion object {
        /** Only explicit wake time is subtracted. Gaps in the record stay blank on the chart. */
        fun from(session: SleepSessionRecord): SleepTimeline {
            val start = session.startTime.toEpochMilli()
            val end = session.endTime.toEpochMilli()
            val spans = mutableListOf<SleepInterval>()
            for (stage in session.stages.sortedBy { it.startTime }) {
                val phase = SleepPhase.from(stage.stage) ?: continue
                val previous = spans.lastOrNull()
                val a = maxOf(previous?.end ?: start, stage.startTime.toEpochMilli())
                val b = minOf(end, stage.endTime.toEpochMilli())
                if (b <= a) continue
                if (previous?.phase == phase && previous.end == a) {
                    spans[spans.lastIndex] = previous.copy(end = b)
                } else spans += SleepInterval(a, b, phase)
            }
            return SleepTimeline(start, end, spans)
        }
    }

    /** Each sample belongs to at most one interval. Never substitute a daily average. */
    fun withVitals(heart: List<Pair<Long, Double>>, breath: List<Pair<Long, Double>>): SleepTimeline {
        val pulse = heart.sortedBy { it.first }.iterator()
        val respiratory = breath.sortedBy { it.first }.iterator()
        fun Iterator<Pair<Long, Double>>.averager(): (SleepInterval) -> Double? {
            fun nextSample() = if (hasNext()) next() else null
            var sample = nextSample()
            return { interval ->
                var sum = 0.0
                var count = 0
                while (true) {
                    val (time, value) = sample ?: break
                    if (time >= interval.end) break
                    if (time >= interval.start) { sum += value; count++ }
                    sample = nextSample()
                }
                if (count == 0) null else sum / count
            }
        }
        val bpm = pulse.averager()
        val rate = respiratory.averager()
        return copy(intervals = intervals.map { it.copy(heartRate = bpm(it), breathing = rate(it)) })
    }
}

/** A night's intervals are always read and replaced atomically with the daily totals. */
class SleepTimelineConverter {
    @TypeConverter
    fun encode(night: SleepTimeline): String = buildString {
        append("${night.start},${night.end}")
        for (s in night.intervals) {
            append(";${s.start},${s.end},${s.phase.name},${s.heartRate ?: ""},${s.breathing ?: ""}")
        }
    }

    @TypeConverter
    fun decode(value: String): SleepTimeline {
        val rows = value.split(';')
        val (start, end) = rows.first().split(',')
        return SleepTimeline(start.toLong(), end.toLong(), rows.drop(1).map { row ->
            val (a, b, phase, pulse, breathing) = row.split(',')
            SleepInterval(a.toLong(), b.toLong(), SleepPhase.valueOf(phase), pulse.toDoubleOrNull(), breathing.toDoubleOrNull())
        })
    }
}

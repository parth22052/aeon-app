package app.helio.data

import java.time.LocalDate

/** Sample-data mode: clearly fake rows so UI can be built before the strap arrives. */
object SampleData {
    fun days(n: Int = 200, today: LocalDate = LocalDate.now()): List<DailyMetrics> = (0 until n).map { i ->
        val d = today.minusDays(i.toLong())
        // Skin temperature stays null on purpose: Zepp does not write it to Health Connect and the
        // reader does not request it, so a seeded value here would be a fabricated health reading.
        DailyMetrics(d.toString(), 56 + (i * 7 % 5), 58.0 + (i * 13 % 14), 400 + (i * 17 % 90),
            6000 + (i * 911 % 5000), 96.5 + (i % 3) * 0.5, null, 14.5 + (i % 3) * 0.3, 8.0 + (i % 5))
    }
}

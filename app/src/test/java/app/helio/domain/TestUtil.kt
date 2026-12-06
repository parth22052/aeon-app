package app.helio.domain

import app.helio.data.DailyMetrics

/** Builds a chronological series (oldest first). */
fun series(n: Int, rhr: (Int) -> Int? = { 55 }, hrv: (Int) -> Double? = { 60.0 }, sleep: (Int) -> Int? = { 450 },
           temp: (Int) -> Double? = { null }, resp: (Int) -> Double? = { null }) =
    (0 until n).map { i -> DailyMetrics("d%03d".format(i), rhr(i), hrv(i), sleep(i), 5000, null, temp(i), resp(i), null) }

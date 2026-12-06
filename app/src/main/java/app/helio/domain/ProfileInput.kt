package app.helio.domain

/** Validates the settings form. Returns an error text or null. */
object ProfileInput {
    fun validate(birthYear: String, maxHr: String, sleepNeedMin: Int, thisYear: Int): String? {
        val y = birthYear.toIntOrNull() ?: return "Birth year must be a number like 1998"
        val age = thisYear - y
        if (age < 18 || age > 90) return "Birth year gives an age outside 18 to 90"
        if (maxHr.isNotBlank()) { val m = maxHr.toIntOrNull(); if (m == null || m !in 120..230) return "Max heart rate must be 120 to 230, or left empty" }
        if (sleepNeedMin !in 360..600) return "Sleep need must be 6 to 10 hours"
        return null
    }
}

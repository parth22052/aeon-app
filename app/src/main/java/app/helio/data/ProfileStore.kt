package app.helio.data

import android.content.Context
import app.helio.domain.Profile
import java.time.LocalDate

/** User profile in plain SharedPreferences (stays on the phone). */
class ProfileStore(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("aeon_profile", Context.MODE_PRIVATE)

    fun birthYear(): Int = p.getInt("birthYear", 2002)
    fun load(): Profile = Profile(
        age = LocalDate.now().year - birthYear(), male = p.getBoolean("male", true),
        maxHr = p.getInt("maxHr", 0).takeIf { it > 0 }, sleepNeedMin = p.getInt("sleepNeed", 480))

    fun save(birthYear: Int, male: Boolean, maxHr: Int?, sleepNeedMin: Int) {
        p.edit().putInt("birthYear", birthYear).putBoolean("male", male).putInt("maxHr", maxHr ?: 0).putInt("sleepNeed", sleepNeedMin).apply()
    }
}

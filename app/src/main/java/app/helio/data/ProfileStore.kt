package app.helio.data

import android.content.Context
import app.helio.domain.Profile
import java.time.LocalDate

/** User profile in plain SharedPreferences (stays on the phone). */
class ProfileStore(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("aeon_profile", Context.MODE_PRIVATE)

    fun birthYear(): Int = p.getInt("birthYear", 2002)
    fun practiced(day: LocalDate, metric: String) = p.getBoolean("practice.$day.$metric", false)

    fun setPracticed(day: LocalDate, metric: String, done: Boolean) {
        val key = "practice.$day.$metric"
        val edit = p.edit()
        if (done) edit.putBoolean(key, true) else edit.remove(key)
        edit.apply()
    }
    fun load(): Profile = Profile(
        age = LocalDate.now().year - birthYear(), male = p.getBoolean("male", true),
        maxHr = p.getInt("maxHr", 0).takeIf { it > 0 }, sleepNeedMin = p.getInt("sleepNeed", 480))

    /** Which strap Aeon draws for this person. A choice made once, not a setting to keep visiting. */
    fun strapLook(): String? = p.getString("strapLook", null)
    fun saveStrapLook(id: String) { p.edit().putString("strapLook", id).apply() }

    fun save(birthYear: Int, male: Boolean, maxHr: Int?, sleepNeedMin: Int) {
        p.edit().putInt("birthYear", birthYear).putBoolean("male", male).putInt("maxHr", maxHr ?: 0).putInt("sleepNeed", sleepNeedMin).apply()
    }
}

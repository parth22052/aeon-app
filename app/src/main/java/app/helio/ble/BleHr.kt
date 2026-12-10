package app.helio.ble

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The live strap link, as the whole process sees it. The service writes the state, the screen reads
 * it, and the last device the user chose survives a restart so a session is one tap away.
 */
object BleHr {
    /** A sample older than this is not live any more, and the screen must stop showing it as a number. */
    const val STALE_MS = 15_000L

    private val _state = MutableStateFlow<BleHrState>(BleHrState.Idle)
    val state: StateFlow<BleHrState> = _state.asStateFlow()

    fun set(s: BleHrState) { _state.value = s }

    /** Result of the one-tap find-my-device probe. Diagnostic text, never a feature. */
    private val _probe = MutableStateFlow<String?>(null)
    val probe: StateFlow<String?> = _probe.asStateFlow()
    fun setProbe(s: String?) { _probe.value = s }

    /** True when the last sample is recent enough to be shown as the current heart rate. */
    fun fresh(s: BleHrState, nowMs: Long = System.currentTimeMillis()): Boolean =
        s is BleHrState.Live && nowMs - s.atMs <= STALE_MS

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("aeon_ble", Context.MODE_PRIVATE)

    /**
     * The last battery the strap reported, with when it was read.
     *
     * Battery is a slow-moving display value, and holding a GATT link open to poll it would cost more
     * than it is worth: the link is the scarce resource, not the reading. So every reading is cached
     * here, and the home page shows the last one with its time, which makes an old number visibly old
     * instead of silently wrong.
     */
    data class CachedBattery(val percent: Int, val atMs: Long)

    fun cachedBattery(ctx: Context): CachedBattery? {
        val p = prefs(ctx)
        val pct = p.getInt("battery_pct", -1)
        val at = p.getLong("battery_at", 0L)
        return if (pct in 0..100 && at > 0L) CachedBattery(pct, at) else null
    }

    fun rememberBattery(ctx: Context, percent: Int, atMs: Long = System.currentTimeMillis()) {
        prefs(ctx).edit().putInt("battery_pct", percent).putLong("battery_at", atMs).apply()
    }

    fun lastDevice(ctx: Context): BleDevice? {
        val p = prefs(ctx)
        val a = p.getString("address", null) ?: return null
        val n = p.getString("name", null) ?: a
        return BleDevice(a, n, true)
    }

    fun rememberDevice(ctx: Context, d: BleDevice) {
        prefs(ctx).edit().putString("address", d.address).putString("name", d.name).apply()
    }

    fun forgetDevice(ctx: Context) {
        prefs(ctx).edit().remove("address").remove("name").apply()
    }
}

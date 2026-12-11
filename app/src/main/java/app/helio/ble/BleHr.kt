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

    private val latestBattery = MutableStateFlow<CachedBattery?>(null)
    val batteryReadings = latestBattery.asStateFlow()

    fun cachedBattery(ctx: Context): CachedBattery? {
        val p = prefs(ctx)
        val pct = p.getInt("battery_pct", -1)
        val at = p.getLong("battery_at", 0L)
        return if (pct in 0..100 && at > 0L) CachedBattery(pct, at) else null
    }

    fun rememberBattery(ctx: Context, percent: Int, atMs: Long = System.currentTimeMillis()) {
        prefs(ctx).edit().putInt("battery_pct", percent).putLong("battery_at", atMs).apply()
        latestBattery.value = CachedBattery(percent, atMs)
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

    /**
     * The GATT services the strap actually declared on the last connection, as short UUIDs.
     *
     * This is what the capability list on the strap screen shows: facts the device reported about
     * itself, not a menu Aeon invented. A strap that stops declaring a service is visible here the
     * next time it connects.
     */
    fun rememberServices(ctx: Context, uuids: List<String>) {
        prefs(ctx).edit().putString("services", uuids.joinToString(",")).putLong("services_at", System.currentTimeMillis()).apply()
    }

    fun services(ctx: Context): List<String> =
        prefs(ctx).getString("services", null)?.split(",")?.filter { it.isNotBlank() }.orEmpty()

    fun servicesAt(ctx: Context): Long = prefs(ctx).getLong("services_at", 0L)

    /**
     * What the strap's own, non-standard services declared on the last connection: each
     * characteristic's UUID with the properties and permissions the device reported for it.
     *
     * This is an inventory and nothing else. Aeon does not read, write, subscribe to or authenticate
     * against any of these characteristics: the list exists to say what the device claims to allow,
     * which is the only way to know whether anything there is open without Zepp's handshake.
     */
    fun rememberChars(ctx: Context, lines: List<String>) {
        prefs(ctx).edit().putString("chars", lines.joinToString("\n")).putLong("chars_at", System.currentTimeMillis()).apply()
    }

    fun chars(ctx: Context): List<String> =
        prefs(ctx).getString("chars", null)?.split("\n")?.filter { it.isNotBlank() }.orEmpty()

    fun charsAt(ctx: Context): Long = prefs(ctx).getLong("chars_at", 0L)

    fun forgetDevice(ctx: Context) {
        prefs(ctx).edit().remove("address").remove("name").apply()
    }
}

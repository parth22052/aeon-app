package app.helio.data

/**
 * Which app wrote a value, and what to call it on screen.
 *
 * The strap reaches Health Connect only through Zepp, so a Zepp-written value carries no label:
 * unmarked means the strap. Anything else is named, because a number from the phone sitting in a
 * card that reads as the strap's is the thing that misleads.
 */
object Origins {
    /**
     * Package-name fragments of the apps that carry the strap's data. Matched as fragments rather
     * than exact names: Zepp has shipped under more than one package, and a renamed build must not
     * turn every strap value into a phone value.
     */
    private val STRAP_APPS = listOf("zepp", "huami", "amazfit", "mi.health", "xiaomi")

    /** Apps that measure on the phone itself, which the marker can name in one word. */
    private val PHONE_APPS = listOf(
        "com.google.android.apps.fitness" to "phone",
        "com.google.android.apps.healthdata" to "phone",
        "com.sec.android.app.shealth" to "phone",
        "com.samsung.android.wearable" to "phone",
        "com.fitbit.FitbitMobile" to "phone",
        "com.garmin.android.apps.connectmobile" to "phone",
    )

    /**
     * The live strap link over the standard Bluetooth heart rate service. Not a package name, but the
     * strap all the same, so a value from it carries no marker.
     */
    const val BLE = "ble:heart-rate"

    fun isStrap(pkg: String?): Boolean =
        pkg == BLE || (pkg != null && STRAP_APPS.any { pkg.contains(it, ignoreCase = true) })

    /** True when this package needs a marker, i.e. it is known and is not the strap. */
    fun isMarked(pkg: String?): Boolean = !pkg.isNullOrBlank() && !isStrap(pkg)

    /**
     * "from phone", "from <package>", or null when the strap wrote it and there is nothing to say.
     * A package we cannot place is named as it is rather than guessed at: calling an unknown app
     * "phone" would be a claim the app cannot support.
     */
    fun marker(pkg: String?): String? = when {
        pkg.isNullOrBlank() -> null
        isStrap(pkg) -> null
        // A package name is an identifier for developers, not a sentence for a reader, so an app we
        // cannot place is described rather than printed. The value is still marked as not the
        // strap's, which is the part that matters.
        else -> "from " + (PHONE_APPS.firstOrNull { it.first.equals(pkg, ignoreCase = true) }?.second ?: "another app")
    }

    /**
     * The one source a displayed value may come from: the strap when it wrote anything for the
     * period, otherwise the single other app with the most records, with the package name breaking
     * a tie so the choice is stable across syncs. Never a blend of two apps.
     *
     * [byOrigin] maps a package name to how many records it wrote for the period.
     */
    fun pick(byOrigin: Map<String, Int>): String? = when {
        byOrigin.isEmpty() -> null
        else -> byOrigin.keys.firstOrNull { isStrap(it) }
            ?: byOrigin.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .first().key
    }
}

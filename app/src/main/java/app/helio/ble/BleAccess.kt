package app.helio.ble

import android.Manifest.permission
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast

/** Discovery reads device names. A known address and battery reads only need connect access. */
internal object BleAccess {
    // SDK is supplied explicitly so the permission matrix is testable on the JVM.
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    private fun usesNearbyDevices(sdk: Int) = sdk >= Build.VERSION_CODES.S

    fun required(scan: Boolean, sdk: Int): List<String> {
        if (usesNearbyDevices(sdk)) {
            return if (scan) listOf(permission.BLUETOOTH_SCAN, permission.BLUETOOTH_CONNECT)
            else listOf(permission.BLUETOOTH_CONNECT)
        }
        return when {
            !scan -> emptyList()
            sdk >= Build.VERSION_CODES.Q -> listOf(permission.ACCESS_FINE_LOCATION)
            else -> listOf(permission.ACCESS_COARSE_LOCATION)
        }
    }

    fun granted(context: Context, scan: Boolean): Boolean =
        required(scan, Build.VERSION.SDK_INT).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun accepted(scan: Boolean, sdk: Int, result: Map<String, Boolean>): Boolean =
        result.isNotEmpty() && required(scan, sdk).all { result[it] == true }
}

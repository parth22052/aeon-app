package app.helio.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import app.helio.ble.*

/** Preserve the requested action over a system permission dialog, including activity recreation. */
@Composable
internal fun rememberStrapRequest(): (BleDevice?) -> Unit {
    val context = LocalContext.current
    var address by rememberSaveable { mutableStateOf<String?>(null) }
    fun start(device: BleDevice?) {
        if (device == null) BleHrService.scan(context) else BleHrService.connect(context, device)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val scan = address == null
        if (!BleAccess.accepted(scan, Build.VERSION.SDK_INT, result) || !BleAccess.granted(context, scan)) {
            BleHr.set(BleHrState.NoPermission)
        } else if (scan) {
            start(null)
        } else {
            // Never connect to a different device if the saved strap changed in the meantime.
            BleHr.lastDevice(context)?.takeIf { it.address == address }?.let { start(it) }
        }
    }
    return { device ->
        val scan = device == null
        address = device?.address
        if (BleAccess.granted(context, scan)) start(device)
        else ask.launch(BleAccess.required(scan, Build.VERSION.SDK_INT).toTypedArray())
    }
}

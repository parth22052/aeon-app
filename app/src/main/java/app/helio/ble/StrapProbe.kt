package app.helio.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.StateFlow

/**
 * Reads what the strap advertises and nothing more.
 *
 * This build is deliberately read-only: it connects, discovers services, and reports the types and
 * the operations each one declares. It does not read a single characteristic value, it holds no auth
 * key, and it sends nothing to the strap. Reading values and the authenticated capability read are a
 * later step, with their own handling of what leaves the phone.
 *
 * This file only wires the platform to [ProbeController], which owns every decision. Nothing here
 * decides what the user sees, which run is current, or which link may be closed.
 */
object StrapProbe {

    private val platform = AndroidBle
    private val controller = ProbeController(platform, platform, MainThreadClock)

    val state: StateFlow<ProbeState> = controller.state

    fun start(ctx: Context, address: String) {
        platform.ctx = ctx.applicationContext
        controller.start(address)
    }

    fun stop() = controller.stop()

    /** The Bluetooth connect permission, the adapter and the GATT callbacks, as the controller needs them. */
    private object AndroidBle : ProbeTransport, ProbePermissions {

        var ctx: Context? = null

        override fun granted(): Boolean {
            val c = ctx ?: return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            return c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        }

        override fun adapterEnabled(): Boolean {
            val c = ctx ?: return false
            val adapter = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return false
            return adapter.isEnabled
        }

        @SuppressLint("MissingPermission")
        override fun connect(address: String, listener: ProbeListener): ProbeLink {
            val c = ctx ?: throw IllegalStateException("No context for the strap connection")
            val adapter = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
                ?: throw IllegalStateException("This phone has no Bluetooth adapter")
            // Throws IllegalArgumentException when the address is not one this phone can reach.
            val device = adapter.getRemoteDevice(address)
            return GattLink(device).also { it.open(c, listener) }
        }
    }

    /**
     * One GATT link. Its own callbacks are dropped the moment it is closed, so a disconnect we caused
     * by closing it is never reported back as the strap dropping the link.
     */
    private class GattLink(private val device: BluetoothDevice) : ProbeLink {

        private var gatt: BluetoothGatt? = null
        private var listener: ProbeListener? = null

        @SuppressLint("MissingPermission")
        fun open(ctx: Context, listener: ProbeListener) {
            this.listener = listener
            val callback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                    val l = this@GattLink.listener ?: return
                    when (newState) {
                        BluetoothProfile.STATE_CONNECTED -> l.onConnected(this@GattLink, status)
                        BluetoothProfile.STATE_DISCONNECTED -> l.onDisconnected(this@GattLink, status)
                    }
                }

                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    val l = this@GattLink.listener ?: return
                    l.onServicesDiscovered(this@GattLink, status) { g.services.orEmpty().map { it.toFact() } }
                }
            }
            gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(ctx, false, callback)
            }
        }

        override fun discoverServices(): Boolean = gatt?.discoverServices() ?: false

        @SuppressLint("MissingPermission")
        override fun disconnect() {
            gatt?.let { runCatching { it.disconnect() } }
        }

        @SuppressLint("MissingPermission")
        override fun close() {
            val g = gatt ?: return
            gatt = null
            listener = null
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
    }

    /** Timers on the main looper, which is where GATT callbacks and Compose both live. */
    private object MainThreadClock : ProbeClock {
        private val handler = Handler(Looper.getMainLooper())

        override fun after(delayMs: Long, task: () -> Unit): ProbeTimer {
            val runnable = Runnable { task() }
            handler.postDelayed(runnable, delayMs)
            return object : ProbeTimer {
                override fun cancel() {
                    handler.removeCallbacks(runnable)
                }
            }
        }
    }
}

/** The strap's declared types and operations, and nothing that was read from it. */
private fun BluetoothGattService.toFact() = ServiceFact(
    uuid = uuid.toString(),
    characteristics = characteristics.orEmpty().map { c ->
        CharFact(
            uuid = c.uuid.toString(),
            properties = c.properties,
            permissions = c.permissions,
            descriptorCount = c.descriptors.orEmpty().size,
        )
    },
)

package app.helio.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import app.helio.AppLog
import app.helio.data.AppDb
import app.helio.data.BleHrMinute
import app.helio.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * The live strap link: scan for a heart-rate device, connect, subscribe to the standard Heart Rate
 * Measurement characteristic, and keep the session alive with the screen off.
 *
 * Everything here is the public Heart Rate Service. No Zepp protocol is spoken, nothing is sniffed,
 * and the strap's own Zepp connection is left alone: this takes the second of the two slots the
 * strap allows, and if the strap refuses it the service says so instead of pretending.
 */
class BleHrService : Service() {
    companion object {
        const val ACTION_SCAN = "app.helio.ble.SCAN"
        const val ACTION_CONNECT = "app.helio.ble.CONNECT"
        const val ACTION_STOP = "app.helio.ble.STOP"
        const val ACTION_PROBE = "app.helio.ble.PROBE"
        const val ACTION_BATTERY = "app.helio.ble.BATTERY_ONCE"
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_NAME = "name"
        private const val CHANNEL = "ble-hr"
        private const val NOTIF_ID = 4711
        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val SILENCE_LIMIT_MS = 30_000L

        fun scan(ctx: Context) = send(ctx, Intent(ctx, BleHrService::class.java).setAction(ACTION_SCAN))
        fun connect(ctx: Context, d: BleDevice) = send(ctx, Intent(ctx, BleHrService::class.java)
            .setAction(ACTION_CONNECT).putExtra(EXTRA_ADDRESS, d.address).putExtra(EXTRA_NAME, d.name))
        fun stop(ctx: Context) {
            // Stopping must still work after the user revokes Nearby Devices.
            ctx.stopService(Intent(ctx, BleHrService::class.java))
            BleHr.set(BleHrState.Idle)
        }
        /** Diagnostic only: asks the strap whether it implements the standard find-me service. */
        fun probe(ctx: Context) = send(ctx, Intent(ctx, BleHrService::class.java).setAction(ACTION_PROBE))
        /**
         * One bounded connection for the battery level, then released.
         *
         * Battery is a slow-moving display value and the GATT link is the scarce resource, so this never
         * holds a connection open to poll: it connects, reads 0x2A19 once, caches the value with its
         * time, and lets go. It does nothing at all when a live session already exists, because that
         * session reads the battery on the connection it already has.
         */
        fun batteryOnce(ctx: Context) = send(ctx, Intent(ctx, BleHrService::class.java).setAction(ACTION_BATTERY))

        private fun send(ctx: Context, i: Intent) {
            val backgroundRead = i.action == ACTION_BATTERY
            if (!BleAccess.granted(ctx, scan = i.action == ACTION_SCAN)) {
                if (!backgroundRead) BleHr.set(BleHrState.NoPermission)
                return
            }
            try {
                ctx.startForegroundService(i)
            } catch (e: SecurityException) {
                if (!backgroundRead) BleHr.set(BleHrState.NoPermission)
            } catch (e: IllegalStateException) {
                AppLog.e("ble", "Could not start the heart rate service", e)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private var liveName = ""
    private var lastSampleMs = 0L
    /** Last battery reading, or null when the strap exposes no Battery Service. Never a zero stand-in. */
    private var battery: Int? = null
    private var batteryChar: BluetoothGattCharacteristic? = null
    private var lastBatteryMs = 0L
    private var lastBpm: Int? = null
    private var lastContact: Contact = Contact.NotSupported
    private val found = LinkedHashMap<String, BleDevice>()

    private val watchdog = object : Runnable {
        override fun run() {
            if ((scanning || gatt != null || batteryGatt != null) && !BleAccess.granted(this@BleHrService, scanning)) {
                permissionLost()
                return
            }
            val s = BleHr.state.value
            if (s is BleHrState.Live && System.currentTimeMillis() - lastSampleMs > SILENCE_LIMIT_MS) {
                BleHr.set(BleHrState.Lost("The strap stopped sending heart rate. Tap retry, or check that the broadcast is still on."))
            }
            // Battery is re-read on the connection that is already open, every five minutes.
            if (s is BleHrState.Live && System.currentTimeMillis() - lastBatteryMs > 5 * 60_000) {
                gatt?.let { readLiveBattery(it) }
            }
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Live heart rate", NotificationManager.IMPORTANCE_LOW))
        handler.postDelayed(watchdog, 5_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null || action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        // A resume-time battery refresh never replaces or stops an interactive session.
        if (action == ACTION_BATTERY && (gatt != null || scanning || batteryGatt != null)) return START_NOT_STICKY
        if (!BleAccess.granted(this, scan = action == ACTION_SCAN)) {
            permissionLost()
            return START_NOT_STICKY
        }
        try {
            startInForeground()
            when (action) {
                ACTION_SCAN -> { closeBattery(); beginScan() }
                ACTION_CONNECT -> {
                    closeBattery()
                    val address = intent.getStringExtra(EXTRA_ADDRESS)
                    val name = intent.getStringExtra(EXTRA_NAME) ?: address ?: "the strap"
                    if (address == null) BleHr.set(BleHrState.Refused("No device to connect to.")) else beginConnect(address, name)
                }
                ACTION_PROBE -> runProbe()
                ACTION_BATTERY -> readBatteryOnce()
            }
        } catch (e: SecurityException) {
            permissionLost()
        }
        return START_NOT_STICKY
    }

    private fun permissionLost() {
        stopScan()
        closeGatt()
        closeBattery()
        BleHr.set(BleHrState.NoPermission)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        closeBattery()
        closeGatt()
        stopScan()
        super.onDestroy()
    }

    // ---- notification ----

    private fun startInForeground() {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Aeon")
            .setContentText(liveName.ifEmpty { "Live heart rate from the strap" })
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    // ---- permissions and adapter ----

    private fun adapter(): BluetoothAdapter? =
        (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    // ---- scanning ----

    private fun beginScan() {
        val a = adapter()
        if (a == null) { BleHr.set(BleHrState.Unsupported); return }
        if (!a.isEnabled) { BleHr.set(BleHrState.BluetoothOff); return }
        closeGatt()
        stopScan()
        found.clear()
        BleHr.set(BleHrState.Scanning)
        val scanner = a.bluetoothLeScanner ?: run { BleHr.set(BleHrState.Unsupported); return }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(emptyList(), settings, callback)
            scanning = true
        } catch (e: SecurityException) {
            permissionLost()
            return
        }
        // A scan that found nothing still has to end somewhere: the list is published either way, so
        // the screen can say "nothing found" instead of spinning for ever.
        handler.postDelayed(endScan, 12_000)
    }

    private val endScan = Runnable {
        if (!scanning) return@Runnable
        if (!BleAccess.granted(this, scan = true)) {
            permissionLost()
            return@Runnable
        }
        stopScan()
        BleHr.set(BleHrState.Found(found.values.sortedBy { it.name }))
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        handler.removeCallbacks(endScan)
        try {
            adapter()?.bluetoothLeScanner?.stopScan(callback)
        } catch (e: SecurityException) {
            AppLog.e("ble", "Scan permission revoked during cleanup", e)
        } catch (e: IllegalStateException) {
            AppLog.e("ble", "Bluetooth stopped during cleanup", e)
        }
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = add(result)

        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { add(it) }

        override fun onScanFailed(errorCode: Int) {
            if (!scanning) return
            stopScan()
            AppLog.e("ble", "Scan failed $errorCode", null)
            BleHr.set(BleHrState.Refused("Bluetooth scan failed (code $errorCode)."))
        }
    }

    private fun add(r: ScanResult) {
        if (!scanning) return
        val d = r.device ?: return
        val name = try { d.name.orEmpty() } catch (e: SecurityException) {
            permissionLost()
            return
        }
        val services = r.scanRecord?.serviceUuids?.map { it.uuid } ?: emptyList()
        val hr = services.contains(Hrs.SERVICE)
        // Unnamed devices are not offered: a list of MAC addresses is not a choice anyone can make.
        if (name.isBlank()) return
        found[d.address] = BleDevice(d.address, name, hr)
        if (scanning) BleHr.set(BleHrState.Found(found.values.sortedWith(compareByDescending<BleDevice> { it.advertisesHr }.thenBy { it.name })))
    }

    // ---- connecting ----

    private fun beginConnect(address: String, name: String) {
        val a = adapter()
        if (a == null) { BleHr.set(BleHrState.Unsupported); return }
        if (!a.isEnabled) { BleHr.set(BleHrState.BluetoothOff); return }
        stopScan()
        closeGatt()
        liveName = name
        BleHr.set(BleHrState.Connecting(name))
        startInForeground()
        val device = try { a.getRemoteDevice(address) } catch (e: IllegalArgumentException) {
            AppLog.e("ble", "Bad device address", e); BleHr.set(BleHrState.Refused("That device is no longer paired to this phone.")); return
        }
        gatt = try {
            device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE,
                BluetoothDevice.PHY_LE_1M_MASK, handler)
        } catch (e: SecurityException) {
            permissionLost()
            return
        }
        val session = gatt
        handler.postDelayed({
            if (gatt === session && BleHr.state.value is BleHrState.Connecting) {
                closeGatt()
                BleHr.set(BleHrState.Refused("The strap did not answer. Zepp may be holding its connection, or the broadcast is off."))
            }
        }, CONNECT_TIMEOUT_MS)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                // 133 is the one everyone meets: the strap is at its two-connection limit, or the
                // peripheral refused this central. Saying so is the whole point of this state.
                closeGatt()
                BleHr.set(BleHrState.Refused(
                    if (status == 133) "The strap refused the connection (GATT 133). It may already be at its two connections, for example with Zepp and another app."
                    else "The strap refused the connection (GATT $status)."
                ))
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                try {
                    g.discoverServices()
                } catch (e: SecurityException) {
                    permissionLost()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                closeGatt()
                val s = BleHr.state.value
                BleHr.set(if (s is BleHrState.Live) BleHrState.Lost("The strap disconnected.") else BleHrState.Refused("The strap closed the connection."))
            }
        }

        @Suppress("DEPRECATION")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                closeGatt(); BleHr.set(BleHrState.Refused("Could not read the strap's services (GATT $status).")); return
            }
            // What the strap says it can do, recorded from the device rather than assumed: the strap
            // screen lists this instead of a menu of features Aeon hopes exist.
            runCatching { BleHr.rememberServices(applicationContext, g.services.orEmpty().map { it.uuid.toString() }) }
                .onFailure { AppLog.e("ble", "Could not record the strap's services", it) }
            // An inventory of the strap's own services, taken from what the device declared. Nothing
            // here is read, written, subscribed to or authenticated: the properties and permissions
            // are the device's own statement of what each characteristic would allow, which is how we
            // learn whether anything is open without Zepp's handshake.
            runCatching {
                val lines = g.services.orEmpty()
                    .filter { it.uuid !in Hrs.STANDARD }
                    .flatMap { svc -> svc.characteristics.orEmpty().map { c -> describeChar(svc.uuid, c) } }
                BleHr.rememberChars(applicationContext, lines)
            }.onFailure { AppLog.e("ble", "Could not record the vendor characteristics", it) }
            val service = g.getService(Hrs.SERVICE)
            val ch = service?.getCharacteristic(Hrs.MEASUREMENT)
            if (ch == null) {
                closeGatt()
                BleHr.set(BleHrState.Refused("This device does not offer the standard heart rate service. Check that Heart Rate Broadcast is on."))
                return
            }
            // Heart rate first: the reading is what the link exists for, and Android's GATT stack
            // takes one descriptor write at a time.
            try {
                val enabled = g.setCharacteristicNotification(ch, true)
                val descriptor = ch.getDescriptor(Hrs.CCCD)
                if (descriptor != null) descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                if (!enabled || (descriptor != null && !g.writeDescriptor(descriptor))) {
                    closeGatt()
                    BleHr.set(BleHrState.Refused("The strap would not start sending heart rate."))
                    return
                }
            } catch (e: SecurityException) {
                permissionLost()
                return
            } catch (e: RuntimeException) {
                AppLog.e("ble", "Subscribe failed", e)
                closeGatt()
                BleHr.set(BleHrState.Refused("The strap would not start sending heart rate."))
                return
            }
            // The Battery Service is optional and is discovered in this same pass, on this same
            // connection: a second GATT link for one byte would cost one of the strap's two slots.
            // A strap that does not expose it leaves battery null, which the card says out loud.
            batteryChar = g.getService(Hrs.BATTERY_SERVICE)?.getCharacteristic(Hrs.BATTERY_LEVEL)
            if (ch.getDescriptor(Hrs.CCCD) == null) readLiveBattery(g)
        }

        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (g !== gatt) return
            if (characteristic.uuid == Hrs.BATTERY_LEVEL) onBattery(value, status)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (g !== gatt) return
            if (characteristic.uuid != Hrs.BATTERY_LEVEL) return
            onBattery(characteristic.value ?: return, status)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (g !== gatt) return
            if (characteristic.uuid == Hrs.ALERT_LEVEL) {
                val prev = BleHr.probe.value.orEmpty()
                BleHr.setProbe(prev + (if (status == BluetoothGatt.GATT_SUCCESS) " The strap accepted the write." else " The strap rejected the write (GATT $status)."))
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                closeGatt(); BleHr.set(BleHrState.Refused("The strap would not start sending heart rate (GATT $status)."))
            } else if (descriptor.uuid == Hrs.CCCD) {
                readLiveBattery(g)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (g !== gatt) return
            if (characteristic.uuid == Hrs.MEASUREMENT) onFrame(value)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (g !== gatt) return
            if (characteristic.uuid != Hrs.MEASUREMENT) return
            val v = characteristic.value ?: return
            onFrame(v)
        }
    }

    /**
     * Find-my-device, asked as a question rather than offered as a feature.
     *
     * The standard Immediate Alert Service is optional and Amazfit's own find-device does not use it,
     * so the likely answer is that the strap does not implement it. This reports what actually
     * happened: no service, a refused write, or a write the strap accepted. Whether the strap then
     * buzzes is something only the person holding it can see, so the text says to watch it.
     */
    // ---- battery once ----

    private var batteryGatt: BluetoothGatt? = null
    private val batteryGiveUp = Runnable { finishBatteryOnce() }

    private fun readLiveBattery(g: BluetoothGatt) {
        val characteristic = batteryChar ?: return
        try {
            g.readCharacteristic(characteristic)
        } catch (e: SecurityException) {
            permissionLost()
        }
    }

    private fun closeBattery() {
        handler.removeCallbacks(batteryGiveUp)
        val active = batteryGatt
        batteryGatt = null
        release(active)
    }

    private fun finishBatteryOnce() {
        closeBattery()
        if (gatt != null || scanning) return
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun readBatteryOnce() {
        val d = BleHr.lastDevice(this)
        val a = adapter()
        if (d == null || a == null || !a.isEnabled) {
            finishBatteryOnce(); return
        }
        val device = try { a.getRemoteDevice(d.address) } catch (e: IllegalArgumentException) {
            finishBatteryOnce()
            return
        }
        batteryGatt = try {
            device.connectGatt(this, false, batteryCallback, BluetoothDevice.TRANSPORT_LE,
                BluetoothDevice.PHY_LE_1M_MASK, handler)
        } catch (e: SecurityException) {
            permissionLost()
            return
        }
        // A strap that is busy with Zepp may never answer. Giving up is the correct end state here:
        // the cached value and its timestamp are still on screen, and nothing is left connected.
        handler.postDelayed(batteryGiveUp, 12_000)
    }

    private val batteryCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== batteryGatt) return
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                try {
                    if (!g.discoverServices()) finishBatteryOnce()
                } catch (e: SecurityException) {
                    permissionLost()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                finishBatteryOnce()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== batteryGatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) { finishBatteryOnce(); return }
            val ch = g.getService(Hrs.BATTERY_SERVICE)?.getCharacteristic(Hrs.BATTERY_LEVEL)
            if (ch == null) { finishBatteryOnce(); return }
            try {
                if (!g.readCharacteristic(ch)) finishBatteryOnce()
            } catch (e: SecurityException) {
                permissionLost()
            }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (g !== batteryGatt) return
            if (characteristic.uuid == Hrs.BATTERY_LEVEL && status == BluetoothGatt.GATT_SUCCESS) {
                HrParser.batteryLevel(value)?.let { BleHr.rememberBattery(this@BleHrService, it) }
            }
            finishBatteryOnce()
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (g !== batteryGatt) return
            if (characteristic.uuid == Hrs.BATTERY_LEVEL && status == BluetoothGatt.GATT_SUCCESS) {
                characteristic.value?.let { v -> HrParser.batteryLevel(v)?.let { BleHr.rememberBattery(this@BleHrService, it) } }
            }
            finishBatteryOnce()
        }
    }

    private fun runProbe() {
        val g = gatt
        if (g == null) { BleHr.setProbe("Connect to the strap first, then run the check."); return }
        val ch = g.getService(Hrs.IMMEDIATE_ALERT)?.getCharacteristic(Hrs.ALERT_LEVEL)
        if (ch == null) {
            BleHr.setProbe("No Immediate Alert service (0x1802) on this strap, so find-my-device is not available over the standard profile.")
            return
        }
        val queued = try {
            @Suppress("DEPRECATION")
            ch.value = byteArrayOf(0x02)   // Alert Level: high
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        } catch (e: SecurityException) {
            permissionLost()
            return
        }
        BleHr.setProbe(if (queued) "Alert Level found. High alert sent: watch the strap." else "Alert Level found, but Android refused to send the write.")
        handler.postDelayed({
            if (gatt !== g) return@postDelayed
            try {
                @Suppress("DEPRECATION")
                ch.value = byteArrayOf(0x01)   // Alert Level: mild
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            } catch (e: SecurityException) {
                permissionLost()
                return@postDelayed
            }
            val prev = BleHr.probe.value.orEmpty()
            BleHr.setProbe(prev + " Mild level also sent: say whether the strap's reaction differed.")
        }, 4_000)
    }

    private fun onFrame(value: ByteArray) {
        val f = HrParser.parse(value) ?: return
        lastSampleMs = System.currentTimeMillis()
        lastBpm = f.bpm
        lastContact = f.contact
        BleHr.set(BleHrState.Live(f.bpm, f.contact, lastSampleMs, battery))
        val minute = lastSampleMs / 60_000
        scope.launch {
            runCatching { AppDb.get(applicationContext).dao().upsertBle(listOf(BleHrMinute(minute, f.bpm.toDouble()))) }
                .onFailure { AppLog.e("ble", "Could not store a live sample", it) }
        }
    }

    /**
     * Battery is a display value, not a measurement: a strap that has no Battery Service simply never
     * calls this, and the card keeps saying the level is unknown instead of showing zero.
     */
    private fun onBattery(value: ByteArray, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            AppLog.e("ble", "Battery read failed $status", null)
            return
        }
        val level = HrParser.batteryLevel(value) ?: return
        BleHr.rememberBattery(this, level)
        battery = level
        lastBatteryMs = System.currentTimeMillis()
        val bpm = lastBpm
        if (bpm != null) BleHr.set(BleHrState.Live(bpm, lastContact, lastSampleMs, battery))
    }

    private fun closeGatt() {
        val active = gatt
        gatt = null
        batteryChar = null
        lastBpm = null
        battery = null
        lastBatteryMs = 0L
        release(active)
    }

    private fun release(active: BluetoothGatt?) {
        if (active == null) return
        try {
            active.disconnect()
        } catch (e: SecurityException) {
            AppLog.e("ble", "Connect permission revoked during disconnect", e)
        }
        try {
            active.close()
        } catch (e: SecurityException) {
            AppLog.e("ble", "Connect permission revoked during close", e)
        }
    }

    private fun shutdown() {
        stopScan()
        closeGatt()
        BleHr.set(BleHrState.Idle)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}

/**
 * One line per characteristic a vendor service declared: its UUID, the properties the device reports,
 * the permissions the device reports, and how many descriptors hang off it. Properties say what the
 * characteristic does; permissions say whether the stack will require an encrypted or authenticated
 * link before it allows it, which is the question that matters here.
 */
@Suppress("DEPRECATION")
private fun describeChar(service: UUID, c: BluetoothGattCharacteristic): String {
    fun props(p: Int) = buildList {
        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NO_RESPONSE")
        if (p and BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE != 0) add("SIGNED_WRITE")
        if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
        if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
        if (p and BluetoothGattCharacteristic.PROPERTY_BROADCAST != 0) add("BROADCAST")
    }.joinToString("|").ifEmpty { "none" }
    fun perms(p: Int) = buildList {
        if (p and BluetoothGattCharacteristic.PERMISSION_READ != 0) add("read")
        if (p and BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED != 0) add("read-encrypted")
        if (p and BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED_MITM != 0) add("read-encrypted-mitm")
        if (p and BluetoothGattCharacteristic.PERMISSION_WRITE != 0) add("write")
        if (p and BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED != 0) add("write-encrypted")
        if (p and BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED_MITM != 0) add("write-encrypted-mitm")
        if (p and BluetoothGattCharacteristic.PERMISSION_WRITE_SIGNED != 0) add("write-signed")
    }.joinToString("|").ifEmpty { "none" }
    return service.toString() + "  " + c.uuid.toString() +
        "  props=" + props(c.properties) + "  perms=" + perms(c.permissions) +
        "  descriptors=" + c.descriptors.orEmpty().size
}

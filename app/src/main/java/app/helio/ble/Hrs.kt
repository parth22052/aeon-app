package app.helio.ble

import java.util.UUID

/**
 * The standard Bluetooth Heart Rate Service. This is the public GATT profile the strap speaks when
 * Heart Rate Broadcast is switched on: no Zepp in the path, no vendor protocol, nothing decoded.
 */
object Hrs {
    val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    val MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    val SENSOR_LOCATION: UUID = UUID.fromString("00002a38-0000-1000-8000-00805f9b34fb")

    /** The standard Battery Service. Optional on a peripheral: not every device exposes it. */
    val BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    /**
     * The standard Immediate Alert Service. Optional, and often not implemented at all: a device that
     * has no find-me capability simply does not declare it. Probed, never assumed.
     */
    val IMMEDIATE_ALERT: UUID = UUID.fromString("00001802-0000-1000-8000-00805f9b34fb")
    val ALERT_LEVEL: UUID = UUID.fromString("00002a06-0000-1000-8000-00805f9b34fb")

    /**
     * The standard services Aeon knows by name. Anything else the strap declares is the vendor's own,
     * and is only ever inventoried, never used.
     */
    val STANDARD: Set<UUID> = setOf(
        UUID.fromString("00001800-0000-1000-8000-00805f9b34fb"), // Generic access
        UUID.fromString("00001801-0000-1000-8000-00805f9b34fb"), // Generic attribute
        UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb"), // Device information
        SERVICE, BATTERY_SERVICE, IMMEDIATE_ALERT,
    )
}

/** Sensor-contact state, as the measurement characteristic reports it. */
enum class Contact { NotSupported, NoContact, Contact }

/**
 * One heart-rate measurement. [energyKcal] is parsed because the flag says it is there and skipping
 * a field would misread every byte after it; it is deliberately not used for anything, since the
 * broadcast's energy field is a running total the strap computes its own way and the app's energy
 * comes from Health Connect.
 */
data class HrFrame(
    val bpm: Int,
    val contact: Contact,
    val energyKcal: Int?,
    val rrMs: List<Int>,
    val sixteenBit: Boolean,
)

/**
 * Parses the Heart Rate Measurement characteristic (0x2A37).
 *
 * Layout: a flags byte, then the value (uint8 or uint16 per flag bit 0), then optional energy
 * expended (bit 3, uint16) and optional RR intervals (bit 4, uint16 each). Contact bits are 1-2:
 * 0 and 1 mean the sensor does not support contact detection, 2 means supported but not detected,
 * 3 means supported and in contact. A truncated frame returns null rather than a partial reading.
 */
object HrParser {
    fun parse(b: ByteArray): HrFrame? {
        if (b.isEmpty()) return null
        val flags = b[0].toInt() and 0xFF
        val sixteen = flags and 0x01 != 0
        var i = 1
        val bpm: Int
        if (sixteen) {
            if (b.size < 3) return null
            bpm = (b[1].toInt() and 0xFF) or ((b[2].toInt() and 0xFF) shl 8)
            i = 3
        } else {
            if (b.size < 2) return null
            bpm = b[1].toInt() and 0xFF
            i = 2
        }
        val contact = when ((flags shr 1) and 0x03) {
            0, 1 -> Contact.NotSupported
            2 -> Contact.NoContact
            else -> Contact.Contact
        }
        var energy: Int? = null
        if (flags and 0x08 != 0) {
            if (b.size < i + 2) return null
            energy = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
            i += 2
        }
        val rr = mutableListOf<Int>()
        if (flags and 0x10 != 0) {
            while (b.size >= i + 2) {
                rr += (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
                i += 2
            }
        }
        if (bpm <= 0) return null
        return HrFrame(bpm, contact, energy, rr, sixteen)
    }

    /**
     * Battery Level (0x2A19) is one byte, 0 to 100 percent. Anything outside that range is not a
     * percentage and is reported as unknown rather than clamped into a plausible-looking number.
     */
    fun batteryLevel(b: ByteArray): Int? {
        if (b.isEmpty()) return null
        val v = b[0].toInt() and 0xFF
        return if (v in 0..100) v else null
    }
}

/**
 * One value per minute, from two places that can both have one.
 *
 * The live strap wins every minute it covers: it is the same strap, measured seconds ago, where
 * Health Connect may still be waiting for Zepp to write. A minute is never the mean of the two,
 * because that number is one neither source measured.
 */
object HrMinutes {
    fun merge(hc: Map<Long, Double>, ble: Map<Long, Double>): Map<Long, Double> =
        if (ble.isEmpty()) hc else HashMap(hc).apply { putAll(ble) }
}

data class BleDevice(val address: String, val name: String, val advertisesHr: Boolean)

/** What the live link is doing, as the screen has to say it. */
sealed interface BleHrState {
    data object Idle : BleHrState
    data object NoPermission : BleHrState
    data object BluetoothOff : BleHrState
    data object Unsupported : BleHrState
    data object Scanning : BleHrState
    data class Found(val devices: List<BleDevice>) : BleHrState
    data class Connecting(val name: String) : BleHrState
    data class Live(val bpm: Int, val contact: Contact, val atMs: Long, val battery: Int? = null) : BleHrState
    /** The strap said no, or never answered. Never a stale number in its place. */
    data class Refused(val message: String) : BleHrState
    data class Lost(val message: String) : BleHrState
}

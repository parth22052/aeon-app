package app.helio.ble

/**
 * What the strap advertises, and nothing it says.
 *
 * This file is deliberately free of Android imports so the report and the run handling can be tested
 * on a plain JVM. The rule it enforces is the point of the whole build: the inventory prints service
 * and characteristic types, the operations each one supports, and status codes. It never prints the
 * device address, the device name, a characteristic value, or a raw byte, so a report can be shared
 * without carrying anything the strap measured or anything that identifies the phone's peer.
 *
 * The model has no field that could hold a value. [ProbeInput.rawValues] exists only so a test can
 * put sentinel strings where values would have gone and prove they do not reach the output.
 */
data class CharFact(
    val uuid: String,
    /** BluetoothGattCharacteristic property bitmask, decoded by [Inventory.operations]. */
    val properties: Int,
    /** BluetoothGattCharacteristic permission bitmask, decoded by [Inventory.access]. */
    val permissions: Int,
    val descriptorCount: Int,
)

data class ServiceFact(val uuid: String, val characteristics: List<CharFact>)

/**
 * Everything the engine is allowed to know before rendering. The address, the name and any raw value
 * are carried here so the test can seed sentinels into them; the renderer must ignore all three.
 */
data class ProbeInput(
    val address: String,
    val name: String?,
    val services: List<ServiceFact>,
    val rawValues: Map<String, ByteArray> = emptyMap(),
) {
    companion object {
        val EMPTY = ProbeInput("", null, emptyList())
    }
}

/** Timing shared by the engine and the sentences the user reads, so the two cannot drift apart. */
object ProbeLimits {
    const val CONNECT_TIMEOUT_MS = 12_000L
    const val DISCOVERY_TIMEOUT_MS = 12_000L
}

/**
 * Every way a run can end badly, as a type rather than a sentence.
 *
 * This exists because the first version of this build decided between success and failure by reading
 * the English of a message, so only a connect timeout counted as a failure and everything else fell
 * through to a shareable report that looked like a success. Nothing may branch on [message] again:
 * the only decision is [ProbeOutcome], and every entry here produces a failure.
 */
enum class ProbeFailure(val message: String) {
    BluetoothOff("Bluetooth is off. Turn it on, then run the inventory again."),
    UnreachableAddress("That address is not a device this phone can reach."),
    LinkNotOpened("The link could not be opened."),
    ConnectTimeout(
        "No connection within " + ProbeLimits.CONNECT_TIMEOUT_MS / 1000 +
            " seconds. The strap may be out of range, or already connected to another app.",
    ),
    DiscoveryNotStarted("The strap connected but would not start service discovery."),
    DiscoveryTimeout(
        "Discovery did not finish within " + ProbeLimits.DISCOVERY_TIMEOUT_MS / 1000 + " seconds.",
    ),
    DiscoveryFailed("Service discovery failed."),
    DisconnectedEarly("The strap disconnected before discovery finished."),
    NoServices("The strap declared no services at all."),
    Stopped("Stopped. The inventory is complete as far as it got."),
}

/** The only states the screen shows. Each carries the sentence the user reads. */
sealed class ProbeState {
    data object Idle : ProbeState()

    /** Bluetooth access is missing or was withdrawn. Recoverable: granting it and running again works. */
    data object NeedsPermission : ProbeState()
    data object Connecting : ProbeState()
    data object Discovering : ProbeState()
    data class Done(val lines: List<String>) : ProbeState()

    data class Failed(val failure: ProbeFailure, val status: Int? = null) : ProbeState() {
        /** What the screen prints. A GATT status code is shown when the stack gave one. */
        val text: String
            get() = if (status == null) failure.message else failure.message + " (status code " + status + ")"
    }

    /** True once the run is over, whatever it ended as. Nothing but a new run can move it again. */
    val isTerminal: Boolean get() = this is Done || this is Failed || this is NeedsPermission
}

/**
 * How a run ends. The one place that decides between a shareable report and a failure, so a caller
 * cannot accidentally promote a failure to a report.
 */
sealed class ProbeOutcome {
    data class Ok(val lines: List<String>) : ProbeOutcome()
    data class Bad(val failure: ProbeFailure, val status: Int? = null) : ProbeOutcome()

    /**
     * Bluetooth access was missing or revoked. This is not a report and not a failure the user has to
     * live with: it is the state that offers them the permission request, so it must never be
     * shareable and must never be shown as Done.
     */
    data object NoPermission : ProbeOutcome()

    fun state(): ProbeState = when (this) {
        is Ok -> ProbeState.Done(lines)
        is Bad -> ProbeState.Failed(failure, status)
        NoPermission -> ProbeState.NeedsPermission
    }
}

/**
 * The facts one run has collected. Cleared when a run begins, because a previous run's services must
 * never reappear inside a later report: the first version cleared the status lines but kept the
 * services, so a fresh run could show the last one's inventory as its own.
 */
class ProbeRun {
    var input: ProbeInput = ProbeInput.EMPTY
        private set

    private val statuses = mutableListOf<String>()

    fun reset() {
        input = ProbeInput.EMPTY
        statuses.clear()
    }

    fun record(found: ProbeInput) {
        input = found
    }

    fun status(line: String) {
        statuses += line
    }

    fun report(): List<String> = Inventory.render(input, statuses.toList())
}

/**
 * One run at a time, and a stale run can never touch a newer one.
 *
 * Every event carries the token of the run that produced it. A callback that arrives after the user
 * has stopped or restarted is dropped here rather than being allowed to end, empty or overwrite the
 * run that is actually in progress. A run that has already ended is closed: a late callback holding
 * the current token cannot replace a completed result with a different one either.
 */
class ProbeSession {
    private var token = 0
    private var state: ProbeState = ProbeState.Idle
    private var ended = false

    fun current(): ProbeState = state

    fun isCurrent(t: Int): Boolean = t == token

    /** Begins a run and invalidates every earlier one. */
    fun begin(): Int {
        token += 1
        ended = false
        state = ProbeState.Connecting
        return token
    }

    /** Applies an event only if it belongs to the current, still running run. */
    fun apply(t: Int, next: ProbeState): Boolean {
        if (t != token) return false
        if (ended) return false
        state = next
        if (next.isTerminal) ended = true
        return true
    }

    /** The user stopped the run. The run ends here and nothing it still owes us can change that. */
    fun cancel(failure: ProbeFailure = ProbeFailure.Stopped) {
        token += 1
        ended = true
        state = ProbeState.Failed(failure)
    }

}

object Inventory {

    /** The report. Every line is built from the allowlist below and from nothing else. */
    fun render(input: ProbeInput, statuses: List<String> = emptyList()): List<String> {
        val out = mutableListOf<String>()
        out += "STRAP INVENTORY (read-only)"
        out += ""
        out += "Services " + input.services.size + ", characteristics " +
            input.services.sumOf { it.characteristics.size }
        input.services.forEach { s ->
            out += ""
            out += "SERVICE " + s.uuid + typeSuffix(s.uuid)
            if (s.characteristics.isEmpty()) {
                out += "  no characteristics declared"
            }
            s.characteristics.forEach { c ->
                out += "  CHAR " + c.uuid + typeSuffix(c.uuid)
                out += "    ops " + operations(c.properties)
                out += "    access " + access(c.permissions)
                out += "    descriptors " + c.descriptorCount
            }
        }
        if (statuses.isNotEmpty()) {
            out += ""
            out += "STATUS"
            statuses.forEach { out += "  " + it }
        }
        out += ""
        out += "What this proves: which service and characteristic types the strap declares, and which"
        out += "operations it says each one supports. That is the device describing itself."
        out += ""
        out += "What this does not prove: whether the strap supplies any particular daily total."
        out += "Discovery says a characteristic exists and is readable; it says nothing about whether"
        out += "the strap writes data into it, how often, or for which days. Steps, sleep stages,"
        out += "distance and heart rate have to be checked against real readings, not against a list."
        return out
    }

    fun operations(p: Int): String {
        val out = mutableListOf<String>()
        if (p and 0x02 != 0) out += "READ"
        if (p and 0x08 != 0) out += "WRITE"
        if (p and 0x04 != 0) out += "WRITE_NO_RESPONSE"
        if (p and 0x10 != 0) out += "NOTIFY"
        if (p and 0x20 != 0) out += "INDICATE"
        if (p and 0x40 != 0) out += "SIGNED_WRITE"
        if (p and 0x01 != 0) out += "BROADCAST"
        if (p and 0x80 != 0) out += "EXTENDED_PROPS"
        return if (out.isEmpty()) "none declared" else out.joinToString("|")
    }

    fun access(p: Int): String {
        val out = mutableListOf<String>()
        if (p and 0x01 != 0) out += "READ"
        if (p and 0x10 != 0) out += "WRITE"
        if (p and 0x02 != 0) out += "READ_ENCRYPTED"
        if (p and 0x20 != 0) out += "WRITE_ENCRYPTED"
        return if (out.isEmpty()) "not stated" else out.joinToString("|")
    }

    /** A standard name where the type is a known one, "vendor" where it is not. Never a guess. */
    fun typeSuffix(uuid: String): String {
        val name = NAMES[uuid.lowercase()]
        return if (name != null) "  " + name else if (isStandard(uuid)) "" else "  vendor"
    }

    private fun isStandard(uuid: String): Boolean {
        val s = uuid.lowercase()
        return s.startsWith("00001") || s.startsWith("00002") || s.startsWith("0000290")
    }

    private val NAMES: Map<String, String> = mapOf(
        "00001800-0000-1000-8000-00805f9b34fb" to "Generic Access",
        "00001801-0000-1000-8000-00805f9b34fb" to "Generic Attribute",
        "0000180a-0000-1000-8000-00805f9b34fb" to "Device Information",
        "0000180d-0000-1000-8000-00805f9b34fb" to "Heart Rate",
        "0000180f-0000-1000-8000-00805f9b34fb" to "Battery",
        "00001809-0000-1000-8000-00805f9b34fb" to "Health Thermometer",
        "00001812-0000-1000-8000-00805f9b34fb" to "Human Interface Device",
        "00001816-0000-1000-8000-00805f9b34fb" to "Cycling Speed and Cadence",
        "0000fe95-0000-1000-8000-00805f9b34fb" to "Xiaomi vendor",
        "0000fee0-0000-1000-8000-00805f9b34fb" to "Huami vendor",
        "0000fee1-0000-1000-8000-00805f9b34fb" to "Huami auth vendor",
        "00002a00-0000-1000-8000-00805f9b34fb" to "Device Name",
        "00002a01-0000-1000-8000-00805f9b34fb" to "Appearance",
        "00002a04-0000-1000-8000-00805f9b34fb" to "Preferred Connection Parameters",
        "00002a05-0000-1000-8000-00805f9b34fb" to "Service Changed",
        "00002a19-0000-1000-8000-00805f9b34fb" to "Battery Level",
        "00002a24-0000-1000-8000-00805f9b34fb" to "Device Information Model Number",
        "00002a25-0000-1000-8000-00805f9b34fb" to "Device Information Serial Number",
        "00002a26-0000-1000-8000-00805f9b34fb" to "Device Information Firmware Revision",
        "00002a27-0000-1000-8000-00805f9b34fb" to "Device Information Hardware Revision",
        "00002a28-0000-1000-8000-00805f9b34fb" to "Device Information Software Revision",
        "00002a29-0000-1000-8000-00805f9b34fb" to "Device Information Manufacturer Name",
        "00002a37-0000-1000-8000-00805f9b34fb" to "Heart Rate Measurement",
        "00002a38-0000-1000-8000-00805f9b34fb" to "Body Sensor Location",
        "00002a39-0000-1000-8000-00805f9b34fb" to "Heart Rate Control Point",
        "00002902-0000-1000-8000-00805f9b34fb" to "Client Characteristic Configuration",
    )
}

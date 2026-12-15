package app.helio

import app.helio.ble.CharFact
import app.helio.ble.Inventory
import app.helio.ble.ProbeFailure
import app.helio.ble.ProbeInput
import app.helio.ble.ProbeOutcome
import app.helio.ble.ProbeRun
import app.helio.ble.ProbeSession
import app.helio.ble.ProbeState
import app.helio.ble.ServiceFact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The promises this build makes, held by tests rather than by care.
 *
 * One: what leaves the phone is an allowlist, so a sentinel placed where the device address, the
 * device name and a characteristic value would sit never appears in the report.
 * Two: a run that has been replaced, stopped, or already finished can never end or alter the run the
 * user is looking at, and a previous run's services cannot reappear in a later report.
 * Three: every way a run can fail ends as a failure, never as a shareable report.
 */
class StrapInventoryTest {

    private val sentinelAddress = "SENTINEL-ADDRESS-01"
    private val sentinelName = "SENTINEL-DEVICE-NAME"
    private val sentinelValue = "SENTINEL-VALUE-BYTES"

    private fun input() = ProbeInput(
        address = sentinelAddress,
        name = sentinelName,
        services = listOf(
            ServiceFact(
                uuid = "0000180d-0000-1000-8000-00805f9b34fb",
                characteristics = listOf(
                    CharFact("00002a37-0000-1000-8000-00805f9b34fb", 0x10, 0x00, 1),
                ),
            ),
            ServiceFact(
                uuid = "0000fee1-0000-1000-8000-00805f9b34fb",
                characteristics = listOf(
                    CharFact("00000009-0000-3512-2118-0009af100700", 0x08 or 0x04, 0x00, 2),
                ),
            ),
        ),
        // Where a characteristic value would have been carried. Nothing may render it.
        rawValues = mapOf("00002a37-0000-1000-8000-00805f9b34fb" to sentinelValue.toByteArray()),
    )

    @Test
    fun reportNeverPrintsAddressNameOrValues() {
        val text = Inventory.render(input()).joinToString("\n")
        assertFalse("device address leaked into the report", text.contains(sentinelAddress))
        assertFalse("device name leaked into the report", text.contains(sentinelName))
        assertFalse("a characteristic value leaked into the report", text.contains(sentinelValue))
    }

    @Test
    fun reportPrintsTheTypesAndOperationsItIsAllowedTo() {
        val text = Inventory.render(input()).joinToString("\n")
        assertTrue(text.contains("0000180d-0000-1000-8000-00805f9b34fb"))
        assertTrue(text.contains("Heart Rate"))
        assertTrue(text.contains("NOTIFY"))
        assertTrue(text.contains("0000fee1-0000-1000-8000-00805f9b34fb"))
        assertTrue(text.contains("WRITE|WRITE_NO_RESPONSE"))
        assertTrue(text.contains("descriptors 2"))
    }

    @Test
    fun reportStatesWhatItCannotProve() {
        val text = Inventory.render(input()).joinToString("\n")
        assertTrue(text.contains("does not prove"))
        assertTrue(text.contains("daily total"))
    }

    @Test
    fun aReplacedRunCannotEndTheRunThatReplacedIt() {
        val session = ProbeSession()
        val first = session.begin()
        val second = session.begin()

        val applied = session.apply(first, ProbeState.Done(listOf("stale")))
        assertFalse("a stale run was allowed to write its result", applied)
        assertEquals(ProbeState.Connecting, session.current())

        assertTrue(session.apply(second, ProbeState.Done(listOf("current"))))
        assertEquals(ProbeState.Done(listOf("current")), session.current())
    }

    @Test
    fun aCancelledRunCannotWriteItsResultLater() {
        val session = ProbeSession()
        val token = session.begin()
        session.cancel(ProbeFailure.Stopped)
        assertFalse(session.apply(token, ProbeState.Done(listOf("late"))))
        assertTrue(session.current() is ProbeState.Failed)
    }

    @Test
    fun aFailedRunIsWhatTheUserSeesUntilTheyStartAgain() {
        val session = ProbeSession()
        val token = session.begin()
        assertTrue(session.apply(token, ProbeState.Failed(ProbeFailure.DiscoveryTimeout)))
        val next = session.begin()
        assertEquals(ProbeState.Connecting, session.current())
        assertTrue(session.isCurrent(next))
        assertFalse(session.isCurrent(token))
    }

    @Test
    fun operationsAndAccessDecodeOnlyWhatIsDeclared() {
        assertEquals("READ", Inventory.operations(0x02))
        assertEquals("READ|NOTIFY", Inventory.operations(0x02 or 0x10))
        assertEquals("none declared", Inventory.operations(0))
        assertEquals("READ", Inventory.access(0x01))
        assertEquals("not stated", Inventory.access(0))
    }

    /**
     * One case per failure mode. The first build of this probe decided success or failure by reading
     * the English of a message, so Bluetooth off, an unreachable device, a failed discovery and an
     * early disconnect all came out as Done with a shareable report. Each mode is now its own type,
     * and each one must land on Failed with nothing to share.
     */
    @Test
    fun everyFailureModeEndsAsAFailureWithNothingToShare() {
        ProbeFailure.values().forEach { failure ->
            val state = ProbeOutcome.Bad(failure).state()
            assertTrue("$failure rendered as $state instead of a failure", state is ProbeState.Failed)
            assertFalse("$failure produced a shareable report", state is ProbeState.Done)
            assertTrue("$failure has no sentence for the user", state.failureText().isNotBlank())
        }
    }

    @Test
    fun aFailureKeepsTheStatusTheStackGaveIt() {
        val state = ProbeOutcome.Bad(ProbeFailure.DiscoveryFailed, 129).state()
        assertEquals("Service discovery failed. (status code 129)", state.failureText())
        assertEquals("Service discovery failed.", ProbeOutcome.Bad(ProbeFailure.DiscoveryFailed).state().failureText())
    }

    /** A second run starts from nothing, so the first run's services cannot appear in its report. */
    @Test
    fun aNewRunCannotShowThePreviousRunsServices() {
        val run = ProbeRun()
        run.record(input())
        run.status("connected, discovery succeeded")
        assertTrue(run.report().joinToString("\n").contains("0000180d-0000-1000-8000-00805f9b34fb"))

        run.reset()
        val after = run.report().joinToString("\n")
        assertFalse("the previous run's services survived the reset", after.contains("0000180d-0000-1000-8000-00805f9b34fb"))
        assertFalse("the previous run's status survived the reset", after.contains("STATUS"))
        assertTrue(after.contains("Services 0, characteristics 0"))
    }

    /**
     * The run has already finished and the user is looking at it. A late terminal event carrying the
     * same token, which is what a duplicated discovery callback or a slow timeout looks like, must not
     * replace it.
     */
    @Test
    fun aLateTerminalEventCannotReplaceACompletedResult() {
        val session = ProbeSession()
        val token = session.begin()
        assertTrue(session.apply(token, ProbeState.Done(listOf("the report"))))

        assertFalse(
            "a late failure overwrote a completed report",
            session.apply(token, ProbeOutcome.Bad(ProbeFailure.DiscoveryTimeout).state()),
        )
        assertEquals(ProbeState.Done(listOf("the report")), session.current())

        assertFalse(
            "a second late event overwrote a completed report",
            session.apply(token, ProbeState.Done(listOf("something else"))),
        )
        assertEquals(ProbeState.Done(listOf("the report")), session.current())
    }

    /** Losing Bluetooth access is a state the user can fix, and it is never something to share. */
    @Test
    fun aMissingPermissionIsAStateToFixAndNotAReport() {
        val state = ProbeOutcome.NoPermission.state()
        assertEquals(ProbeState.NeedsPermission, state)
        assertFalse("a permission state was treated as a report", state is ProbeState.Done)

        val session = ProbeSession()
        val token = session.begin()
        assertTrue(session.apply(token, state))
        assertFalse(
            "a run that ended without permission took another event",
            session.apply(token, ProbeState.Done(listOf("late"))),
        )
        assertEquals(ProbeState.NeedsPermission, session.current())
    }

    @Test
    fun aLateEventCannotOverwriteAFailedRunEither() {
        val session = ProbeSession()
        val token = session.begin()
        assertTrue(session.apply(token, ProbeOutcome.Bad(ProbeFailure.BluetoothOff).state()))

        assertFalse(session.apply(token, ProbeState.Done(listOf("late"))))
        assertTrue(session.current() is ProbeState.Failed)
    }

    private fun ProbeState.failureText(): String = (this as? ProbeState.Failed)?.text.orEmpty()
}

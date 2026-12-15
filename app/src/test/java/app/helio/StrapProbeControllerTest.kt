package app.helio

import app.helio.ble.CharFact
import app.helio.ble.ProbeClock
import app.helio.ble.ProbeController
import app.helio.ble.ProbeFailure
import app.helio.ble.ProbeLink
import app.helio.ble.ProbeListener
import app.helio.ble.ProbePermissions
import app.helio.ble.ProbeState
import app.helio.ble.ProbeTimer
import app.helio.ble.ProbeTransport
import app.helio.ble.ServiceFact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The races, driven through the real callbacks on real threads.
 *
 * These exist because the pure-function tests all passed while the engine still had three defects that
 * only a callback could reach: a slow callback from one run closing the next run's link, a late connect
 * callback starting a second discovery, and a permission failure escaping as a crash. A test that only
 * checks a state machine cannot see any of that, so every test here goes through the transport.
 */
class StrapProbeControllerTest {

    private val heartRate = "0000180d-0000-1000-8000-00805f9b34fb"
    private val battery = "0000180f-0000-1000-8000-00805f9b34fb"
    private val vendor = "0000fee1-0000-1000-8000-00805f9b34fb"

    private fun service(uuid: String) = ServiceFact(uuid, listOf(CharFact(uuid, 0x02, 0x01, 1)))

    private class FakeLink(private val label: String) : ProbeLink {
        var discoverCalls = 0
        var closed = false
        var disconnected = false
        var refuseDiscovery = false

        override fun discoverServices(): Boolean {
            discoverCalls += 1
            return !refuseDiscovery
        }

        override fun disconnect() {
            disconnected = true
        }

        override fun close() {
            closed = true
        }

        override fun toString() = "link($label, closed=$closed, discoverCalls=$discoverCalls)"
    }

    private class FakeTransport : ProbeTransport {
        val links = mutableListOf<FakeLink>()
        val listeners = mutableListOf<ProbeListener>()
        var failWith: Exception? = null

        override fun connect(address: String, listener: ProbeListener): ProbeLink {
            failWith?.let { throw it }
            val link = FakeLink("$address#${links.size}")
            links += link
            listeners += listener
            return link
        }
    }

    private class FakePermissions : ProbePermissions {
        var granted = true
        var adapterOn = true
        var throwOnGranted = false
        var throwOnAdapter = false

        override fun granted(): Boolean {
            if (throwOnGranted) throw SecurityException("permission revoked")
            return granted
        }

        override fun adapterEnabled(): Boolean {
            if (throwOnAdapter) throw SecurityException("permission revoked")
            return adapterOn
        }
    }

    private class FakeClock : ProbeClock {
        private class Entry(val task: () -> Unit) {
            var cancelled = false
        }

        private val entries = mutableListOf<Entry>()

        val armed: Int get() = entries.count { !it.cancelled }

        override fun after(delayMs: Long, task: () -> Unit): ProbeTimer {
            val entry = Entry(task)
            entries += entry
            return object : ProbeTimer {
                override fun cancel() {
                    entry.cancelled = true
                }
            }
        }

        /** Fires every timer still armed, the way a slow handler would. */
        fun fireAll() {
            val due = entries.toList()
            entries.clear()
            due.filter { !it.cancelled }.forEach { it.task() }
        }
    }

    private class Harness {
        val transport = FakeTransport()
        val permissions = FakePermissions()
        val clock = FakeClock()
        val controller = ProbeController(transport, permissions, clock)

        val state: ProbeState get() = controller.state.value
        val text: String get() = (state as? ProbeState.Done)?.lines?.joinToString("\n").orEmpty()

        fun start(address: String = "AA:BB:CC:DD:EE:FF") = controller.start(address)
        fun link(i: Int) = transport.links[i]
        fun listener(i: Int) = transport.listeners[i]
    }

    /**
     * Run A is paused inside its own discovery callback, which is inside the controller's lock, while
     * run B starts on another thread. B must come out of that with its own open link and its own data:
     * A cannot close B's link, and A's services cannot end up in B's report.
     */
    @Test
    fun aPausedCallbackFromRunACannotCloseOrPolluteRunB() {
        val h = Harness()
        h.start("AA")
        val aLink = h.link(0)
        val aListener = h.listener(0)
        aListener.onConnected(aLink, 0)
        assertEquals(ProbeState.Discovering, h.state)

        val insideA = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        val worker = thread(name = "callback-from-run-a") {
            aListener.onServicesDiscovered(aLink, 0) {
                insideA.countDown()
                assertTrue("run B never started", releaseA.await(5, TimeUnit.SECONDS))
                listOf(service(heartRate))
            }
        }
        assertTrue("run A never reached its discovery callback", insideA.await(5, TimeUnit.SECONDS))

        val starter = thread(name = "start-run-b") { h.start("BB") }
        starter.join(300)
        assertTrue(
            "run B's start finished while run A's callback was still in flight, so transitions, " +
                "callbacks and the shared report are not serialized",
            starter.isAlive,
        )
        releaseA.countDown()
        assertTrue("the paused callback never returned", worker.join(5000).let { !worker.isAlive })
        assertTrue("run B never started", starter.join(5000).let { !starter.isAlive })

        val bLink = h.link(1)
        assertFalse("run A closed the link that belongs to run B", bLink.closed)
        assertEquals("run B must not inherit run A's discovery attempt", 0, bLink.discoverCalls)

        val bListener = h.listener(1)
        bListener.onConnected(bLink, 0)
        assertEquals(1, bLink.discoverCalls)
        bListener.onServicesDiscovered(bLink, 0) { listOf(service(battery)) }

        val done = h.state
        assertTrue("run B did not finish with a report, it ended as $done", done is ProbeState.Done)
        assertTrue("run B's report is missing its own service", h.text.contains(battery))
        assertFalse("run A's services leaked into run B's report", h.text.contains(heartRate))
        assertTrue("run B's link was left open after a finished run", bLink.closed)
        assertTrue("run A's link was left open", aLink.closed)
    }

    /** A second connect callback for a run that already succeeded must not start a second discovery. */
    @Test
    fun aLateConnectedCallbackCannotStartASecondDiscovery() {
        val h = Harness()
        h.start()
        val link = h.link(0)
        val listener = h.listener(0)

        listener.onConnected(link, 0)
        listener.onServicesDiscovered(link, 0) { listOf(service(heartRate)) }
        val finished = h.state
        assertTrue(finished is ProbeState.Done)

        listener.onConnected(link, 0)

        assertEquals("a late connect callback started another discovery", 1, link.discoverCalls)
        assertEquals("a late connect callback changed the finished result", finished, h.state)
    }

    /** A late disconnect or discovery result cannot rewrite a finished run either. */
    @Test
    fun aLateCallbackCannotRewriteAFinishedReport() {
        val h = Harness()
        h.start()
        val link = h.link(0)
        val listener = h.listener(0)
        listener.onConnected(link, 0)
        listener.onServicesDiscovered(link, 0) { listOf(service(heartRate)) }
        val finished = h.state

        listener.onDisconnected(link, 19)
        listener.onServicesDiscovered(link, 0) { listOf(service(vendor)) }
        h.clock.fireAll()

        assertEquals(finished, h.state)
        assertFalse("a late result was allowed into the report", h.text.contains(vendor))
    }

    /** The adapter query throwing after the first permission check used to escape start() entirely. */
    @Test
    fun aPermissionFailureWhileCheckingTheAdapterIsARecoverableStateNotACrash() {
        val h = Harness()
        h.permissions.throwOnAdapter = true

        h.start() // must not throw

        assertEquals(ProbeState.NeedsPermission, h.state)
        assertEquals("nothing should have been opened", 0, h.transport.links.size)
    }

    @Test
    fun aPermissionFailureWhileReadingThePermissionIsARecoverableStateNotACrash() {
        val h = Harness()
        h.permissions.throwOnGranted = true

        h.start()

        assertEquals(ProbeState.NeedsPermission, h.state)
    }

    /** Permission revoked between the check and the connect. */
    @Test
    fun aPermissionRevokedOnConnectIsARecoverableStateNotACrash() {
        val h = Harness()
        h.transport.failWith = SecurityException("revoked during connect")

        h.start()

        assertEquals(ProbeState.NeedsPermission, h.state)
    }

    /** Permission revoked during discovery: the run ends with no report, and a late result cannot revive it. */
    @Test
    fun aPermissionRevokedDuringDiscoveryEndsTheRunWithNothingToShare() {
        val h = Harness()
        h.start()
        val link = h.link(0)
        val listener = h.listener(0)
        listener.onConnected(link, 0)

        listener.onServicesDiscovered(link, 0) { throw SecurityException("revoked during discovery") }

        assertEquals(ProbeState.NeedsPermission, h.state)
        assertTrue("the link was left open", link.closed)

        listener.onServicesDiscovered(link, 0) { listOf(service(heartRate)) }
        assertEquals(ProbeState.NeedsPermission, h.state)
    }

    /** A missing grant is a state the user can fix, and it never becomes something to share. */
    @Test
    fun aMissingGrantIsAStateTheUserCanFixAndNeverAReport() {
        val h = Harness()
        h.permissions.granted = false

        h.start()
        assertEquals(ProbeState.NeedsPermission, h.state)

        h.permissions.granted = true
        h.start()
        assertEquals(ProbeState.Connecting, h.state)
        assertEquals("a second run must open its own link", 1, h.transport.links.size)
    }

    @Test
    fun bluetoothOffIsAFailureWithNothingToShare() {
        val h = Harness()
        h.permissions.adapterOn = false

        h.start()

        assertTrue("Bluetooth off rendered as ${h.state}", h.state is ProbeState.Failed)
        assertEquals(ProbeFailure.BluetoothOff, (h.state as ProbeState.Failed).failure)
    }

    @Test
    fun anUnreachableAddressIsAFailureWithNothingToShare() {
        val h = Harness()
        h.transport.failWith = IllegalArgumentException("not a device")

        h.start()

        assertTrue(h.state is ProbeState.Failed)
        assertEquals(ProbeFailure.UnreachableAddress, (h.state as ProbeState.Failed).failure)
    }

    @Test
    fun aRefusedDiscoveryIsAFailureAndTheLinkIsClosed() {
        val h = Harness()
        h.start()
        val link = h.link(0)
        link.refuseDiscovery = true

        h.listener(0).onConnected(link, 0)

        assertTrue(h.state is ProbeState.Failed)
        assertEquals(ProbeFailure.DiscoveryNotStarted, (h.state as ProbeState.Failed).failure)
        assertTrue("the link was left open", link.closed)
    }

    @Test
    fun aConnectTimeoutEndsTheRunAndItsTimerIsNotLeftArmed() {
        val h = Harness()
        h.start()
        assertEquals(1, h.clock.armed)

        h.clock.fireAll()

        assertTrue(h.state is ProbeState.Failed)
        assertEquals(ProbeFailure.ConnectTimeout, (h.state as ProbeState.Failed).failure)
        assertEquals("the link was left open", true, h.link(0).closed)
    }

    @Test
    fun aDiscoveryTimeoutEndsTheRun() {
        val h = Harness()
        h.start()
        h.listener(0).onConnected(h.link(0), 0)

        h.clock.fireAll()

        assertTrue(h.state is ProbeState.Failed)
        assertEquals(ProbeFailure.DiscoveryTimeout, (h.state as ProbeState.Failed).failure)
    }

    /** The run's timers are cancelled when it ends, so a stale one cannot fire into a newer run. */
    @Test
    fun aFinishedRunLeavesNoTimerBehind() {
        val h = Harness()
        h.start()
        val link = h.link(0)
        h.listener(0).onConnected(link, 0)
        h.listener(0).onServicesDiscovered(link, 0) { listOf(service(heartRate)) }

        assertEquals(0, h.clock.armed)
        h.clock.fireAll()
        assertTrue(h.state is ProbeState.Done)
    }

    @Test
    fun aCallbackFromAStoppedRunChangesNothing() {
        val h = Harness()
        h.start()
        val link = h.link(0)
        val listener = h.listener(0)
        listener.onConnected(link, 0)

        h.controller.stop()
        assertTrue(h.state is ProbeState.Failed)

        listener.onServicesDiscovered(link, 0) { listOf(service(heartRate)) }
        listener.onDisconnected(link, 0)
        h.clock.fireAll()

        assertTrue(h.state is ProbeState.Failed)
        assertEquals(ProbeFailure.Stopped, (h.state as ProbeState.Failed).failure)
    }

    /** A callback carrying a link this run does not own is ignored rather than closing anything. */
    @Test
    fun aCallbackFromAnotherRunsLinkIsIgnored() {
        val h = Harness()
        h.start("AA")
        val aLink = h.link(0)
        val aListener = h.listener(0)
        aListener.onConnected(aLink, 0)

        h.start("BB")
        val bLink = h.link(1)
        assertEquals(ProbeState.Connecting, h.state)

        // A's old listener still fires, with A's link, after B has started.
        aListener.onConnected(aLink, 0)
        aListener.onServicesDiscovered(aLink, 0) { listOf(service(heartRate)) }
        aListener.onDisconnected(aLink, 0)

        assertEquals(ProbeState.Connecting, h.state)
        assertFalse("run B's link was closed by run A's callback", bLink.closed)
        assertEquals("run A's callback touched run B's discovery", 0, bLink.discoverCalls)
        assertNotEquals(0, h.transport.links.size)
    }

    /**
     * The identity half of the ownership rule: a callback that carries a link this run does not own is
     * dropped even when its token is the current one, so nothing closes or discovers on a stranger.
     */
    @Test
    fun aCallbackCarryingALinkThisRunDoesNotOwnIsIgnored() {
        val h = Harness()
        h.start()
        val owned = h.link(0)
        val listener = h.listener(0)
        listener.onConnected(owned, 0)
        assertEquals(ProbeState.Discovering, h.state)

        val foreign = FakeLink("not-ours")
        listener.onConnected(foreign, 0)
        listener.onServicesDiscovered(foreign, 0) { listOf(service(heartRate)) }
        listener.onDisconnected(foreign, 0)

        assertEquals(ProbeState.Discovering, h.state)
        assertEquals("a foreign link was asked to discover", 0, foreign.discoverCalls)
        assertFalse("a foreign link was closed", foreign.closed)
        assertFalse("a foreign link was disconnected", foreign.disconnected)
        assertEquals("the run's own link was abandoned", 1, owned.discoverCalls)
    }

    /** A transport that answers inside connect() still gives one run, one link and one report. */
    @Test
    fun aTransportThatAnswersBeforeConnectReturnsIsHandled() {
        val h = Harness()
        val eager = object : ProbeTransport {
            lateinit var link: FakeLink
            override fun connect(address: String, listener: ProbeListener): ProbeLink {
                val l = FakeLink("eager")
                link = l
                listener.onConnected(l, 0)
                listener.onServicesDiscovered(l, 0) { listOf(service(heartRate)) }
                return l
            }
        }
        val clock = FakeClock()
        val controller = ProbeController(eager, h.permissions, clock)

        controller.start("AA")

        val done = controller.state.value
        assertTrue("an eager transport ended as $done", done is ProbeState.Done)
        assertTrue((done as ProbeState.Done).lines.joinToString("\n").contains(heartRate))
        assertEquals("discovery was attempted more than once", 1, eager.link.discoverCalls)
        assertEquals("a connect timer was left armed after the run finished", 0, clock.armed)
    }

    @Test
    fun aReportFromASecondRunCarriesOnlyItsOwnServices() {
        val h = Harness()
        h.start("AA")
        h.listener(0).onConnected(h.link(0), 0)
        h.listener(0).onServicesDiscovered(h.link(0), 0) { listOf(service(heartRate)) }
        assertTrue(h.text.contains(heartRate))

        h.start("BB")
        h.listener(1).onConnected(h.link(1), 0)
        h.listener(1).onServicesDiscovered(h.link(1), 0) { listOf(service(vendor)) }

        assertTrue(h.text.contains(vendor))
        assertFalse("the previous run's services survived into the new report", h.text.contains(heartRate))
    }
}

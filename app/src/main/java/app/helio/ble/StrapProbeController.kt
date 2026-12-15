package app.helio.ble

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The run engine, with the platform kept outside it.
 *
 * The first version of this file lived inside an object that talked to Android directly, so the only
 * way to test a race was to hope for one on a phone. Here the transport, the permission checks and the
 * timers are interfaces, and the tests drive real callbacks through them on real threads.
 *
 * The rule that keeps it correct is one lock: every transition, every timer and every callback runs
 * inside [lock], so a callback from an earlier run can never be interleaved with a newer run's start.
 * A callback must also own the link it reports: the run's link is adopted from the first callback that
 * claims it, and after that only that exact object is touched. Nothing here closes "the" link; it
 * closes the link its run owns, and only while that run is still the current one.
 */

/** One connection to the strap. The object itself is the identity that callbacks are checked against. */
interface ProbeLink {
    /** Asks the stack to start service discovery. False when the stack refused the request. */
    fun discoverServices(): Boolean
    fun disconnect()
    fun close()
}

/**
 * Callbacks for one run only. A transport must report each callback against the link it belongs to, so
 * the controller can tell its own link from a stale one.
 */
interface ProbeListener {
    fun onConnected(link: ProbeLink, status: Int)
    fun onDisconnected(link: ProbeLink, status: Int)

    /**
     * [services] is read inside the controller's lock, so a slow enumeration cannot be half-applied
     * while a new run starts.
     */
    fun onServicesDiscovered(link: ProbeLink, status: Int, services: () -> List<ServiceFact>)
}

interface ProbeTransport {
    /**
     * Opens a link and starts connecting. Throws [SecurityException] when permission is missing and
     * [IllegalArgumentException] when the address cannot be turned into a device.
     */
    fun connect(address: String, listener: ProbeListener): ProbeLink
}

interface ProbePermissions {
    /** May throw [SecurityException] when permission was revoked between the check and the use. */
    fun granted(): Boolean

    /** True when the adapter exists and is switched on. May throw [SecurityException] as above. */
    fun adapterEnabled(): Boolean
}

interface ProbeTimer {
    fun cancel()
}

interface ProbeClock {
    fun after(delayMs: Long, task: () -> Unit): ProbeTimer
}

class ProbeController(
    private val transport: ProbeTransport,
    private val permissions: ProbePermissions,
    private val clock: ProbeClock,
) {
    private val lock = Any()
    private val session = ProbeSession()
    private val run = ProbeRun()
    private val _state = MutableStateFlow<ProbeState>(ProbeState.Idle)
    val state: StateFlow<ProbeState> = _state.asStateFlow()

    private var link: ProbeLink? = null
    private var timer: ProbeTimer? = null
    private var address: String = ""

    fun start(address: String) {
        synchronized(lock) {
            // A new run: the previous link is closed and its callbacks can no longer claim anything,
            // and the collected facts are cleared so they cannot appear in this run's report.
            cancelTimerLocked()
            closeOwnedLocked()
            run.reset()
            this.address = address
            val token = session.begin()
            publishLocked(token, ProbeState.Connecting)

            try {
                if (!permissions.granted()) {
                    endWithPermissionLocked(token)
                    return
                }
                if (!permissions.adapterEnabled()) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.BluetoothOff))
                    return
                }
            } catch (e: SecurityException) {
                endWithPermissionLocked(token)
                return
            }

            val opened = try {
                transport.connect(address, listenerFor(token))
            } catch (e: SecurityException) {
                endWithPermissionLocked(token)
                return
            } catch (e: IllegalArgumentException) {
                endLocked(token, ProbeOutcome.Bad(ProbeFailure.UnreachableAddress))
                return
            } catch (e: Exception) {
                endLocked(token, ProbeOutcome.Bad(ProbeFailure.LinkNotOpened))
                return
            }

            // A transport may deliver the connection before connect() returns, in which case the
            // callback already claimed its link. Never adopt a second one, and never adopt at all once
            // the run has ended.
            val stillConnecting = session.current() == ProbeState.Connecting
            if (!session.current().isTerminal) {
                val owned = link
                if (owned == null) link = opened else if (owned !== opened) runCatching { opened.close() }
            }
            if (stillConnecting) armConnectTimeoutLocked(token)
        }
    }

    fun stop() {
        synchronized(lock) {
            cancelTimerLocked()
            closeOwnedLocked()
            session.cancel(ProbeFailure.Stopped)
            _state.value = session.current()
        }
    }

    private fun listenerFor(token: Int) = object : ProbeListener {

        override fun onConnected(link: ProbeLink, status: Int) {
            synchronized(lock) {
                if (!claimLocked(token, link)) return
                // Exactly one discovery attempt per run: a second connect callback, or one arriving
                // after the run has ended, finds a state that is no longer Connecting and does nothing.
                if (session.current() != ProbeState.Connecting) return
                publishLocked(token, ProbeState.Discovering)
                val asked = try {
                    link.discoverServices()
                } catch (e: SecurityException) {
                    endWithPermissionLocked(token)
                    return
                } catch (e: Exception) {
                    false
                }
                if (!asked) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.DiscoveryNotStarted))
                    return
                }
                armDiscoveryTimeoutLocked(token)
            }
        }

        override fun onDisconnected(link: ProbeLink, status: Int) {
            synchronized(lock) {
                if (!claimLocked(token, link)) return
                val now = session.current()
                // A disconnect before discovery finished is a failure; after it, the report stands.
                if (now == ProbeState.Connecting || now == ProbeState.Discovering) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.DisconnectedEarly, status.takeIf { it != 0 }))
                }
            }
        }

        override fun onServicesDiscovered(link: ProbeLink, status: Int, services: () -> List<ServiceFact>) {
            synchronized(lock) {
                if (!claimLocked(token, link)) return
                // A result for a run that has already ended, or has not reached discovery, is dropped
                // before the list is even read.
                if (session.current() != ProbeState.Discovering) return
                if (status != 0) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.DiscoveryFailed, status))
                    return
                }
                val found = try {
                    services()
                } catch (e: SecurityException) {
                    endWithPermissionLocked(token)
                    return
                } catch (e: Exception) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.DiscoveryFailed, status))
                    return
                }
                run.record(ProbeInput(this@ProbeController.address, null, found))
                if (found.isEmpty()) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.NoServices))
                    return
                }
                run.status("connected, discovery succeeded")
                endLocked(token, ProbeOutcome.Ok(run.report()))
            }
        }
    }

    /**
     * True only when this callback belongs to the run that is active right now and to the link that run
     * owns. The run's link is adopted from the first callback that reports it, which is how a transport
     * that answers before connect() returns is handled without letting a stale callback in.
     */
    private fun claimLocked(token: Int, reported: ProbeLink): Boolean {
        if (!session.isCurrent(token)) return false
        val owned = link
        if (owned == null) {
            link = reported
            return true
        }
        return owned === reported
    }

    private fun publishLocked(token: Int, next: ProbeState) {
        if (session.apply(token, next)) _state.value = session.current()
    }

    /** Ends a run. Refuses when the run is stale, so a late callback cannot close a newer run's link. */
    private fun endLocked(token: Int, outcome: ProbeOutcome) {
        if (!session.isCurrent(token)) return
        cancelTimerLocked()
        closeOwnedLocked()
        publishLocked(token, outcome.state())
    }

    /** Permission is gone: the run ends here, its link is closed, and nothing is left to share. */
    private fun endWithPermissionLocked(token: Int) {
        if (!session.isCurrent(token)) return
        cancelTimerLocked()
        closeOwnedLocked()
        publishLocked(token, ProbeOutcome.NoPermission.state())
    }

    private fun closeOwnedLocked() {
        val owned = link ?: return
        link = null
        runCatching { owned.disconnect() }
        runCatching { owned.close() }
    }

    private fun cancelTimerLocked() {
        timer?.cancel()
        timer = null
    }

    private fun armConnectTimeoutLocked(token: Int) {
        cancelTimerLocked()
        timer = clock.after(ProbeLimits.CONNECT_TIMEOUT_MS) {
            synchronized(lock) {
                if (session.isCurrent(token) && session.current() == ProbeState.Connecting) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.ConnectTimeout))
                }
            }
        }
    }

    private fun armDiscoveryTimeoutLocked(token: Int) {
        cancelTimerLocked()
        timer = clock.after(ProbeLimits.DISCOVERY_TIMEOUT_MS) {
            synchronized(lock) {
                if (session.isCurrent(token) && session.current() == ProbeState.Discovering) {
                    endLocked(token, ProbeOutcome.Bad(ProbeFailure.DiscoveryTimeout))
                }
            }
        }
    }
}

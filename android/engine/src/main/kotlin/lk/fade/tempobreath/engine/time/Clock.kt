package lk.fade.tempobreath.engine.time

import lk.fade.tempobreath.engine.model.SessionId
import java.util.UUID

/** Monotonic clock in nanoseconds since boot for all live timing decisions. */
interface MonotonicClock {
    fun nowNs(): Long
}

/** Wall clock in UTC epoch milliseconds used strictly for history metadata. */
interface WallClock {
    fun nowEpochMs(): Long
}

/** Deterministic or UUID-backed generator for unique session IDs. */
fun interface SessionIdGenerator {
    fun nextId(): SessionId
}

/** Production UUID session ID generator. */
class UuidSessionIdGenerator : SessionIdGenerator {
    override fun nextId(): SessionId = SessionId(UUID.randomUUID().toString())
}

/** Deterministic session ID generator for tests. */
class SequentialSessionIdGenerator(
    private val prefix: String = "session-",
) : SessionIdGenerator {
    private var counter = 0L

    override fun nextId(): SessionId {
        counter += 1
        return SessionId("$prefix$counter")
    }
}

/**
 * Controllable virtual clock for deterministic engine tests.
 * Monotonic and wall clocks can advance together or independently to verify
 * active duration never depends on wall-clock jumps.
 */
class VirtualClock(
    initialMonotonicNs: Long = 0L,
    initialWallEpochMs: Long = 1_700_000_000_000L,
) : MonotonicClock, WallClock {

    private var monotonicNs: Long = initialMonotonicNs
    private var wallEpochMs: Long = initialWallEpochMs

    override fun nowNs(): Long = monotonicNs

    override fun nowEpochMs(): Long = wallEpochMs

    fun advanceByNs(deltaNs: Long) {
        require(deltaNs >= 0L) { "Monotonic clock cannot move backwards ($deltaNs)" }
        monotonicNs += deltaNs
        wallEpochMs += deltaNs / 1_000_000L
    }

    fun advanceByMs(deltaMs: Long) {
        require(deltaMs >= 0L) { "deltaMs must be non-negative ($deltaMs)" }
        advanceByNs(deltaMs * 1_000_000L)
    }

    fun advanceBySeconds(seconds: Long) {
        require(seconds >= 0L) { "seconds must be non-negative ($seconds)" }
        advanceByNs(seconds * 1_000_000_000L)
    }

    /** Adjusts wall time only without moving monotonic time (simulates NTP/timezone change). */
    fun shiftWallClockMs(deltaMs: Long) {
        wallEpochMs += deltaMs
    }
}

/** Pure JVM monotonic/wall clock suitable for non-Android callers. */
class SystemJvmClock : MonotonicClock, WallClock {
    override fun nowNs(): Long = System.nanoTime()
    override fun nowEpochMs(): Long = System.currentTimeMillis()
}

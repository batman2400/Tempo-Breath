package lk.fade.tempobreath.engine.input

import lk.fade.tempobreath.engine.model.SignalLossReason
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType

/** Events delivered from any step source into the session controller. */
sealed interface StepInputEvent {
    val tNs: Long

    data class StepDetected(val step: Step) : StepInputEvent {
        override val tNs: Long get() = step.tNs
    }

    data class SignalLost(
        override val tNs: Long,
        val reason: SignalLossReason,
    ) : StepInputEvent
}

/** Contract implemented by live accelerometer sensing, synthetic fixtures, and replays. */
interface StepInputSource {
    val sourceType: StepSourceType

    fun start(onEvent: (StepInputEvent) -> Unit)

    fun stop()
}

/**
 * Generates deterministic synthetic step streams using cumulative rational periods
 * (`startNs + (k * 60_000_000_000L) / cadenceSpm`) to avoid integer rounding drift.
 */
object DeterministicStepFixture {
    const val NANOS_PER_MINUTE: Long = 60_000_000_000L

    /**
     * Generates [stepCount] steps at [cadenceSpm], starting at [startNs].
     * Following architecture.md, lock is acquired after [lockAfterIntervals] credible intervals
     * (i.e., the 7th peak / index `startIndex + lockAfterIntervals`).
     */
    fun constantCadence(
        cadenceSpm: Int,
        startNs: Long,
        durationNs: Long,
        startIndex: Long = 0L,
        lockAfterIntervals: Int = 6,
    ): List<StepInputEvent.StepDetected> {
        require(cadenceSpm > 0) { "cadenceSpm must be positive" }
        require(durationNs >= 0L) { "durationNs must be non-negative" }
        require(lockAfterIntervals >= 0) { "lockAfterIntervals must be non-negative" }

        val periodNs = NANOS_PER_MINUTE / cadenceSpm
        val events = mutableListOf<StepInputEvent.StepDetected>()
        var k = 0L
        while (true) {
            val offsetNs = (k * NANOS_PER_MINUTE) / cadenceSpm
            if (offsetNs > durationNs) break
            val locked = k >= lockAfterIntervals
            events += StepInputEvent.StepDetected(
                Step(
                    index = startIndex + k,
                    tNs = startNs + offsetNs,
                    periodNs = periodNs,
                    locked = locked,
                ),
            )
            k += 1L
        }
        return events
    }

    /**
     * Builds the Phase 1 acceptance trace:
     * 150 spm walk for 19 s, paused gap, then resumed 150 spm walk for 21 s.
     */
    fun phase1WalkSegments(
        firstSegmentStartNs: Long,
        resumeStartNs: Long,
        cadenceSpm: Int = 150,
    ): Pair<List<StepInputEvent.StepDetected>, List<StepInputEvent.StepDetected>> {
        val first = constantCadence(
            cadenceSpm = cadenceSpm,
            startNs = firstSegmentStartNs,
            durationNs = 19_000_000_000L,
            startIndex = 0L,
        )
        val second = constantCadence(
            cadenceSpm = cadenceSpm,
            startNs = resumeStartNs,
            durationNs = 21_000_000_000L,
            startIndex = first.size.toLong(),
        )
        return first to second
    }
}

/**
 * Deterministic recording player that feeds recorded [StepInputEvent]s in timestamp order.
 * Can be stepped synchronously in unit tests using [emitUpTo] or [emitAll].
 */
class StepRecordingPlayer(
    private val events: List<StepInputEvent>,
    override val sourceType: StepSourceType = StepSourceType.RECORDED_REPLAY,
) : StepInputSource {

    private val sortedEvents: List<StepInputEvent> = events.sortedBy { it.tNs }
    private var cursor: Int = 0
    private var listener: ((StepInputEvent) -> Unit)? = null
    private var running: Boolean = false

    val isRunning: Boolean get() = running
    val emittedCount: Int get() = cursor
    val remainingCount: Int get() = (sortedEvents.size - cursor).coerceAtLeast(0)

    override fun start(onEvent: (StepInputEvent) -> Unit) {
        listener = onEvent
        running = true
    }

    override fun stop() {
        running = false
        listener = null
    }

    fun reset() {
        cursor = 0
    }

    /** Emits all queued events whose timestamp `tNs <= upToNs` while running. */
    fun emitUpTo(upToNs: Long): Int {
        val sink = listener ?: return 0
        if (!running) return 0
        var count = 0
        while (running && cursor < sortedEvents.size && sortedEvents[cursor].tNs <= upToNs) {
            sink(sortedEvents[cursor])
            cursor += 1
            count += 1
        }
        return count
    }

    /** Emits all remaining events immediately while running. */
    fun emitAll(): Int {
        val sink = listener ?: return 0
        if (!running) return 0
        var count = 0
        while (running && cursor < sortedEvents.size) {
            sink(sortedEvents[cursor])
            cursor += 1
            count += 1
        }
        return count
    }
}

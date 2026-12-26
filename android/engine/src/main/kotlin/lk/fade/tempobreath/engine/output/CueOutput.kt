package lk.fade.tempobreath.engine.output

import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.CueChannel

/** Output boundary for scheduling and cancelling audio/haptic prompts. */
interface CueOutput {
    fun enqueue(cue: Cue, channel: CueChannel)

    /**
     * Immediately stops active playback, drops queued cues, and invalidates any callback
     * belonging to an older generation (< [newGeneration]) for [sessionId].
     */
    fun cancelAll(sessionId: String, newGeneration: Long)
}

/**
 * Deterministic in-memory cue output for Phase 1 fake runs and unit tests.
 * Guarantees that cancelled or stale-generation cues can never be dispatched.
 */
class RecordingCueOutput : CueOutput {

    data class QueuedEntry(val cue: Cue, val channel: CueChannel)
    data class CancellationRecord(val sessionId: String, val newGeneration: Long)

    private val queued = mutableListOf<QueuedEntry>()
    private val delivered = mutableListOf<QueuedEntry>()
    private val cancellations = mutableListOf<CancellationRecord>()
    private val validGenerationBySession = mutableMapOf<String, Long>()

    val pendingCues: List<QueuedEntry>
        @Synchronized get() = queued.toList()

    val deliveredCues: List<QueuedEntry>
        @Synchronized get() = delivered.toList()

    val cancellationHistory: List<CancellationRecord>
        @Synchronized get() = cancellations.toList()

    @Synchronized
    override fun enqueue(cue: Cue, channel: CueChannel) {
        val minValid = validGenerationBySession[cue.sessionId] ?: 0L
        if (cue.generation < minValid) {
            return
        }
        // Keep at most one pending boundary per channel per architecture.md
        queued.removeAll { it.channel == channel && it.cue.sessionId == cue.sessionId }
        queued += QueuedEntry(cue, channel)
    }

    @Synchronized
    override fun cancelAll(sessionId: String, newGeneration: Long) {
        val existing = validGenerationBySession[sessionId] ?: 0L
        validGenerationBySession[sessionId] = maxOf(existing, newGeneration)
        queued.removeAll { it.cue.sessionId == sessionId || it.cue.generation < newGeneration }
        cancellations += CancellationRecord(sessionId, newGeneration)
    }

    /** Dispatches any queued cues whose deadline has arrived (`targetNs <= nowNs`). */
    @Synchronized
    fun dispatchDue(nowNs: Long): List<QueuedEntry> {
        val due = queued.filter { entry ->
            val minValid = validGenerationBySession[entry.cue.sessionId] ?: 0L
            entry.cue.generation >= minValid && entry.cue.targetNs <= nowNs
        }
        queued.removeAll(due)
        delivered += due
        return due
    }

    @Synchronized
    fun reset() {
        queued.clear()
        delivered.clear()
        cancellations.clear()
        validGenerationBySession.clear()
    }
}

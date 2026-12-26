package lk.fade.tempobreath.engine.cues

import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.Phase

/**
 * Pure monotonic deadline queue implementing architecture.md cue scheduling rules:
 * - At most one pending boundary per output channel.
 * - Deduplicates by (sessionId, generation, cycle, phase, channel).
 * - Rejects cues with old generation tokens (< minValidGeneration).
 * - Drops cues that are more than [EngineConfig.maxCueLatenessNs] (80 ms) late at dispatch.
 */
class CueDeadlineQueue(
    private val config: EngineConfig = EngineConfig(),
) {
    data class DedupeKey(
        val sessionId: String,
        val generation: Long,
        val cycle: Long,
        val phase: Phase,
        val channel: CueChannel,
    )

    data class PendingCue(
        val cue: Cue,
        val channel: CueChannel,
    )

    data class PollResult(
        val readyToPlay: List<PendingCue>,
        val droppedLate: List<PendingCue>,
    )

    private val pendingByChannel = LinkedHashMap<Pair<String, CueChannel>, PendingCue>()
    private val seenKeys = HashSet<DedupeKey>()
    private val minValidGeneration = HashMap<String, Long>()

    var droppedLateCount: Int = 0
        private set

    var droppedStaleGenerationCount: Int = 0
        private set

    var deduplicatedCount: Int = 0
        private set

    fun pendingCount(): Int = pendingByChannel.size

    fun pendingEntries(): List<PendingCue> = pendingByChannel.values.toList()

    /** Enqueues [cue] on [channel] if valid and not a duplicate. Returns true if accepted. */
    fun enqueue(cue: Cue, channel: CueChannel, nowNs: Long): Boolean {
        val minGen = minValidGeneration[cue.sessionId] ?: 0L
        if (cue.generation < minGen) {
            droppedStaleGenerationCount += 1
            return false
        }

        // Drop already-expired cues (> 80 ms late) immediately at enqueue
        if ((nowNs - cue.targetNs) > config.maxCueLatenessNs) {
            droppedLateCount += 1
            return false
        }

        val key = DedupeKey(
            sessionId = cue.sessionId,
            generation = cue.generation,
            cycle = cue.cycle,
            phase = cue.phase,
            channel = channel,
        )
        if (!seenKeys.add(key)) {
            deduplicatedCount += 1
            return false
        }

        // Keep at most one pending boundary per (sessionId, channel)
        pendingByChannel[cue.sessionId to channel] = PendingCue(cue, channel)
        return true
    }

    /**
     * Checks monotonic [nowNs] and returns cues ready to dispatch (due and within 80 ms lateness)
     * plus any cues dropped for exceeding 80 ms lateness.
     */
    fun pollDue(nowNs: Long): PollResult {
        val ready = mutableListOf<PendingCue>()
        val dropped = mutableListOf<PendingCue>()
        val toRemove = mutableListOf<Pair<String, CueChannel>>()

        for ((slot, entry) in pendingByChannel) {
            val minGen = minValidGeneration[entry.cue.sessionId] ?: 0L
            if (entry.cue.generation < minGen) {
                toRemove += slot
                droppedStaleGenerationCount += 1
                continue
            }
            if (nowNs >= entry.cue.targetNs) {
                toRemove += slot
                val latenessNs = nowNs - entry.cue.targetNs
                if (latenessNs > config.maxCueLatenessNs) {
                    dropped += entry
                    droppedLateCount += 1
                } else {
                    ready += entry
                }
            }
        }

        for (slot in toRemove) {
            pendingByChannel.remove(slot)
        }
        return PollResult(readyToPlay = ready, droppedLate = dropped)
    }

    /** Earliest pending target deadline across all channels, or null if empty. */
    fun nextDeadlineNs(): Long? = pendingByChannel.values.minOfOrNull { it.cue.targetNs }

    /** Cancels all pending cues for [sessionId] and permanently invalidates generations < [newGeneration]. */
    fun cancelAll(sessionId: String, newGeneration: Long) {
        val existing = minValidGeneration[sessionId] ?: 0L
        minValidGeneration[sessionId] = maxOf(existing, newGeneration)
        pendingByChannel.entries.removeAll { (_, entry) ->
            entry.cue.sessionId == sessionId || entry.cue.generation < newGeneration
        }
    }

    fun clear() {
        pendingByChannel.clear()
        seenKeys.clear()
        minValidGeneration.clear()
        droppedLateCount = 0
        droppedStaleGenerationCount = 0
        deduplicatedCount = 0
    }
}

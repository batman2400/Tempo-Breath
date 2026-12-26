package lk.fade.tempobreath.engine.timers

import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.GymConfig
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode

/** Immutable state of a foreground Gym or Recovery monotonic phase timer. */
data class TimerState(
    val mode: SessionMode,
    val gymConfig: GymConfig? = null,
    val breathingActive: Boolean = false,
    val tempoOnlyLocked: Boolean = true,
    val currentInterval: Int = 1,
    val completedIntervals: Int = 0,
    val totalIntervals: Int = 6,
    val isFirstHalf: Boolean = true,
    val firstHalfDurationNs: Long = 4_000_000_000L,
    val secondHalfDurationNs: Long = 6_000_000_000L,
    val phaseDeadlineNs: Long? = null,
    val remainingPhaseNs: Long = 4_000_000_000L,
) {
    val currentPhaseDurationNs: Long
        get() = if (isFirstHalf) firstHalfDurationNs else secondHalfDurationNs

    /** Active cue phase: Gym tempo-only strictly emits LOWER/LIFT (never INHALE/EXHALE). */
    val activeCuePhase: Phase
        get() = when (mode) {
            SessionMode.RECOVERY -> if (isFirstHalf) Phase.INHALE else Phase.EXHALE
            SessionMode.GYM -> if (breathingActive && !tempoOnlyLocked) {
                if (isFirstHalf) Phase.INHALE else Phase.EXHALE
            } else {
                if (isFirstHalf) Phase.LOWER else Phase.LIFT
            }

            else -> if (isFirstHalf) Phase.INHALE else Phase.EXHALE
        }

    val remainingSecondsCeil: Int
        get() = ((remainingPhaseNs + 999_999_999L) / 1_000_000_000L).toInt().coerceAtLeast(0)
}

data class TimerAdvanceResult(
    val state: TimerState,
    val cueToPlay: Cue? = null,
    val completedSession: Boolean = false,
    val stalledNeedsPause: Boolean = false,
    val intervalJustCompleted: Boolean = false,
)

/**
 * Pure monotonic phase timer engine for Gym (S05) and Recovery (S06).
 *
 * Guarantees (architecture.md & implementation.md Phase 6):
 * - Absolute monotonic deadlines (zero cumulative drift).
 * - Pause freezes exact remaining phase nanoseconds (works down to 1 ms before a phase change).
 * - Resume restores remaining duration without replaying or duplicating the current phase cue.
 * - Long scheduler stall (> 2 s past deadline) pauses cleanly for explicit resume instead of bursting.
 * - Exact finish boundary emits zero extra opening cue (no extra Inhale at 60 s or Lower at 40 s).
 * - Gym Tempo-only override is immediate and irreversible within that set.
 */
object TimerEngine {
    const val RECOVERY_INHALE_NS: Long = 4_000_000_000L
    const val RECOVERY_EXHALE_NS: Long = 6_000_000_000L
    const val RECOVERY_CYCLES: Int = 6
    const val MAX_STALL_TOLERANCE_NS: Long = 2_000_000_000L

    fun start(
        sessionId: SessionId,
        generation: Long,
        mode: SessionMode,
        gymConfig: GymConfig?,
        startMonotonicNs: Long,
    ): Pair<TimerState, Cue> {
        val state = when (mode) {
            SessionMode.GYM -> {
                val cfg = gymConfig ?: GymConfig()
                val lowerNs = cfg.lowerSeconds * 1_000_000_000L
                val liftNs = cfg.liftSeconds * 1_000_000_000L
                val breathAllowed = cfg.breathingEnabled
                TimerState(
                    mode = SessionMode.GYM,
                    gymConfig = cfg,
                    breathingActive = breathAllowed,
                    tempoOnlyLocked = !breathAllowed,
                    currentInterval = 1,
                    completedIntervals = 0,
                    totalIntervals = cfg.totalIntervals,
                    isFirstHalf = true,
                    firstHalfDurationNs = lowerNs,
                    secondHalfDurationNs = liftNs,
                    phaseDeadlineNs = startMonotonicNs + lowerNs,
                    remainingPhaseNs = lowerNs,
                )
            }

            SessionMode.RECOVERY -> {
                TimerState(
                    mode = SessionMode.RECOVERY,
                    gymConfig = null,
                    breathingActive = true,
                    tempoOnlyLocked = false,
                    currentInterval = 1,
                    completedIntervals = 0,
                    totalIntervals = RECOVERY_CYCLES,
                    isFirstHalf = true,
                    firstHalfDurationNs = RECOVERY_INHALE_NS,
                    secondHalfDurationNs = RECOVERY_EXHALE_NS,
                    phaseDeadlineNs = startMonotonicNs + RECOVERY_INHALE_NS,
                    remainingPhaseNs = RECOVERY_INHALE_NS,
                )
            }

            else -> error("TimerEngine supports GYM and RECOVERY only (got $mode)")
        }

        val openingCue = Cue(
            sessionId = sessionId.value,
            generation = generation,
            cycle = 1L,
            phase = state.activeCuePhase,
            intendedStep = null,
            targetNs = startMonotonicNs,
        )
        return state to openingCue
    }

    fun advanceTo(
        state: TimerState,
        sessionId: SessionId,
        generation: Long,
        nowNs: Long,
    ): TimerAdvanceResult {
        val deadline = state.phaseDeadlineNs ?: return TimerAdvanceResult(state)
        if (nowNs < deadline) {
            return TimerAdvanceResult(
                state = state.copy(remainingPhaseNs = (deadline - nowNs).coerceAtLeast(0L)),
            )
        }

        // Guard against long scheduler stalls: never convert missed boundaries into a cue burst!
        if ((nowNs - deadline) > MAX_STALL_TOLERANCE_NS) {
            return TimerAdvanceResult(
                state = state.copy(
                    phaseDeadlineNs = null,
                    remainingPhaseNs = state.currentPhaseDurationNs,
                ),
                stalledNeedsPause = true,
            )
        }

        if (state.isFirstHalf) {
            // Transition first half (Lower/Inhale) -> second half (Lift/Exhale)
            val nextDeadline = deadline + state.secondHalfDurationNs
            val remaining = (nextDeadline - nowNs).coerceAtLeast(0L)
            val nextState = state.copy(
                isFirstHalf = false,
                phaseDeadlineNs = nextDeadline,
                remainingPhaseNs = remaining,
            )
            val cue = Cue(
                sessionId = sessionId.value,
                generation = generation,
                cycle = nextState.currentInterval.toLong(),
                phase = nextState.activeCuePhase,
                intendedStep = null,
                targetNs = deadline,
            )
            return TimerAdvanceResult(state = nextState, cueToPlay = cue)
        } else {
            // Second half (Lift/Exhale) completed -> increment completed intervals
            val newCompleted = state.completedIntervals + 1
            if (newCompleted >= state.totalIntervals) {
                // Exact finish boundary: NO extra opening cue!
                val finishedState = state.copy(
                    completedIntervals = newCompleted,
                    phaseDeadlineNs = null,
                    remainingPhaseNs = 0L,
                )
                return TimerAdvanceResult(
                    state = finishedState,
                    cueToPlay = null,
                    completedSession = true,
                    intervalJustCompleted = true,
                )
            }

            // Open next interval (first half)
            val nextInterval = state.currentInterval + 1
            val nextDeadline = deadline + state.firstHalfDurationNs
            val remaining = (nextDeadline - nowNs).coerceAtLeast(0L)
            val nextState = state.copy(
                currentInterval = nextInterval,
                completedIntervals = newCompleted,
                isFirstHalf = true,
                phaseDeadlineNs = nextDeadline,
                remainingPhaseNs = remaining,
            )
            val cue = Cue(
                sessionId = sessionId.value,
                generation = generation,
                cycle = nextInterval.toLong(),
                phase = nextState.activeCuePhase,
                intendedStep = null,
                targetNs = deadline,
            )
            return TimerAdvanceResult(
                state = nextState,
                cueToPlay = cue,
                intervalJustCompleted = true,
            )
        }
    }

    fun pause(state: TimerState, nowNs: Long): TimerState {
        val deadline = state.phaseDeadlineNs ?: return state
        val remaining = (deadline - nowNs).coerceAtLeast(1L)
        return state.copy(
            phaseDeadlineNs = null,
            remainingPhaseNs = remaining,
        )
    }

    fun resume(state: TimerState, nowNs: Long): TimerState {
        val remaining = state.remainingPhaseNs.coerceAtLeast(1L)
        return state.copy(
            phaseDeadlineNs = nowNs + remaining,
            remainingPhaseNs = remaining,
        )
    }

    /** Irreversibly switches an active Gym set to Tempo-only (zero breath prompts allowed afterward). */
    fun switchToTempoOnly(state: TimerState): TimerState = state.copy(
        breathingActive = false,
        tempoOnlyLocked = true,
    )
}

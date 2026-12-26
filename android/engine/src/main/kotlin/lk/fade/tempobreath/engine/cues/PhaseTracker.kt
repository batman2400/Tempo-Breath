package lk.fade.tempobreath.engine.cues

import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.Step

/** Immutable state snapshot of [PhaseTracker] for pure reducer composition. */
data class PhaseTrackerState(
    val activeRatio: BreathingRatio = BreathingRatio.THREE_TWO,
    val pendingRatio: BreathingRatio? = null,
    val anchorStepIndex: Long? = null,
    val cycleNumber: Long = 0L,
    val currentPhase: Phase? = null,
    val stepInPhase: Int? = null,
    val totalStepsInPhase: Int? = null,
)

data class PhaseStepResult(
    val state: PhaseTrackerState,
    val scheduledCue: Cue?,
)

/**
 * Pure step-coupled phase tracker implementing architecture.md#schedule-by-step-identity.
 *
 * Rules:
 * - Predicts exactly one step ahead (`nextIndex = step.index + 1`).
 * - After lock, anchors the next predicted step as index 0 of a new pattern.
 * - With inhale `a` and exhale `b`, `offset = (nextIndex - anchor) mod (a + b)`:
 *   offset 0 schedules Inhale, offset `a` schedules Exhale, all other offsets are silent.
 * - Pending ratio changes apply ONCE at the next Inhale boundary, re-anchoring there.
 * - Pause and signal loss reset the tracker so reacquisition starts a fresh Inhale.
 */
object PhaseTracker {

    fun requestRatioChange(
        state: PhaseTrackerState,
        newRatio: BreathingRatio,
    ): PhaseTrackerState {
        if (state.anchorStepIndex == null) {
            return state.copy(activeRatio = newRatio, pendingRatio = null)
        }
        return if (newRatio == state.activeRatio) {
            state.copy(pendingRatio = null)
        } else {
            state.copy(pendingRatio = newRatio)
        }
    }

    fun reset(state: PhaseTrackerState): PhaseTrackerState {
        val effectiveRatio = state.pendingRatio ?: state.activeRatio
        return PhaseTrackerState(
            activeRatio = effectiveRatio,
            pendingRatio = null,
            anchorStepIndex = null,
            cycleNumber = 0L,
            currentPhase = null,
            stepInPhase = null,
            totalStepsInPhase = null,
        )
    }

    fun onLockedStep(
        state: PhaseTrackerState,
        sessionId: SessionId,
        generation: Long,
        step: Step,
        routeLeadTimeNs: Long = 0L,
    ): PhaseStepResult {
        require(step.locked) { "PhaseTracker requires a locked step" }
        val nextIndex = step.index + 1L
        val targetNs = if (step.periodNs > 0L) {
            (step.tNs + step.periodNs - routeLeadTimeNs).coerceAtLeast(0L)
        } else {
            step.tNs
        }

        // First locked step after acquisition/relock: anchor next predicted step as relative index 0.
        if (state.anchorStepIndex == null) {
            val ratio = state.pendingRatio ?: state.activeRatio
            val cue = if (step.periodNs > 0L) {
                Cue(
                    sessionId = sessionId.value,
                    generation = generation,
                    cycle = 1L,
                    phase = Phase.INHALE,
                    intendedStep = nextIndex,
                    targetNs = targetNs,
                )
            } else {
                null
            }
            return PhaseStepResult(
                state = PhaseTrackerState(
                    activeRatio = ratio,
                    pendingRatio = null,
                    anchorStepIndex = nextIndex,
                    cycleNumber = 1L,
                    currentPhase = Phase.INHALE,
                    stepInPhase = 1,
                    totalStepsInPhase = ratio.inhaleSteps,
                ),
                scheduledCue = cue,
            )
        }

        val currentAnchor = state.anchorStepIndex
        val currentRatio = state.activeRatio
        val currentCycleLen = currentRatio.cycleSteps.toLong()

        // Visual state for the step that just landed (`step.index`)
        val landedRel = (step.index - currentAnchor).coerceAtLeast(0L)
        val landedOffset = (landedRel % currentCycleLen).toInt()
        val (displayPhase, displayStepInPhase, displayPhaseLen) =
            if (landedOffset < currentRatio.inhaleSteps) {
                Triple(Phase.INHALE, landedOffset + 1, currentRatio.inhaleSteps)
            } else {
                Triple(Phase.EXHALE, landedOffset - currentRatio.inhaleSteps + 1, currentRatio.exhaleSteps)
            }

        // One-step-ahead boundary prediction (`nextIndex = step.index + 1`)
        val nextRel = (nextIndex - currentAnchor).coerceAtLeast(0L)
        val nextOffset = (nextRel % currentCycleLen).toInt()

        var nextRatio = currentRatio
        var nextPending = state.pendingRatio
        var nextAnchor = currentAnchor
        var nextCycleNumber = state.cycleNumber

        val scheduledPhase: Phase? = when {
            nextOffset == 0 -> {
                nextCycleNumber = state.cycleNumber + 1L
                val pending = state.pendingRatio
                if (pending != null) {
                    nextRatio = pending
                    nextPending = null
                    nextAnchor = nextIndex
                }
                Phase.INHALE
            }

            nextOffset == currentRatio.inhaleSteps -> Phase.EXHALE
            else -> null
        }

        val cue = if (scheduledPhase != null && step.periodNs > 0L) {
            Cue(
                sessionId = sessionId.value,
                generation = generation,
                cycle = nextCycleNumber,
                phase = scheduledPhase,
                intendedStep = nextIndex,
                targetNs = targetNs,
            )
        } else {
            null
        }

        return PhaseStepResult(
            state = PhaseTrackerState(
                activeRatio = nextRatio,
                pendingRatio = nextPending,
                anchorStepIndex = nextAnchor,
                cycleNumber = nextCycleNumber,
                currentPhase = displayPhase,
                stepInPhase = displayStepInPhase,
                totalStepsInPhase = displayPhaseLen,
            ),
            scheduledCue = cue,
        )
    }
}

package lk.fade.tempobreath.engine.session

import lk.fade.tempobreath.engine.cues.GhostDensity
import lk.fade.tempobreath.engine.cues.GhostGate
import lk.fade.tempobreath.engine.cues.GhostGateState
import lk.fade.tempobreath.engine.cues.PhaseTracker
import lk.fade.tempobreath.engine.cues.PhaseTrackerState
import lk.fade.tempobreath.engine.metrics.CadenceWindowState
import lk.fade.tempobreath.engine.metrics.CadenceWindows
import lk.fade.tempobreath.engine.metrics.WindowRecord
import lk.fade.tempobreath.engine.model.ActiveSessionRecord
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.SignalLossReason
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.timers.TimerEngine
import lk.fade.tempobreath.engine.timers.TimerState
import kotlin.math.roundToInt

/**
 * States from app-flow.md#session-reducer.
 */
enum class LifecyclePhase {
    IDLE,
    PREPARING,
    FINDING,
    GUIDING,
    TIMING,
    PAUSED,
    ENDING,
    SAVING,
    SAVED,
    SAVE_FAILED,
}

/** Immutable state snapshot owned exclusively by the serial session reducer. */
data class SessionState(
    val phase: LifecyclePhase = LifecyclePhase.IDLE,
    val sessionId: SessionId? = null,
    val generation: Long = 0L,
    val draft: SessionDraft = SessionDraft(),
    val startedAtEpochMs: Long? = null,
    val segmentStartMonotonicNs: Long? = null,
    val accumulatedActiveNs: Long = 0L,
    val lastObservedMonotonicNs: Long = 0L,
    val totalStepsDetected: Int = 0,
    val currentCadenceSpm: Int? = null,
    val phaseTracker: PhaseTrackerState = PhaseTrackerState(),
    val ghostGate: GhostGateState = GhostGateState(),
    val cadenceWindows: CadenceWindowState = CadenceWindowState(),
    val timerState: TimerState? = null,
    val lastSignalLossReason: SignalLossReason? = null,
    val pauseReason: PauseReason? = null,
    val attentionReason: AttentionReason? = null,
    val pendingSummary: SessionSummary? = null,
    val savedSessionId: SessionId? = null,
    val configVersion: String = EngineConfig().version,
) {
    val activeRatio: BreathingRatio
        get() = phaseTracker.activeRatio

    val pendingRatio: BreathingRatio?
        get() = phaseTracker.pendingRatio

    val currentCuePhase: Phase?
        get() = phaseTracker.currentPhase

    val stepInPhase: Int?
        get() = phaseTracker.stepInPhase

    val totalStepsInPhase: Int?
        get() = phaseTracker.totalStepsInPhase

    val cycleNumber: Long
        get() = phaseTracker.cycleNumber

    val isQuietCycle: Boolean
        get() = ghostGate.isQuietCycle

    val ghostDensity: GhostDensity
        get() = ghostGate.density

    val ghostFadingEnabled: Boolean
        get() = ghostGate.fadingEnabled
    /** Active workout duration in nanoseconds, strictly excluding paused intervals and wall-clock jumps. */
    val activeDurationNs: Long
        get() {
            val segStart = segmentStartMonotonicNs ?: return accumulatedActiveNs
            val delta = (lastObservedMonotonicNs - segStart).coerceAtLeast(0L)
            return accumulatedActiveNs + delta
        }

    val activeDurationMs: Long
        get() = activeDurationNs / 1_000_000L

    val isStartDisabled: Boolean
        get() = phase != LifecyclePhase.IDLE

    val isFinishEnabled: Boolean
        get() = phase == LifecyclePhase.FINDING ||
            phase == LifecyclePhase.GUIDING ||
            phase == LifecyclePhase.TIMING ||
            phase == LifecyclePhase.PAUSED

    val isSynthetic: Boolean
        get() = draft.sourceType != StepSourceType.LIVE_ACCELEROMETER

    val hasLiveOwner: Boolean
        get() = phase != LifecyclePhase.IDLE && phase != LifecyclePhase.SAVED
}

/** Input commands and asynchronous results accepted by [SessionReducer]. */
sealed interface SessionEvent {
    data class StartRequested(
        val sessionId: SessionId,
        val draft: SessionDraft,
        val atMonotonicNs: Long,
        val atWallEpochMs: Long,
    ) : SessionEvent

    data class PrepareSucceeded(
        val sessionId: SessionId,
        val atMonotonicNs: Long,
        val atWallEpochMs: Long,
    ) : SessionEvent

    data class PrepareFailed(
        val sessionId: SessionId,
        val reason: AttentionReason,
    ) : SessionEvent

    data class PrepareCancelled(
        val sessionId: SessionId,
    ) : SessionEvent

    data class ClockTick(
        val sessionId: SessionId,
        val atMonotonicNs: Long,
    ) : SessionEvent

    data class StepReceived(
        val sessionId: SessionId,
        val generation: Long,
        val step: Step,
    ) : SessionEvent

    data class SignalLost(
        val sessionId: SessionId,
        val generation: Long,
        val atMonotonicNs: Long,
        val reason: SignalLossReason,
    ) : SessionEvent

    data class RatioChangeRequested(
        val sessionId: SessionId,
        val newRatio: BreathingRatio,
    ) : SessionEvent

    data class FullCuesRequested(
        val sessionId: SessionId,
    ) : SessionEvent

    data class EnableGhostCueRequested(
        val sessionId: SessionId,
    ) : SessionEvent

    /** Immediate, irreversible Gym switch to Tempo-only (cancels active/queued breath prompts). */
    data class SwitchToTempoOnlyRequested(
        val sessionId: SessionId,
    ) : SessionEvent

    data class PauseRequested(
        val sessionId: SessionId,
        val reason: PauseReason,
        val atMonotonicNs: Long,
    ) : SessionEvent

    data class ResumeRequested(
        val sessionId: SessionId,
        val atMonotonicNs: Long,
    ) : SessionEvent

    data class FinishRequested(
        val sessionId: SessionId,
        val atMonotonicNs: Long,
    ) : SessionEvent

    /** Dispatched after output cancellation and input stop complete in [LifecyclePhase.ENDING]. */
    data class FinishCleanupCompleted(
        val sessionId: SessionId,
    ) : SessionEvent

    data class SaveCommitted(
        val sessionId: SessionId,
        val summary: SessionSummary,
    ) : SessionEvent

    data class SaveFailed(
        val sessionId: SessionId,
        val reason: String,
    ) : SessionEvent

    data class RetrySaveRequested(
        val sessionId: SessionId,
    ) : SessionEvent

    data class DiscardConfirmed(
        val sessionId: SessionId,
    ) : SessionEvent

    data class SummaryOpened(
        val sessionId: SessionId,
    ) : SessionEvent

    data object DismissAttention : SessionEvent
}

/** Side effects emitted in strict execution order by [SessionReducer]. */
sealed interface SessionEffect {
    data class ValidateStart(val sessionId: SessionId, val draft: SessionDraft) : SessionEffect
    data class CreateActiveRecord(val record: ActiveSessionRecord) : SessionEffect
    data class CheckpointProgress(
        val sessionId: SessionId,
        val activeDurationMs: Long,
        val totalStepsDetected: Int,
        val completedWindows: List<WindowRecord>,
        val completedTimerIntervals: Int? = null,
    ) : SessionEffect
    data class DeleteActiveRecord(val sessionId: SessionId) : SessionEffect
    data class StartInput(val sessionId: SessionId, val generation: Long, val sourceType: StepSourceType) : SessionEffect
    data class StopInput(val sessionId: SessionId) : SessionEffect
    data class EnqueueCue(val cue: Cue, val channel: lk.fade.tempobreath.engine.model.CueChannel) : SessionEffect
    data class CancelOutput(val sessionId: SessionId, val newGeneration: Long) : SessionEffect
    data class CompleteFinishCleanup(val sessionId: SessionId) : SessionEffect
    data class PersistSummary(val summary: SessionSummary) : SessionEffect
    data class NavigateToActive(val sessionId: SessionId) : SessionEffect
    data class NavigateToPaused(val sessionId: SessionId) : SessionEffect
    data class NavigateToSummary(val sessionId: SessionId) : SessionEffect
    data object NavigateToHome : SessionEffect
}

data class ReduceResult(
    val state: SessionState,
    val effects: List<SessionEffect> = emptyList(),
)

/**
 * Pure, deterministic serial reducer implementing the state machine in app-flow.md.
 *
 * Invariants:
 * 1. Rejects all events for a non-matching sessionId.
 * 2. Rejects step/signal events carrying an old generation token.
 * 3. Always emits [SessionEffect.CancelOutput] before any screen navigation or persistence effect.
 * 4. Models active duration strictly from monotonic active segments, independent of paused/wall time.
 * 5. Makes repeated Start and Finish requests harmless no-ops.
 */
class SessionReducer(
    private val config: EngineConfig = EngineConfig(),
) {
    fun reduce(state: SessionState, event: SessionEvent): ReduceResult = when (event) {
        is SessionEvent.StartRequested -> onStartRequested(state, event)
        is SessionEvent.PrepareSucceeded -> onPrepareSucceeded(state, event)
        is SessionEvent.PrepareFailed -> onPrepareFailed(state, event)
        is SessionEvent.PrepareCancelled -> onPrepareCancelled(state, event)
        is SessionEvent.ClockTick -> onClockTick(state, event)
        is SessionEvent.StepReceived -> onStepReceived(state, event)
        is SessionEvent.SignalLost -> onSignalLost(state, event)
        is SessionEvent.RatioChangeRequested -> onRatioChangeRequested(state, event)
        is SessionEvent.FullCuesRequested -> onFullCuesRequested(state, event)
        is SessionEvent.EnableGhostCueRequested -> onEnableGhostCueRequested(state, event)
        is SessionEvent.SwitchToTempoOnlyRequested -> onSwitchToTempoOnlyRequested(state, event)
        is SessionEvent.PauseRequested -> onPauseRequested(state, event)
        is SessionEvent.ResumeRequested -> onResumeRequested(state, event)
        is SessionEvent.FinishRequested -> onFinishRequested(state, event)
        is SessionEvent.FinishCleanupCompleted -> onFinishCleanupCompleted(state, event)
        is SessionEvent.SaveCommitted -> onSaveCommitted(state, event)
        is SessionEvent.SaveFailed -> onSaveFailed(state, event)
        is SessionEvent.RetrySaveRequested -> onRetrySaveRequested(state, event)
        is SessionEvent.DiscardConfirmed -> onDiscardConfirmed(state, event)
        is SessionEvent.SummaryOpened -> onSummaryOpened(state, event)
        SessionEvent.DismissAttention -> onDismissAttention(state)
    }

    private fun onStartRequested(
        state: SessionState,
        event: SessionEvent.StartRequested,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.IDLE) {
            return ReduceResult(state)
        }
        val nextGeneration = state.generation + 1L
        val scoringEnabled = event.draft.mode == SessionMode.RUN_WALK &&
            event.draft.sourceType == StepSourceType.LIVE_ACCELEROMETER
        val nextState = SessionState(
            phase = LifecyclePhase.PREPARING,
            sessionId = event.sessionId,
            generation = nextGeneration,
            draft = event.draft,
            phaseTracker = PhaseTrackerState(activeRatio = event.draft.ratio),
            ghostGate = GhostGate.initial(fadingEnabled = event.draft.ghostCueEnabled),
            cadenceWindows = CadenceWindowState(enabled = scoringEnabled),
            startedAtEpochMs = event.atWallEpochMs,
            segmentStartMonotonicNs = null,
            accumulatedActiveNs = 0L,
            lastObservedMonotonicNs = event.atMonotonicNs,
            configVersion = config.version,
        )
        return ReduceResult(
            state = nextState,
            effects = listOf(SessionEffect.ValidateStart(event.sessionId, event.draft)),
        )
    }

    private fun onPrepareSucceeded(
        state: SessionState,
        event: SessionEvent.PrepareSucceeded,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.PREPARING || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        val nextPhase = when (state.draft.mode) {
            SessionMode.RUN_WALK, SessionMode.DEMO -> LifecyclePhase.FINDING
            SessionMode.GYM, SessionMode.RECOVERY -> LifecyclePhase.TIMING
        }
        val startedTimer = if (nextPhase == LifecyclePhase.TIMING) {
            TimerEngine.start(
                sessionId = event.sessionId,
                generation = state.generation,
                mode = state.draft.mode,
                gymConfig = state.draft.gymConfig,
                startMonotonicNs = event.atMonotonicNs,
            )
        } else {
            null
        }
        val nextState = state.copy(
            phase = nextPhase,
            startedAtEpochMs = event.atWallEpochMs,
            segmentStartMonotonicNs = event.atMonotonicNs,
            lastObservedMonotonicNs = maxOf(state.lastObservedMonotonicNs, event.atMonotonicNs),
            cadenceWindows = CadenceWindows.startSegment(state.cadenceWindows, event.atMonotonicNs),
            timerState = startedTimer?.first,
            attentionReason = null,
        )
        val isDemo = state.draft.mode == SessionMode.DEMO || state.draft.sourceType == StepSourceType.DEMO
        val effects = buildList {
            if (!isDemo) {
                add(
                    SessionEffect.CreateActiveRecord(
                        ActiveSessionRecord(
                            sessionId = event.sessionId,
                            mode = state.draft.mode,
                            sourceType = state.draft.sourceType,
                            ratio = state.activeRatio,
                            cueChannel = state.draft.cueChannel,
                            ghostCueEnabled = state.draft.ghostCueEnabled,
                            startedAtEpochMs = event.atWallEpochMs,
                            configVersion = state.configVersion,
                        ),
                    ),
                )
            }
            if (nextPhase == LifecyclePhase.FINDING) {
                add(SessionEffect.StartInput(event.sessionId, nextState.generation, state.draft.sourceType))
            }
            startedTimer?.second?.let { openingCue ->
                add(SessionEffect.EnqueueCue(cue = openingCue, channel = state.draft.cueChannel))
            }
            add(SessionEffect.NavigateToActive(event.sessionId))
        }
        return ReduceResult(nextState, effects)
    }

    private fun onPrepareFailed(
        state: SessionState,
        event: SessionEvent.PrepareFailed,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.PREPARING || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        val nextGeneration = state.generation + 1L
        val nextState = SessionState(
            phase = LifecyclePhase.IDLE,
            sessionId = null,
            generation = nextGeneration,
            draft = state.draft,
            attentionReason = event.reason,
            configVersion = config.version,
        )
        return ReduceResult(
            state = nextState,
            effects = listOf(SessionEffect.CancelOutput(event.sessionId, nextGeneration)),
        )
    }

    private fun onPrepareCancelled(
        state: SessionState,
        event: SessionEvent.PrepareCancelled,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.PREPARING || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        val nextGeneration = state.generation + 1L
        return ReduceResult(
            state = SessionState(
                phase = LifecyclePhase.IDLE,
                sessionId = null,
                generation = nextGeneration,
                draft = state.draft,
                configVersion = config.version,
            ),
            effects = listOf(SessionEffect.CancelOutput(event.sessionId, nextGeneration)),
        )
    }

    private fun onClockTick(
        state: SessionState,
        event: SessionEvent.ClockTick,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING &&
            state.phase != LifecyclePhase.GUIDING &&
            state.phase != LifecyclePhase.TIMING
        ) {
            return ReduceResult(state)
        }
        val clampedNow = maxOf(state.lastObservedMonotonicNs, event.atMonotonicNs)
        if (state.phase == LifecyclePhase.TIMING && state.timerState != null) {
            val advance = TimerEngine.advanceTo(
                state = state.timerState,
                sessionId = event.sessionId,
                generation = state.generation,
                nowNs = clampedNow,
            )
            if (advance.stalledNeedsPause) {
                // Never convert a long stall into a cue burst: pause cleanly for explicit resume.
                return onPauseRequested(
                    state.copy(timerState = advance.state),
                    SessionEvent.PauseRequested(event.sessionId, PauseReason.APP_BACKGROUNDED, clampedNow),
                )
            }
            if (advance.completedSession) {
                // Exact finish boundary: complete cleanly with ZERO extra opening cue!
                return onFinishRequested(
                    state.copy(
                        lastObservedMonotonicNs = clampedNow,
                        timerState = advance.state,
                    ),
                    SessionEvent.FinishRequested(event.sessionId, clampedNow),
                )
            }
            val nextState = state.copy(
                lastObservedMonotonicNs = clampedNow,
                timerState = advance.state,
            )
            val effects = buildList {
                advance.cueToPlay?.let { cue ->
                    add(SessionEffect.EnqueueCue(cue = cue, channel = state.draft.cueChannel))
                }
                if (advance.intervalJustCompleted) {
                    add(
                        SessionEffect.CheckpointProgress(
                            sessionId = event.sessionId,
                            activeDurationMs = nextState.activeDurationMs,
                            totalStepsDetected = 0,
                            completedWindows = emptyList(),
                            completedTimerIntervals = advance.state.completedIntervals,
                        ),
                    )
                }
            }
            return ReduceResult(nextState, effects)
        }

        val updatedWindows = CadenceWindows.advanceTo(state.cadenceWindows, clampedNow, config)
        val nextState = state.copy(
            lastObservedMonotonicNs = clampedNow,
            cadenceWindows = updatedWindows,
        )
        val effects = if (updatedWindows.completedWindows.size > state.cadenceWindows.completedWindows.size) {
            listOf(
                SessionEffect.CheckpointProgress(
                    sessionId = event.sessionId,
                    activeDurationMs = nextState.activeDurationMs,
                    totalStepsDetected = nextState.totalStepsDetected,
                    completedWindows = updatedWindows.completedWindows,
                ),
            )
        } else {
            emptyList()
        }
        return ReduceResult(nextState, effects)
    }

    private fun onStepReceived(
        state: SessionState,
        event: SessionEvent.StepReceived,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.generation != event.generation) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING && state.phase != LifecyclePhase.GUIDING) {
            return ReduceResult(state)
        }

        val nowNs = maxOf(state.lastObservedMonotonicNs, event.step.tNs)
        val newStepCount = state.totalStepsDetected + 1
        val updatedWindows = CadenceWindows.onStep(state.cadenceWindows, event.step, config)

        if (!event.step.locked) {
            if (state.phase == LifecyclePhase.GUIDING) {
                val nextGeneration = state.generation + 1L
                return ReduceResult(
                    state = state.copy(
                        phase = LifecyclePhase.FINDING,
                        generation = nextGeneration,
                        lastObservedMonotonicNs = nowNs,
                        totalStepsDetected = newStepCount,
                        currentCadenceSpm = null,
                        phaseTracker = PhaseTracker.reset(state.phaseTracker),
                        ghostGate = GhostGate.resetOnBreak(state.ghostGate),
                        cadenceWindows = updatedWindows,
                        lastSignalLossReason = SignalLossReason.HIGH_DISPERSION,
                    ),
                    effects = listOf(SessionEffect.CancelOutput(event.sessionId, nextGeneration)),
                )
            }
            return ReduceResult(
                state = state.copy(
                    lastObservedMonotonicNs = nowNs,
                    totalStepsDetected = newStepCount,
                    cadenceWindows = updatedWindows,
                ),
            )
        }

        val phaseResult = PhaseTracker.onLockedStep(
            state = state.phaseTracker,
            sessionId = event.sessionId,
            generation = state.generation,
            step = event.step,
        )

        val ratioSwitchedOnInhale = phaseResult.state.activeRatio != state.phaseTracker.activeRatio
        val scheduledCue = phaseResult.scheduledCue
        val nextGhostGate = when {
            scheduledCue != null && scheduledCue.phase == Phase.INHALE -> {
                val baseGate = if (ratioSwitchedOnInhale) {
                    GhostGate.resetOnBreak(state.ghostGate)
                } else {
                    state.ghostGate
                }
                GhostGate.onNewCycleOpening(baseGate, event.step.periodNs, config)
            }

            else -> state.ghostGate
        }

        val cadenceSpm = if (event.step.periodNs > 0L) {
            (60_000_000_000.0 / event.step.periodNs.toDouble()).roundToInt()
        } else {
            state.currentCadenceSpm
        }

        val nextState = state.copy(
            phase = LifecyclePhase.GUIDING,
            lastObservedMonotonicNs = nowNs,
            totalStepsDetected = newStepCount,
            currentCadenceSpm = cadenceSpm,
            phaseTracker = phaseResult.state,
            ghostGate = nextGhostGate,
            cadenceWindows = updatedWindows,
            lastSignalLossReason = null,
        )

        val effects = buildList {
            if (scheduledCue != null && nextGhostGate.playCurrentCycle) {
                add(SessionEffect.EnqueueCue(cue = scheduledCue, channel = state.draft.cueChannel))
            }
            if (updatedWindows.completedWindows.size > state.cadenceWindows.completedWindows.size) {
                add(
                    SessionEffect.CheckpointProgress(
                        sessionId = event.sessionId,
                        activeDurationMs = nextState.activeDurationMs,
                        totalStepsDetected = newStepCount,
                        completedWindows = updatedWindows.completedWindows,
                    ),
                )
            }
        }
        return ReduceResult(nextState, effects)
    }

    private fun onRatioChangeRequested(
        state: SessionState,
        event: SessionEvent.RatioChangeRequested,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING &&
            state.phase != LifecyclePhase.GUIDING &&
            state.phase != LifecyclePhase.PAUSED
        ) {
            return ReduceResult(state)
        }
        val updatedTracker = PhaseTracker.requestRatioChange(state.phaseTracker, event.newRatio)
        return ReduceResult(
            state = state.copy(
                phaseTracker = updatedTracker,
                draft = state.draft.copy(ratio = updatedTracker.activeRatio),
            ),
        )
    }

    private fun onFullCuesRequested(
        state: SessionState,
        event: SessionEvent.FullCuesRequested,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING &&
            state.phase != LifecyclePhase.GUIDING &&
            state.phase != LifecyclePhase.PAUSED
        ) {
            return ReduceResult(state)
        }
        return ReduceResult(
            state = state.copy(
                ghostGate = GhostGate.requestFullCues(state.ghostGate),
                draft = state.draft.copy(ghostCueEnabled = false),
            ),
        )
    }

    private fun onEnableGhostCueRequested(
        state: SessionState,
        event: SessionEvent.EnableGhostCueRequested,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING &&
            state.phase != LifecyclePhase.GUIDING &&
            state.phase != LifecyclePhase.PAUSED
        ) {
            return ReduceResult(state)
        }
        return ReduceResult(
            state = state.copy(
                ghostGate = GhostGate.enableGhostCue(state.ghostGate),
                draft = state.draft.copy(ghostCueEnabled = true),
            ),
        )
    }

    private fun onSwitchToTempoOnlyRequested(
        state: SessionState,
        event: SessionEvent.SwitchToTempoOnlyRequested,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.draft.mode != SessionMode.GYM) return ReduceResult(state)
        val timer = state.timerState ?: return ReduceResult(state)
        if (state.phase != LifecyclePhase.TIMING && state.phase != LifecyclePhase.PAUSED) {
            return ReduceResult(state)
        }
        if (timer.tempoOnlyLocked && !timer.breathingActive) {
            return ReduceResult(state)
        }
        // Immediately increment generation & cancel all active/queued breath prompts (T13).
        val nextGeneration = state.generation + 1L
        return ReduceResult(
            state = state.copy(
                generation = nextGeneration,
                timerState = TimerEngine.switchToTempoOnly(timer),
            ),
            effects = listOf(SessionEffect.CancelOutput(event.sessionId, nextGeneration)),
        )
    }

    private fun onSignalLost(
        state: SessionState,
        event: SessionEvent.SignalLost,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.generation != event.generation) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING && state.phase != LifecyclePhase.GUIDING) {
            return ReduceResult(state)
        }
        val nextGeneration = state.generation + 1L
        val nowNs = maxOf(state.lastObservedMonotonicNs, event.atMonotonicNs)
        return ReduceResult(
            state = state.copy(
                phase = LifecyclePhase.FINDING,
                generation = nextGeneration,
                lastObservedMonotonicNs = nowNs,
                currentCadenceSpm = null,
                phaseTracker = PhaseTracker.reset(state.phaseTracker),
                ghostGate = GhostGate.resetOnBreak(state.ghostGate),
                cadenceWindows = CadenceWindows.onSignalLost(state.cadenceWindows, nowNs, config),
                lastSignalLossReason = event.reason,
            ),
            effects = listOf(SessionEffect.CancelOutput(event.sessionId, nextGeneration)),
        )
    }

    private fun onPauseRequested(
        state: SessionState,
        event: SessionEvent.PauseRequested,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.phase != LifecyclePhase.FINDING &&
            state.phase != LifecyclePhase.GUIDING &&
            state.phase != LifecyclePhase.TIMING
        ) {
            return ReduceResult(state)
        }
        val foldedActiveNs = foldActiveDuration(state, event.atMonotonicNs)
        val nextGeneration = state.generation + 1L
        val closedWindows = CadenceWindows.endSegment(state.cadenceWindows, event.atMonotonicNs, config)
        val pausedTimer = state.timerState?.let { TimerEngine.pause(it, event.atMonotonicNs) }
        val nextState = state.copy(
            phase = LifecyclePhase.PAUSED,
            generation = nextGeneration,
            segmentStartMonotonicNs = null,
            accumulatedActiveNs = foldedActiveNs,
            lastObservedMonotonicNs = maxOf(state.lastObservedMonotonicNs, event.atMonotonicNs),
            currentCadenceSpm = null,
            phaseTracker = PhaseTracker.reset(state.phaseTracker),
            ghostGate = GhostGate.resetOnBreak(state.ghostGate),
            cadenceWindows = closedWindows,
            timerState = pausedTimer,
            pauseReason = event.reason,
        )
        return ReduceResult(
            state = nextState,
            effects = listOf(
                SessionEffect.CancelOutput(event.sessionId, nextGeneration),
                SessionEffect.StopInput(event.sessionId),
                SessionEffect.NavigateToPaused(event.sessionId),
            ),
        )
    }

    private fun onResumeRequested(
        state: SessionState,
        event: SessionEvent.ResumeRequested,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.PAUSED || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        val nextPhase = when (state.draft.mode) {
            SessionMode.RUN_WALK, SessionMode.DEMO -> LifecyclePhase.FINDING
            SessionMode.GYM, SessionMode.RECOVERY -> LifecyclePhase.TIMING
        }
        val nowNs = maxOf(state.lastObservedMonotonicNs, event.atMonotonicNs)
        val resumedTimer = state.timerState?.let { TimerEngine.resume(it, nowNs) }
        val nextState = state.copy(
            phase = nextPhase,
            segmentStartMonotonicNs = nowNs,
            lastObservedMonotonicNs = nowNs,
            cadenceWindows = CadenceWindows.startSegment(state.cadenceWindows, nowNs),
            timerState = resumedTimer,
            pauseReason = null,
        )
        val effects = buildList {
            if (nextPhase == LifecyclePhase.FINDING) {
                add(SessionEffect.StartInput(event.sessionId, nextState.generation, state.draft.sourceType))
            }
            add(SessionEffect.NavigateToActive(event.sessionId))
        }
        return ReduceResult(nextState, effects)
    }

    private fun onFinishRequested(
        state: SessionState,
        event: SessionEvent.FinishRequested,
    ): ReduceResult {
        if (state.sessionId != event.sessionId || !state.isFinishEnabled) {
            return ReduceResult(state)
        }
        val foldedActiveNs = foldActiveDuration(state, event.atMonotonicNs)
        val nextGeneration = state.generation + 1L
        val finalWindows = CadenceWindows.endSegment(state.cadenceWindows, event.atMonotonicNs, config)
        val isTimerMode = state.draft.mode == SessionMode.GYM || state.draft.mode == SessionMode.RECOVERY
        val summary = SessionSummary(
            sessionId = event.sessionId,
            mode = state.draft.mode,
            sourceType = state.draft.sourceType,
            ratio = state.activeRatio,
            cueChannel = state.draft.cueChannel,
            ghostCueEnabled = state.draft.ghostCueEnabled,
            startedAtEpochMs = state.startedAtEpochMs ?: 0L,
            activeDurationMs = foldedActiveNs / 1_000_000L,
            totalStepsDetected = state.totalStepsDetected,
            configVersion = state.configVersion,
            // Timer summaries NEVER publish cadence counts (architecture.md & Phase 6 pass gate)
            counts = if (!isTimerMode && finalWindows.enabled) finalWindows.counts() else null,
            windows = if (!isTimerMode && finalWindows.enabled) finalWindows.completedWindows else emptyList(),
            completedTimerIntervals = if (isTimerMode) state.timerState?.completedIntervals ?: 0 else null,
        )
        val nextState = state.copy(
            phase = LifecyclePhase.ENDING,
            generation = nextGeneration,
            segmentStartMonotonicNs = null,
            accumulatedActiveNs = foldedActiveNs,
            lastObservedMonotonicNs = maxOf(state.lastObservedMonotonicNs, event.atMonotonicNs),
            currentCadenceSpm = null,
            phaseTracker = PhaseTracker.reset(state.phaseTracker),
            ghostGate = GhostGate.resetOnBreak(state.ghostGate),
            cadenceWindows = finalWindows,
            pauseReason = null,
            pendingSummary = summary,
        )
        // Always cancel output and stop input BEFORE transitioning to Saving or navigating.
        return ReduceResult(
            state = nextState,
            effects = listOf(
                SessionEffect.CancelOutput(event.sessionId, nextGeneration),
                SessionEffect.StopInput(event.sessionId),
                SessionEffect.CompleteFinishCleanup(event.sessionId),
            ),
        )
    }

    private fun onFinishCleanupCompleted(
        state: SessionState,
        event: SessionEvent.FinishCleanupCompleted,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.ENDING || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        val isDemo = state.draft.mode == SessionMode.DEMO ||
            state.draft.sourceType == StepSourceType.DEMO
        if (isDemo) {
            return ReduceResult(
                state = SessionState(
                    phase = LifecyclePhase.IDLE,
                    sessionId = null,
                    generation = state.generation + 1L,
                    draft = state.draft,
                    configVersion = config.version,
                ),
                effects = listOf(SessionEffect.NavigateToHome),
            )
        }
        val summary = state.pendingSummary ?: return ReduceResult(state)
        return ReduceResult(
            state = state.copy(phase = LifecyclePhase.SAVING),
            effects = listOf(SessionEffect.PersistSummary(summary)),
        )
    }

    private fun onSaveCommitted(
        state: SessionState,
        event: SessionEvent.SaveCommitted,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.SAVING || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        return ReduceResult(
            state = state.copy(
                phase = LifecyclePhase.SAVED,
                pendingSummary = event.summary,
                savedSessionId = event.sessionId,
                attentionReason = null,
            ),
            effects = listOf(SessionEffect.NavigateToSummary(event.sessionId)),
        )
    }

    private fun onSaveFailed(
        state: SessionState,
        event: SessionEvent.SaveFailed,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.SAVING || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        return ReduceResult(
            state = state.copy(
                phase = LifecyclePhase.SAVE_FAILED,
                attentionReason = AttentionReason.SAVE_FAILED,
            ),
        )
    }

    private fun onRetrySaveRequested(
        state: SessionState,
        event: SessionEvent.RetrySaveRequested,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.SAVE_FAILED || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        val summary = state.pendingSummary ?: return ReduceResult(state)
        return ReduceResult(
            state = state.copy(
                phase = LifecyclePhase.SAVING,
                attentionReason = null,
            ),
            effects = listOf(SessionEffect.PersistSummary(summary)),
        )
    }

    private fun onDiscardConfirmed(
        state: SessionState,
        event: SessionEvent.DiscardConfirmed,
    ): ReduceResult {
        if (state.sessionId != event.sessionId) return ReduceResult(state)
        if (state.phase != LifecyclePhase.PAUSED && state.phase != LifecyclePhase.SAVE_FAILED) {
            return ReduceResult(state)
        }
        val nextGeneration = state.generation + 1L
        val isDemo = state.draft.mode == SessionMode.DEMO || state.draft.sourceType == StepSourceType.DEMO
        return ReduceResult(
            state = SessionState(
                phase = LifecyclePhase.IDLE,
                sessionId = null,
                generation = nextGeneration,
                draft = state.draft,
                configVersion = config.version,
            ),
            effects = buildList {
                add(SessionEffect.CancelOutput(event.sessionId, nextGeneration))
                add(SessionEffect.StopInput(event.sessionId))
                if (!isDemo) {
                    add(SessionEffect.DeleteActiveRecord(event.sessionId))
                }
                add(SessionEffect.NavigateToHome)
            },
        )
    }

    private fun onSummaryOpened(
        state: SessionState,
        event: SessionEvent.SummaryOpened,
    ): ReduceResult {
        if (state.phase != LifecyclePhase.SAVED || state.sessionId != event.sessionId) {
            return ReduceResult(state)
        }
        return ReduceResult(
            state = SessionState(
                phase = LifecyclePhase.IDLE,
                sessionId = null,
                generation = state.generation + 1L,
                draft = state.draft,
                configVersion = config.version,
            ),
        )
    }

    private fun onDismissAttention(state: SessionState): ReduceResult {
        if (state.phase == LifecyclePhase.SAVE_FAILED) {
            // Pending save panel stays visible until resolved per app-flow.md.
            return ReduceResult(state)
        }
        return ReduceResult(state.copy(attentionReason = null))
    }

    private fun foldActiveDuration(state: SessionState, atMonotonicNs: Long): Long {
        val segStart = state.segmentStartMonotonicNs ?: return state.accumulatedActiveNs
        val delta = (atMonotonicNs - segStart).coerceAtLeast(0L)
        return state.accumulatedActiveNs + delta
    }
}

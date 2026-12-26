package lk.fade.tempobreath.engine.session

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SaveResult
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.CueOutput
import lk.fade.tempobreath.engine.storage.SessionStore
import lk.fade.tempobreath.engine.time.MonotonicClock
import lk.fade.tempobreath.engine.time.SessionIdGenerator
import lk.fade.tempobreath.engine.time.WallClock

/** Navigation events emitted only after required output cancellation has already occurred. */
sealed interface NavigationCommand {
    data class OpenActive(val sessionId: SessionId) : NavigationCommand
    data class OpenPaused(val sessionId: SessionId) : NavigationCommand
    data class OpenSummary(val sessionId: SessionId) : NavigationCommand
    data object ReturnHome : NavigationCommand
}

/**
 * Single serial owner for the session state machine and its side effects.
 *
 * All state mutations are serialized through [reducerMutex] on [eventDispatcher], while
 * persistence runs on [ioDispatcher]. Activity rotation/recreation reattaches to this
 * single controller instance rather than creating another one.
 */
class SessionController(
    private val config: EngineConfig = EngineConfig(),
    private val monotonicClock: MonotonicClock,
    private val wallClock: WallClock,
    private val idGenerator: SessionIdGenerator,
    private val cueOutput: CueOutput,
    private val sessionStore: SessionStore,
    private val stepInputFactory: (StepSourceType) -> StepInputSource,
    private val prerequisiteValidator: (SessionDraft) -> AttentionReason? = { null },
    private val eventDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val reducer = SessionReducer(config)
    private val scope = CoroutineScope(SupervisorJob() + eventDispatcher)
    private val reducerMutex = Mutex()

    private val _state = MutableStateFlow(SessionState(configVersion = config.version))
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _navigation = MutableSharedFlow<NavigationCommand>(extraBufferCapacity = 16)
    val navigation: SharedFlow<NavigationCommand> = _navigation.asSharedFlow()

    private var activeInputSource: StepInputSource? = null

    /** Starts a new session from [draft]; ignored if a session is already preparing or active. */
    suspend fun startSession(draft: SessionDraft): SessionId? {
        val id = idGenerator.nextId()
        val beforePhase = _state.value.phase
        if (beforePhase != LifecyclePhase.IDLE) return null
        dispatch(
            SessionEvent.StartRequested(
                sessionId = id,
                draft = draft,
                atMonotonicNs = monotonicClock.nowNs(),
                atWallEpochMs = wallClock.nowEpochMs(),
            ),
        )
        return id
    }

    suspend fun tick() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.ClockTick(currentId, monotonicClock.nowNs()))
    }

    suspend fun pause(reason: PauseReason = PauseReason.USER_PAUSED) {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.PauseRequested(currentId, reason, monotonicClock.nowNs()))
    }

    /** Pause scoped by sessionId (used by notification PendingIntents to reject stale actions). */
    suspend fun pauseForSession(sessionId: SessionId, reason: PauseReason = PauseReason.USER_PAUSED) {
        dispatch(SessionEvent.PauseRequested(sessionId, reason, monotonicClock.nowNs()))
    }

    suspend fun requestRatioChange(newRatio: lk.fade.tempobreath.engine.model.BreathingRatio) {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.RatioChangeRequested(currentId, newRatio))
    }

    suspend fun requestFullCues() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.FullCuesRequested(currentId))
    }

    /** Full cues scoped by sessionId (used by notification PendingIntent to reject stale actions). */
    suspend fun requestFullCuesForSession(sessionId: SessionId) {
        dispatch(SessionEvent.FullCuesRequested(sessionId))
    }

    suspend fun enableGhostCue() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.EnableGhostCueRequested(currentId))
    }

    suspend fun switchGymToTempoOnly() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.SwitchToTempoOnlyRequested(currentId))
    }

    suspend fun resume() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.ResumeRequested(currentId, monotonicClock.nowNs()))
    }

    suspend fun finish() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.FinishRequested(currentId, monotonicClock.nowNs()))
    }

    /** Finish scoped by sessionId (used by notification PendingIntents to reject stale actions). */
    suspend fun finishForSession(sessionId: SessionId) {
        dispatch(SessionEvent.FinishRequested(sessionId, monotonicClock.nowNs()))
    }

    suspend fun retrySave() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.RetrySaveRequested(currentId))
    }

    suspend fun confirmDiscard() {
        val currentId = _state.value.sessionId ?: return
        dispatch(SessionEvent.DiscardConfirmed(currentId))
    }

    suspend fun markSummaryOpened(sessionId: SessionId) {
        dispatch(SessionEvent.SummaryOpened(sessionId))
    }

    suspend fun dismissAttention() {
        dispatch(SessionEvent.DismissAttention)
    }

    /** Direct event entry point for deterministic tests and stale-session verification. */
    suspend fun dispatch(event: SessionEvent) {
        val pendingEffects = ArrayDeque<SessionEffect>()
        reducerMutex.withLock {
            val result = reducer.reduce(_state.value, event)
            _state.value = result.state
            pendingEffects.addAll(result.effects)
        }
        executeEffects(pendingEffects)
    }

    suspend fun loadSummary(sessionId: SessionId): SessionSummary? =
        withContext(ioDispatcher) { sessionStore.findById(sessionId) }

    private suspend fun executeEffects(effects: ArrayDeque<SessionEffect>) {
        while (effects.isNotEmpty()) {
            when (val effect = effects.removeFirst()) {
                is SessionEffect.ValidateStart -> {
                    val failure = prerequisiteValidator(effect.draft)
                    val followUp = if (failure != null) {
                        SessionEvent.PrepareFailed(effect.sessionId, failure)
                    } else {
                        SessionEvent.PrepareSucceeded(
                            sessionId = effect.sessionId,
                            atMonotonicNs = monotonicClock.nowNs(),
                            atWallEpochMs = wallClock.nowEpochMs(),
                        )
                    }
                    reduceAndAppend(followUp, effects)
                }

                is SessionEffect.CreateActiveRecord -> {
                    withContext(ioDispatcher) {
                        runCatching { sessionStore.createActive(effect.record) }
                    }
                }

                is SessionEffect.CheckpointProgress -> {
                    withContext(ioDispatcher) {
                        runCatching {
                            sessionStore.checkpoint(
                                sessionId = effect.sessionId,
                                activeDurationMs = effect.activeDurationMs,
                                totalStepsDetected = effect.totalStepsDetected,
                                completedWindows = effect.completedWindows,
                                completedTimerIntervals = effect.completedTimerIntervals,
                            )
                        }
                    }
                }

                is SessionEffect.DeleteActiveRecord -> {
                    withContext(ioDispatcher) {
                        runCatching { sessionStore.deleteActive(effect.sessionId) }
                    }
                }

                is SessionEffect.StartInput -> {
                    stopActiveInput()
                    val source = stepInputFactory(effect.sourceType)
                    activeInputSource = source
                    val sessionId = effect.sessionId
                    source.start { inputEvent ->
                        scope.launch {
                            // Ignore late callbacks from a stopped or replaced input source.
                            if (activeInputSource !== source) return@launch
                            val current = _state.value
                            if (current.sessionId != sessionId) return@launch
                            val activeGeneration = current.generation
                            when (inputEvent) {
                                is StepInputEvent.StepDetected ->
                                    dispatch(SessionEvent.StepReceived(sessionId, activeGeneration, inputEvent.step))

                                is StepInputEvent.SignalLost ->
                                    dispatch(
                                        SessionEvent.SignalLost(
                                            sessionId = sessionId,
                                            generation = activeGeneration,
                                            atMonotonicNs = inputEvent.tNs,
                                            reason = inputEvent.reason,
                                        ),
                                    )
                            }
                        }
                    }
                }

                is SessionEffect.StopInput -> {
                    stopActiveInput()
                }

                is SessionEffect.EnqueueCue -> {
                    cueOutput.enqueue(effect.cue, effect.channel)
                }

                is SessionEffect.CancelOutput -> {
                    cueOutput.cancelAll(effect.sessionId.value, effect.newGeneration)
                }

                is SessionEffect.CompleteFinishCleanup -> {
                    reduceAndAppend(SessionEvent.FinishCleanupCompleted(effect.sessionId), effects)
                }

                is SessionEffect.PersistSummary -> {
                    val saveResult = withContext(ioDispatcher) {
                        sessionStore.saveFinal(effect.summary)
                    }
                    val followUp = when (saveResult) {
                        is SaveResult.Committed ->
                            SessionEvent.SaveCommitted(effect.summary.sessionId, saveResult.summary)

                        is SaveResult.Failed ->
                            SessionEvent.SaveFailed(effect.summary.sessionId, saveResult.reason)
                    }
                    reduceAndAppend(followUp, effects)
                }

                is SessionEffect.NavigateToActive -> {
                    _navigation.tryEmit(NavigationCommand.OpenActive(effect.sessionId))
                }

                is SessionEffect.NavigateToPaused -> {
                    _navigation.tryEmit(NavigationCommand.OpenPaused(effect.sessionId))
                }

                is SessionEffect.NavigateToSummary -> {
                    _navigation.tryEmit(NavigationCommand.OpenSummary(effect.sessionId))
                }

                SessionEffect.NavigateToHome -> {
                    _navigation.tryEmit(NavigationCommand.ReturnHome)
                }
            }
        }
    }

    private suspend fun reduceAndAppend(
        event: SessionEvent,
        effects: ArrayDeque<SessionEffect>,
    ) {
        reducerMutex.withLock {
            val result = reducer.reduce(_state.value, event)
            _state.value = result.state
            effects.addAll(result.effects)
        }
    }

    private fun stopActiveInput() {
        activeInputSource?.stop()
        activeInputSource = null
    }
}

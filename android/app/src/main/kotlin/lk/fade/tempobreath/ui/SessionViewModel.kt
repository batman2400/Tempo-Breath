package lk.fade.tempobreath.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lk.fade.tempobreath.app.AppContainer
import lk.fade.tempobreath.data.UserPreferences
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.GymConfig
import lk.fade.tempobreath.engine.model.GymEffort
import lk.fade.tempobreath.engine.model.GymExercise
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.NavigationCommand
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.output.OutputReadiness
import lk.fade.tempobreath.sensors.SensorDiagnosticsSnapshot
import lk.fade.tempobreath.session.DemoUiState
import lk.fade.tempobreath.share.ShareCardPayload
import lk.fade.tempobreath.share.ShareRenderResult

/** Immutable UI state for S10 Share preview. */
sealed interface SharePreviewUiState {
    data object Idle : SharePreviewUiState
    data object Loading : SharePreviewUiState
    data class Ready(
        val sessionId: SessionId,
        val payload: ShareCardPayload,
        val contentUri: Uri,
        val bitmap: Bitmap,
    ) : SharePreviewUiState

    data class Error(
        val message: String,
        val canRetry: Boolean,
    ) : SharePreviewUiState
}

/** Immutable UI state observed by Compose screens S01-S13. */
data class SessionUiState(
    val onboardingCompleted: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val draft: SessionDraft = SessionDraft(),
    val session: SessionState = SessionState(),
    val outputReadiness: OutputReadiness = OutputReadiness(audioReady = true, hapticAvailable = true),
    val hasAccelerometer: Boolean = true,
    val loadedSummary: SessionSummary? = null,
    val summaryLoadFailed: Boolean = false,
    val localAttention: AttentionReason? = null,
) {
    val activeAttention: AttentionReason?
        get() = session.attentionReason ?: localAttention

    val canClearHistory: Boolean
        get() = !session.hasLiveOwner
}

class SessionViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val controller = container.sessionController
    private val draftState = MutableStateFlow(
        SessionDraft(
            sourceType = container.defaultSourceType,
            ghostCueEnabled = true,
        ),
    )
    // Gym setup draft is strictly ephemeral: ALWAYS defaults to UNSURE / tempo-only, NEVER persisted.
    private val _gymConfigDraft = MutableStateFlow(GymConfig())
    val gymConfigDraft: StateFlow<GymConfig> = _gymConfigDraft
    private val _timerCueChannel = MutableStateFlow(CueChannel.BOTH)
    val timerCueChannel: StateFlow<CueChannel> = _timerCueChannel
    private val loadedSummaryState = MutableStateFlow<SessionSummary?>(null)
    private val summaryLoadFailedState = MutableStateFlow(false)
    private val localAttentionState = MutableStateFlow<AttentionReason?>(null)
    private val _sharePreviewState = MutableStateFlow<SharePreviewUiState>(SharePreviewUiState.Idle)
    val sharePreviewState: StateFlow<SharePreviewUiState> = _sharePreviewState
    private var shareWasLaunchedForCurrentPreview: Boolean = false
    private val fallbackReadiness = MutableStateFlow(
        OutputReadiness(audioReady = true, hapticAvailable = true),
    )

    private var tickerJob: Job? = null
    private var draftCustomizedInSession: Boolean = false

    val navigationEvents: SharedFlow<NavigationCommand> = controller.navigation

    val sensorDiagnostics: StateFlow<SensorDiagnosticsSnapshot> =
        container.accelerometerSource.diagnostics

    val demoState: StateFlow<DemoUiState> = container.demoController.uiState

    val history: StateFlow<List<SessionSummary>> = container.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
        initialValue = emptyList(),
    )

    private val preferencesFlow: StateFlow<UserPreferences> = container.preferencesStore.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferences(onboardingCompleted = container.onboardingCompleted.value),
    )

    private val outputReadinessFlow: StateFlow<OutputReadiness> =
        container.cuePlayer?.readiness ?: fallbackReadiness

    val uiState: StateFlow<SessionUiState> = combine(
        preferencesFlow,
        draftState,
        controller.state,
        outputReadinessFlow,
        combine(loadedSummaryState, summaryLoadFailedState, localAttentionState) { s, f, a -> Triple(s, f, a) },
    ) { prefs, draft, session, readiness, (summary, summaryFailed, localAttention) ->
        SessionUiState(
            onboardingCompleted = prefs.onboardingCompleted || container.onboardingCompleted.value,
            preferences = prefs,
            draft = draft,
            session = session,
            outputReadiness = readiness,
            hasAccelerometer = container.accelerometerSource.hasAccelerometer ||
                draft.sourceType != StepSourceType.LIVE_ACCELEROMETER,
            loadedSummary = summary,
            summaryLoadFailed = summaryFailed,
            localAttention = localAttention,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
        initialValue = SessionUiState(
            onboardingCompleted = container.onboardingCompleted.value,
            preferences = preferencesFlow.value,
            draft = draftState.value,
            session = controller.state.value,
            outputReadiness = outputReadinessFlow.value,
            hasAccelerometer = container.accelerometerSource.hasAccelerometer ||
                draftState.value.sourceType != StepSourceType.LIVE_ACCELEROMETER,
        ),
    )

    init {
        if (container.autoTickEnabled) {
            observeActiveTicker()
        }
        viewModelScope.launch {
            preferencesFlow.collect { prefs ->
                if (!draftCustomizedInSession) {
                    draftState.value = SessionDraft(
                        ratio = prefs.defaultRatio,
                        cueChannel = prefs.defaultCueChannel,
                        ghostCueEnabled = prefs.defaultGhostCueEnabled,
                        sourceType = container.defaultSourceType,
                    )
                }
            }
        }
    }

    private fun observeActiveTicker() {
        viewModelScope.launch {
            controller.state.collect { state ->
                val isTiming = state.phase == LifecyclePhase.TIMING
                val isStepActive = state.phase == LifecyclePhase.FINDING || state.phase == LifecyclePhase.GUIDING
                if ((isTiming || isStepActive) && tickerJob == null) {
                    tickerJob = launch {
                        while (isActive) {
                            val currentPhase = controller.state.value.phase
                            delay(if (currentPhase == LifecyclePhase.TIMING) 20L else 250L)
                            controller.tick()
                        }
                    }
                } else if (!isTiming && !isStepActive) {
                    tickerJob?.cancel()
                    tickerJob = null
                }
            }
        }
    }

    fun completeOnboarding() {
        container.onboardingCompleted.value = true
        viewModelScope.launch {
            container.preferencesStore.setOnboardingCompleted(true)
        }
    }

    fun refreshOutputReadiness() {
        container.cuePlayer?.refreshReadiness()
    }

    fun updateRatio(ratio: BreathingRatio) {
        draftCustomizedInSession = true
        draftState.value = draftState.value.copy(ratio = ratio)
    }

    fun updateCueChannel(channel: CueChannel) {
        draftCustomizedInSession = true
        draftState.value = draftState.value.copy(cueChannel = channel)
    }

    fun updateGhostCue(enabled: Boolean) {
        draftCustomizedInSession = true
        draftState.value = draftState.value.copy(ghostCueEnabled = enabled)
    }

    // Settings (S11) persisted defaults (apply to next session)
    fun setDefaultRatio(ratio: BreathingRatio) {
        viewModelScope.launch { container.preferencesStore.setDefaultRatio(ratio) }
    }

    fun setDefaultCueChannel(channel: CueChannel) {
        viewModelScope.launch { container.preferencesStore.setDefaultCueChannel(channel) }
    }

    fun setDefaultGhostCue(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setDefaultGhostCueEnabled(enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setReducedMotion(enabled) }
    }

    fun togglePreview() {
        val player = container.cuePlayer ?: return
        if (player.readiness.value.isPreviewPlaying) {
            player.stopPreview()
        } else {
            val draft = draftState.value
            player.startPreview(draft.ratio, draft.cueChannel)
        }
    }

    fun toggleSettingsPreview() {
        val player = container.cuePlayer ?: return
        if (player.readiness.value.isPreviewPlaying) {
            player.stopPreview()
        } else {
            val prefs = preferencesFlow.value
            player.startPreview(prefs.defaultRatio, prefs.defaultCueChannel)
        }
    }

    // Gym (S05) ephemeral setup controls — NEVER persists effort or breathing consent
    fun resetGymSetup() {
        stopPreview()
        _gymConfigDraft.value = GymConfig() // Default Curl, 3s/2s, 8 intervals, Unsure, breathingOptIn=false
        _timerCueChannel.value = preferencesFlow.value.defaultCueChannel
        localAttentionState.value = null
    }

    fun updateGymExercise(exercise: GymExercise) {
        _gymConfigDraft.value = _gymConfigDraft.value.copy(exercise = exercise)
    }

    fun updateGymLowerSeconds(seconds: Int) {
        _gymConfigDraft.value = _gymConfigDraft.value.copy(lowerSeconds = seconds.coerceIn(1, 5))
    }

    fun updateGymLiftSeconds(seconds: Int) {
        _gymConfigDraft.value = _gymConfigDraft.value.copy(liftSeconds = seconds.coerceIn(1, 5))
    }

    fun updateGymIntervals(intervals: Int) {
        _gymConfigDraft.value = _gymConfigDraft.value.copy(totalIntervals = intervals.coerceIn(1, 20))
    }

    fun updateGymEffort(effort: GymEffort) {
        val allowBreath = if (effort == GymEffort.MODERATE) _gymConfigDraft.value.breathingOptIn else false
        _gymConfigDraft.value = _gymConfigDraft.value.copy(effort = effort, breathingOptIn = allowBreath)
    }

    fun updateGymBreathingOptIn(enabled: Boolean) {
        val current = _gymConfigDraft.value
        if (current.effort != GymEffort.MODERATE) return
        _gymConfigDraft.value = current.copy(breathingOptIn = enabled)
    }

    fun updateTimerCueChannel(channel: CueChannel) {
        _timerCueChannel.value = channel
    }

    fun toggleGymPreview() {
        val player = container.cuePlayer ?: return
        if (player.readiness.value.isPreviewPlaying) {
            player.stopPreview()
        } else {
            player.startGymPreview(_gymConfigDraft.value, _timerCueChannel.value)
        }
    }

    fun toggleRecoveryPreview() {
        val player = container.cuePlayer ?: return
        if (player.readiness.value.isPreviewPlaying) {
            player.stopPreview()
        } else {
            player.startRecoveryPreview(_timerCueChannel.value)
        }
    }

    fun resetRecoverySetup() {
        stopPreview()
        _timerCueChannel.value = preferencesFlow.value.defaultCueChannel
        localAttentionState.value = null
    }

    /** Starts foreground Gym timer (requires NO accelerometer and NO foreground service). */
    fun startGym() {
        if (controller.state.value.isStartDisabled) return
        stopPreview()
        refreshOutputReadiness()
        val channel = _timerCueChannel.value
        val readiness = outputReadinessFlow.value
        if ((channel == CueChannel.AUDIO || channel == CueChannel.BOTH) && !readiness.audioReady) {
            localAttentionState.value = AttentionReason.AUDIO_NOT_READY
            return
        }
        if (!readiness.isChannelSupported(channel)) {
            localAttentionState.value = AttentionReason.NO_CUE_CHANNEL
            return
        }
        localAttentionState.value = null
        val frozenGymConfig = _gymConfigDraft.value
        val draft = SessionDraft(
            mode = SessionMode.GYM,
            cueChannel = channel,
            ghostCueEnabled = false,
            sourceType = StepSourceType.LIVE_ACCELEROMETER, // Real persisted timer session (no sensor used)
            gymConfig = frozenGymConfig,
        )
        // Reset ephemeral draft immediately so effort consent never carries to the next set!
        _gymConfigDraft.value = GymConfig()
        viewModelScope.launch {
            controller.startSession(draft)
        }
    }

    /** Starts foreground 60-second Recovery timer (requires NO accelerometer; always gets a fresh SessionId). */
    fun startRecovery() {
        if (controller.state.value.isStartDisabled) return
        stopPreview()
        refreshOutputReadiness()
        val channel = _timerCueChannel.value
        val readiness = outputReadinessFlow.value
        if ((channel == CueChannel.AUDIO || channel == CueChannel.BOTH) && !readiness.audioReady) {
            localAttentionState.value = AttentionReason.AUDIO_NOT_READY
            return
        }
        if (!readiness.isChannelSupported(channel)) {
            localAttentionState.value = AttentionReason.NO_CUE_CHANNEL
            return
        }
        localAttentionState.value = null
        val draft = SessionDraft(
            mode = SessionMode.RECOVERY,
            cueChannel = channel,
            ghostCueEnabled = false,
            sourceType = StepSourceType.LIVE_ACCELEROMETER,
        )
        viewModelScope.launch {
            controller.startSession(draft)
        }
    }

    fun switchGymToTempoOnly() {
        viewModelScope.launch {
            controller.switchGymToTempoOnly()
        }
    }

    fun stopPreview() {
        container.cuePlayer?.stopPreview()
    }

    fun resetDraftOnBack() {
        stopPreview()
        draftCustomizedInSession = false
        val prefs = preferencesFlow.value
        draftState.value = SessionDraft(
            ratio = prefs.defaultRatio,
            cueChannel = prefs.defaultCueChannel,
            ghostCueEnabled = prefs.defaultGhostCueEnabled,
            sourceType = container.defaultSourceType,
        )
        localAttentionState.value = null
    }

    fun validateLocalPrerequisites(): AttentionReason? {
        val draft = draftState.value
        val readiness = outputReadinessFlow.value
        if (draft.sourceType == StepSourceType.LIVE_ACCELEROMETER &&
            !container.accelerometerSource.hasAccelerometer
        ) {
            return AttentionReason.NO_ACCELEROMETER
        }
        if ((draft.cueChannel == CueChannel.AUDIO || draft.cueChannel == CueChannel.BOTH) &&
            !readiness.audioReady
        ) {
            return AttentionReason.AUDIO_NOT_READY
        }
        if (!readiness.isChannelSupported(draft.cueChannel)) {
            return AttentionReason.NO_CUE_CHANNEL
        }
        return null
    }

    fun reportAttention(reason: AttentionReason) {
        localAttentionState.value = reason
    }

    fun startRunWalk() {
        if (controller.state.value.isStartDisabled) return
        stopPreview()
        refreshOutputReadiness()

        val failure = validateLocalPrerequisites()
        if (failure != null) {
            localAttentionState.value = failure
            return
        }

        localAttentionState.value = null
        val draft = draftState.value
        viewModelScope.launch {
            val startedId = controller.startSession(draft)
            if (startedId != null && draft.sourceType == StepSourceType.LIVE_ACCELEROMETER) {
                val startedService = container.liveServiceBridge.startLiveTracking(startedId)
                if (!startedService) {
                    controller.pause(PauseReason.USER_PAUSED)
                    controller.confirmDiscard()
                    localAttentionState.value = AttentionReason.SERVICE_START_FAILED
                }
            }
        }
    }

    fun requestMidSessionRatioChange(newRatio: BreathingRatio) {
        viewModelScope.launch { controller.requestRatioChange(newRatio) }
    }

    fun requestFullCues() {
        viewModelScope.launch { controller.requestFullCues() }
    }

    fun enableGhostCue() {
        viewModelScope.launch { controller.enableGhostCue() }
    }

    fun pause(reason: PauseReason = PauseReason.USER_PAUSED) {
        viewModelScope.launch {
            controller.pause(reason)
            container.liveServiceBridge.stopLiveTracking()
        }
    }

    fun resume() {
        refreshOutputReadiness()
        val state = controller.state.value
        val activeId = state.sessionId ?: return
        viewModelScope.launch {
            if (state.draft.mode == SessionMode.RUN_WALK &&
                state.draft.sourceType == StepSourceType.LIVE_ACCELEROMETER
            ) {
                val started = container.liveServiceBridge.startLiveTracking(activeId)
                if (!started) {
                    localAttentionState.value = AttentionReason.SERVICE_START_FAILED
                    return@launch
                }
            }
            controller.resume()
        }
    }

    fun finish() {
        viewModelScope.launch {
            controller.finish()
            container.liveServiceBridge.stopLiveTracking()
        }
    }

    fun retrySave() {
        viewModelScope.launch { controller.retrySave() }
    }

    fun confirmDiscard() {
        viewModelScope.launch {
            controller.confirmDiscard()
            container.liveServiceBridge.stopLiveTracking()
        }
    }

    fun dismissAttention() {
        localAttentionState.value = null
        viewModelScope.launch { controller.dismissAttention() }
    }

    fun reportMissingOwner() {
        localAttentionState.value = AttentionReason.MISSING_SESSION
    }

    fun loadSummary(sessionIdRaw: String) {
        viewModelScope.launch {
            val id = runCatching { SessionId(sessionIdRaw) }.getOrNull()
            if (id == null) {
                loadedSummaryState.value = null
                summaryLoadFailedState.value = true
                return@launch
            }
            val found = controller.loadSummary(id)
            loadedSummaryState.value = found
            summaryLoadFailedState.value = found == null
            if (found != null) {
                controller.markSummaryOpened(id)
            }
        }
    }

    fun clearLoadedSummary() {
        loadedSummaryState.value = null
        summaryLoadFailedState.value = false
    }

    // History deletion (S08 & S09) and Clear history (S11) — also removes cached share previews (T12)
    fun deleteSession(sessionId: SessionId) {
        viewModelScope.launch {
            container.sessionStore.deleteById(sessionId)
            withContext(container.ioDispatcher) {
                container.cardRenderer?.deletePreviewForSession(sessionId)
            }
            if (loadedSummaryState.value?.sessionId == sessionId) {
                loadedSummaryState.value = null
            }
        }
    }

    fun clearAllHistory() {
        if (controller.state.value.hasLiveOwner) return
        viewModelScope.launch {
            container.sessionStore.clearAll()
            withContext(container.ioDispatcher) {
                container.cardRenderer?.clearAllPreviews()
            }
        }
    }

    // S10 Redacted Share Preview (saved FINISHED non-demo records only)
    fun loadSharePreview(sessionIdRaw: String) {
        viewModelScope.launch {
            shareWasLaunchedForCurrentPreview = false
            _sharePreviewState.value = SharePreviewUiState.Loading
            val id = runCatching { SessionId(sessionIdRaw) }.getOrNull()
            if (id == null) {
                _sharePreviewState.value = SharePreviewUiState.Error(
                    message = "Session could not be found.",
                    canRetry = false,
                )
                return@launch
            }
            val summary = controller.loadSummary(id)
            if (summary == null ||
                summary.status != SessionStatus.FINISHED ||
                summary.mode == SessionMode.DEMO ||
                summary.isSynthetic
            ) {
                _sharePreviewState.value = SharePreviewUiState.Error(
                    message = "Only saved finished sessions can be shared.",
                    canRetry = false,
                )
                return@launch
            }
            val renderer = container.cardRenderer
            if (renderer == null) {
                _sharePreviewState.value = SharePreviewUiState.Error(
                    message = "Share preview is unavailable in this environment.",
                    canRetry = false,
                )
                return@launch
            }
            val result = withContext(container.ioDispatcher) {
                renderer.render(summary)
            }
            _sharePreviewState.value = when (result) {
                is ShareRenderResult.Ready -> SharePreviewUiState.Ready(
                    sessionId = result.sessionId,
                    payload = result.payload,
                    contentUri = result.contentUri,
                    bitmap = result.bitmap,
                )

                is ShareRenderResult.Failed -> SharePreviewUiState.Error(
                    message = result.message,
                    canRetry = true,
                )
            }
        }
    }

    fun buildShareIntent(contentUri: Uri): Intent? =
        container.cardRenderer?.buildShareIntent(contentUri)

    fun markShareLaunched() {
        shareWasLaunchedForCurrentPreview = true
    }

    fun closeSharePreview(sessionIdRaw: String) {
        val wasLaunched = shareWasLaunchedForCurrentPreview
        shareWasLaunchedForCurrentPreview = false
        _sharePreviewState.value = SharePreviewUiState.Idle
        if (!wasLaunched) {
            val id = runCatching { SessionId(sessionIdRaw) }.getOrNull() ?: return
            viewModelScope.launch(container.ioDispatcher) {
                container.cardRenderer?.deletePreviewForSession(id)
            }
        }
    }

    // Isolated Demo Simulator (S13) — never touches Room or live RunService
    fun playDemo() {
        val channel = preferencesFlow.value.defaultCueChannel
        container.demoController.playOrResume(channel)
    }

    fun pauseDemo(reason: PauseReason = PauseReason.USER_PAUSED) {
        container.demoController.pause(reason)
    }

    fun restartDemo() {
        val channel = preferencesFlow.value.defaultCueChannel
        container.demoController.restart(channel)
    }

    fun exitDemo() {
        container.demoController.exitDemo()
    }

    // Debug-only Sensor Diagnostics
    fun startSensorDiagnostics() {
        container.accelerometerSource.start { /* observed via sensorDiagnostics flow */ }
    }

    fun stopSensorDiagnostics() {
        container.accelerometerSource.stop()
    }

    fun resetSensorDiagnostics() {
        container.accelerometerSource.resetDiagnostics()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(SessionViewModel::class.java)) {
                "Unsupported ViewModel class: ${modelClass.name}"
            }
            return SessionViewModel(container) as T
        }
    }
}

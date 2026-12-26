package lk.fade.tempobreath.ui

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
import lk.fade.tempobreath.app.AppContainer
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.NavigationCommand
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.output.OutputReadiness
import lk.fade.tempobreath.sensors.SensorDiagnosticsSnapshot

/** Immutable UI state observed by Compose screens S01-S12. */
data class SessionUiState(
    val onboardingCompleted: Boolean = false,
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
}

class SessionViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val controller = container.sessionController
    private val draftState = MutableStateFlow(
        SessionDraft(
            sourceType = container.defaultSourceType,
            ghostCueEnabled = true, // Default On per ui-ux.md
        ),
    )
    private val loadedSummaryState = MutableStateFlow<SessionSummary?>(null)
    private val summaryLoadFailedState = MutableStateFlow(false)
    private val localAttentionState = MutableStateFlow<AttentionReason?>(null)
    private val fallbackReadiness = MutableStateFlow(
        OutputReadiness(audioReady = true, hapticAvailable = true),
    )

    private var tickerJob: Job? = null

    val navigationEvents: SharedFlow<NavigationCommand> = controller.navigation

    val sensorDiagnostics: StateFlow<SensorDiagnosticsSnapshot> =
        container.accelerometerSource.diagnostics

    private val outputReadinessFlow: StateFlow<OutputReadiness> =
        container.cuePlayer?.readiness ?: fallbackReadiness

    val uiState: StateFlow<SessionUiState> = combine(
        container.onboardingCompleted,
        draftState,
        controller.state,
        outputReadinessFlow,
        combine(loadedSummaryState, summaryLoadFailedState, localAttentionState) { s, f, a -> Triple(s, f, a) },
    ) { onboarded, draft, session, readiness, (summary, summaryFailed, localAttention) ->
        SessionUiState(
            onboardingCompleted = onboarded,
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
    }

    private fun observeActiveTicker() {
        viewModelScope.launch {
            controller.state.collect { state ->
                val active = state.phase == LifecyclePhase.FINDING ||
                    state.phase == LifecyclePhase.GUIDING ||
                    state.phase == LifecyclePhase.TIMING
                if (active && tickerJob == null) {
                    tickerJob = launch {
                        // Throttle display-only updates to 4 Hz per architecture.md
                        while (isActive) {
                            delay(250L)
                            controller.tick()
                        }
                    }
                } else if (!active) {
                    tickerJob?.cancel()
                    tickerJob = null
                }
            }
        }
    }

    fun completeOnboarding() {
        container.onboardingCompleted.value = true
    }

    fun refreshOutputReadiness() {
        container.cuePlayer?.refreshReadiness()
    }

    fun updateRatio(ratio: BreathingRatio) {
        draftState.value = draftState.value.copy(ratio = ratio)
    }

    fun updateCueChannel(channel: CueChannel) {
        draftState.value = draftState.value.copy(cueChannel = channel)
    }

    fun updateGhostCue(enabled: Boolean) {
        // Phase 3 baseline keeps Ghost Cue fading off; preserved for Phase 4 wiring.
        draftState.value = draftState.value.copy(ghostCueEnabled = enabled)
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

    fun stopPreview() {
        container.cuePlayer?.stopPreview()
    }

    fun resetDraftOnBack() {
        stopPreview()
        draftState.value = SessionDraft(
            sourceType = container.defaultSourceType,
            ghostCueEnabled = true,
        )
        localAttentionState.value = null
    }

    /**
     * Validates non-permission prerequisites before starting a live or synthetic session.
     * Returns an [AttentionReason] if blocked, or null when ready to launch.
     */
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

    /** Starts Run/Walk after permission and prerequisite checks have passed. */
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
        viewModelScope.launch {
            controller.requestRatioChange(newRatio)
        }
    }

    fun requestFullCues() {
        viewModelScope.launch {
            controller.requestFullCues()
        }
    }

    fun enableGhostCue() {
        viewModelScope.launch {
            controller.enableGhostCue()
        }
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
            if (state.draft.sourceType == StepSourceType.LIVE_ACCELEROMETER) {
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
        viewModelScope.launch {
            controller.retrySave()
        }
    }

    fun confirmDiscard() {
        viewModelScope.launch {
            controller.confirmDiscard()
            container.liveServiceBridge.stopLiveTracking()
        }
    }

    fun dismissAttention() {
        localAttentionState.value = null
        viewModelScope.launch {
            controller.dismissAttention()
        }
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

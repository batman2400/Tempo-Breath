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
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.NavigationCommand
import lk.fade.tempobreath.engine.session.SessionState

/** Immutable UI state observed by Compose screens S01-S12. */
data class SessionUiState(
    val onboardingCompleted: Boolean = false,
    val draft: SessionDraft = SessionDraft(),
    val session: SessionState = SessionState(),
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
    private val draftState = MutableStateFlow(SessionDraft())
    private val loadedSummaryState = MutableStateFlow<SessionSummary?>(null)
    private val summaryLoadFailedState = MutableStateFlow(false)
    private val localAttentionState = MutableStateFlow<AttentionReason?>(null)

    private var tickerJob: Job? = null

    val navigationEvents: SharedFlow<NavigationCommand> = controller.navigation

    val uiState: StateFlow<SessionUiState> = combine(
        container.onboardingCompleted,
        draftState,
        controller.state,
        loadedSummaryState,
        combine(summaryLoadFailedState, localAttentionState) { failed, local -> failed to local },
    ) { onboarded, draft, session, summary, (summaryFailed, localAttention) ->
        SessionUiState(
            onboardingCompleted = onboarded,
            draft = draft,
            session = session,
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

    fun updateRatio(ratio: BreathingRatio) {
        draftState.value = draftState.value.copy(ratio = ratio)
    }

    fun updateCueChannel(channel: CueChannel) {
        draftState.value = draftState.value.copy(cueChannel = channel)
    }

    fun updateGhostCue(enabled: Boolean) {
        draftState.value = draftState.value.copy(ghostCueEnabled = enabled)
    }

    fun resetDraftOnBack() {
        draftState.value = SessionDraft()
        localAttentionState.value = null
    }

    fun startRunWalk() {
        if (controller.state.value.isStartDisabled) return
        localAttentionState.value = null
        viewModelScope.launch {
            controller.startSession(draftState.value)
        }
    }

    fun pause(reason: PauseReason = PauseReason.USER_PAUSED) {
        viewModelScope.launch {
            controller.pause(reason)
        }
    }

    fun resume() {
        viewModelScope.launch {
            controller.resume()
        }
    }

    fun finish() {
        viewModelScope.launch {
            controller.finish()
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

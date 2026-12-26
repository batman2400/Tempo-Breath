package lk.fade.tempobreath.session

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import lk.fade.tempobreath.engine.cues.GhostDensity
import lk.fade.tempobreath.engine.input.DemoScript
import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.CueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.DiscardSessionStore
import lk.fade.tempobreath.engine.time.MonotonicClock
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.WallClock

enum class DemoStagePhase {
    READY,
    PLAYING,
    PAUSED,
    FINISHED,
}

data class DemoUiState(
    val stagePhase: DemoStagePhase = DemoStagePhase.READY,
    val elapsedMs: Long = 0L,
    val totalDurationMs: Long = DemoScript.TOTAL_DURATION_MS,
    val stageLabel: String = "Ready · 70-second 3:2 demo with Ghost Cue",
    val cadenceSpm: Int? = null,
    val cuePhase: Phase? = null,
    val stepInPhase: Int? = null,
    val totalStepsInPhase: Int? = null,
    val isQuietCycle: Boolean = false,
    val ghostDensity: GhostDensity = GhostDensity.FULL,
    val signalLost: Boolean = false,
    val generation: Long = 0L,
)

/**
 * Strictly isolated foreground-only stage simulator (S13).
 *
 * Uses the actual [SessionController] + [lk.fade.tempobreath.engine.cues.PhaseTracker] +
 * [lk.fade.tempobreath.engine.cues.GhostGate] with [DemoScript] and [DiscardSessionStore].
 * Never touches Room, RunService, live AccelerometerSource, or motion permissions.
 */
class DemoController(
    private val config: EngineConfig,
    private val monotonicClock: MonotonicClock,
    private val wallClock: WallClock,
    private val cueOutput: CueOutput,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val idGen = SequentialSessionIdGenerator("demo-")
    private var currentEmitSink: ((StepInputEvent) -> Unit)? = null
    private var playbackJob: Job? = null

    private val demoSource = object : StepInputSource {
        override val sourceType: StepSourceType = StepSourceType.DEMO
        override fun start(onEvent: (StepInputEvent) -> Unit) {
            currentEmitSink = onEvent
        }

        override fun stop() {
            currentEmitSink = null
        }
    }

    // Dedicated engine controller wired ONLY to DiscardSessionStore (zero persistent trace)
    private val engineController = SessionController(
        config = config,
        monotonicClock = monotonicClock,
        wallClock = wallClock,
        idGenerator = idGen,
        cueOutput = cueOutput,
        sessionStore = DiscardSessionStore(),
        stepInputFactory = { demoSource },
        eventDispatcher = dispatcher,
        ioDispatcher = dispatcher,
    )

    private var timeline: List<DemoScript.DemoEvent> = emptyList()
    private var nextEventIndex: Int = 0
    private var demoElapsedMs: Long = 0L

    private val _uiState = MutableStateFlow(DemoUiState())
    val uiState: StateFlow<DemoUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            engineController.state.collect { state ->
                val current = _uiState.value
                _uiState.value = current.copy(
                    cadenceSpm = state.currentCadenceSpm,
                    cuePhase = state.currentCuePhase,
                    stepInPhase = state.stepInPhase,
                    totalStepsInPhase = state.totalStepsInPhase,
                    isQuietCycle = state.isQuietCycle,
                    ghostDensity = state.ghostDensity,
                    signalLost = state.phase == LifecyclePhase.FINDING && state.lastSignalLossReason != null,
                    generation = state.generation,
                )
            }
        }
    }

    fun playOrResume(channel: CueChannel = CueChannel.BOTH) {
        when (_uiState.value.stagePhase) {
            DemoStagePhase.PLAYING -> return
            DemoStagePhase.PAUSED -> resumeFromPause()
            DemoStagePhase.READY, DemoStagePhase.FINISHED -> startFresh(channel)
        }
    }

    fun pause(reason: PauseReason = PauseReason.USER_PAUSED) {
        if (_uiState.value.stagePhase != DemoStagePhase.PLAYING) return
        playbackJob?.cancel()
        playbackJob = null
        scope.launch {
            engineController.pause(reason)
            _uiState.value = _uiState.value.copy(
                stagePhase = DemoStagePhase.PAUSED,
                stageLabel = "Paused · ${DemoScript.stageLabelAt(demoElapsedMs)}",
            )
        }
    }

    fun restart(channel: CueChannel = CueChannel.BOTH) {
        startFresh(channel)
    }

    fun exitDemo() {
        playbackJob?.cancel()
        playbackJob = null
        scope.launch {
            val phase = engineController.state.value.phase
            if (phase != LifecyclePhase.IDLE) {
                if (phase == LifecyclePhase.PAUSED) {
                    engineController.confirmDiscard()
                } else {
                    engineController.finish()
                }
            }
            demoElapsedMs = 0L
            nextEventIndex = 0
            timeline = emptyList()
            _uiState.value = DemoUiState()
        }
    }

    private fun startFresh(channel: CueChannel) {
        playbackJob?.cancel()
        playbackJob = null
        scope.launch {
            // Invalidate any previous demo session/generation cleanly before starting fresh
            val currentPhase = engineController.state.value.phase
            if (currentPhase == LifecyclePhase.PAUSED) {
                engineController.confirmDiscard()
            } else if (currentPhase != LifecyclePhase.IDLE) {
                engineController.finish()
            }

            demoElapsedMs = 0L
            nextEventIndex = 0
            val baseNs = monotonicClock.nowNs()
            timeline = DemoScript.buildTimeline(baseMonotonicNs = baseNs)

            val draft = SessionDraft(
                mode = SessionMode.DEMO,
                ratio = BreathingRatio.THREE_TWO,
                cueChannel = channel,
                ghostCueEnabled = true,
                sourceType = StepSourceType.DEMO,
            )
            engineController.startSession(draft)

            _uiState.value = _uiState.value.copy(
                stagePhase = DemoStagePhase.PLAYING,
                elapsedMs = 0L,
                stageLabel = DemoScript.stageLabelAt(0L),
            )
            launchPlaybackLoop()
        }
    }

    private fun resumeFromPause() {
        scope.launch {
            // Rebase remaining script timestamps from current monotonic clock so resumed demo cues align
            val nowNs = monotonicClock.nowNs()
            val newBaseNs = nowNs - demoElapsedMs * 1_000_000L
            timeline = DemoScript.buildTimeline(baseMonotonicNs = newBaseNs)
            nextEventIndex = timeline.indexOfFirst { it.offsetMs >= demoElapsedMs }.let { idx ->
                if (idx == -1) timeline.size else idx
            }

            engineController.resume()
            _uiState.value = _uiState.value.copy(
                stagePhase = DemoStagePhase.PLAYING,
                stageLabel = DemoScript.stageLabelAt(demoElapsedMs),
            )
            launchPlaybackLoop()
        }
    }

    private fun launchPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            var lastTickNs = monotonicClock.nowNs()
            while (isActive) {
                delay(50L)
                val nowNs = monotonicClock.nowNs()
                val deltaMs = ((nowNs - lastTickNs).coerceAtLeast(0L)) / 1_000_000L
                lastTickNs = nowNs
                demoElapsedMs = (demoElapsedMs + deltaMs).coerceAtMost(DemoScript.TOTAL_DURATION_MS)

                while (nextEventIndex < timeline.size && timeline[nextEventIndex].offsetMs <= demoElapsedMs) {
                    val event = timeline[nextEventIndex]
                    nextEventIndex += 1
                    currentEmitSink?.invoke(event.inputEvent)
                }

                _uiState.value = _uiState.value.copy(
                    elapsedMs = demoElapsedMs,
                    stageLabel = DemoScript.stageLabelAt(demoElapsedMs),
                )

                if (demoElapsedMs >= DemoScript.TOTAL_DURATION_MS) {
                    engineController.finish()
                    _uiState.value = _uiState.value.copy(
                        stagePhase = DemoStagePhase.FINISHED,
                        elapsedMs = DemoScript.TOTAL_DURATION_MS,
                        stageLabel = DemoScript.stageLabelAt(DemoScript.TOTAL_DURATION_MS),
                    )
                    break
                }
            }
        }
    }
}

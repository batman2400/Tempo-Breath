package lk.fade.tempobreath.app

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.CueOutput
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.storage.SessionStore
import lk.fade.tempobreath.engine.time.MonotonicClock
import lk.fade.tempobreath.engine.time.SessionIdGenerator
import lk.fade.tempobreath.engine.time.UuidSessionIdGenerator
import lk.fade.tempobreath.engine.time.WallClock
import lk.fade.tempobreath.output.CuePlayer
import lk.fade.tempobreath.sensors.AccelerometerSource
import lk.fade.tempobreath.session.AndroidRunServiceBridge
import lk.fade.tempobreath.session.LiveRunServiceBridge
import lk.fade.tempobreath.session.NoOpRunServiceBridge
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single application-scoped dependency container per architecture.md.
 * Activity recreation and rotation reattach to the single [sessionController] instance.
 */
class AppContainer(
    appContext: Context? = null,
    val config: EngineConfig = EngineConfig(),
    val monotonicClock: MonotonicClock = AndroidMonotonicClock(),
    val wallClock: WallClock = AndroidWallClock(),
    val idGenerator: SessionIdGenerator = UuidSessionIdGenerator(),
    cueOutputOverride: CueOutput? = null,
    val fakeSessionStore: InMemorySessionStore = InMemorySessionStore(),
    val sessionStore: SessionStore = fakeSessionStore,
    val accelerometerSource: AccelerometerSource = AccelerometerSource(
        context = appContext,
        monotonicClock = monotonicClock,
        config = config,
    ),
    val liveServiceBridge: LiveRunServiceBridge = if (appContext != null) {
        AndroidRunServiceBridge(appContext)
    } else {
        NoOpRunServiceBridge
    },
    val defaultSourceType: StepSourceType = if (appContext != null) {
        StepSourceType.LIVE_ACCELEROMETER
    } else {
        StepSourceType.SYNTHETIC_TEST
    },
    val stepInputFactory: (StepSourceType) -> StepInputSource = { sourceType ->
        when (sourceType) {
            StepSourceType.LIVE_ACCELEROMETER -> accelerometerSource
            else -> SyntheticPacedStepSource(monotonicClock = monotonicClock, cadenceSpm = 150)
        }
    },
    val prerequisiteValidator: (SessionDraft) -> AttentionReason? = { null },
    val eventDispatcher: CoroutineDispatcher = Dispatchers.Default,
    val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    val autoTickEnabled: Boolean = true,
    initialOnboardingCompleted: Boolean = false,
) {
    private val appScope = CoroutineScope(SupervisorJob() + eventDispatcher)

    val onboardingCompleted = MutableStateFlow(initialOnboardingCompleted)

    val cuePlayer: CuePlayer? = if (appContext != null && cueOutputOverride == null) {
        CuePlayer(
            context = appContext,
            monotonicClock = monotonicClock,
            config = config,
            dispatcher = eventDispatcher,
            onAudioFocusLost = {
                appScope.launch {
                    sessionController.pause(PauseReason.AUDIO_FOCUS_LOST)
                }
            },
        )
    } else {
        null
    }

    val cueOutput: CueOutput = cueOutputOverride ?: cuePlayer ?: RecordingCueOutput()

    val sessionController: SessionController = SessionController(
        config = config,
        monotonicClock = monotonicClock,
        wallClock = wallClock,
        idGenerator = idGenerator,
        cueOutput = cueOutput,
        sessionStore = sessionStore,
        stepInputFactory = stepInputFactory,
        prerequisiteValidator = prerequisiteValidator,
        eventDispatcher = eventDispatcher,
        ioDispatcher = ioDispatcher,
    ).also {
        controllerCreations.incrementAndGet()
    }

    val controllerCreationCount: Int
        get() = controllerCreations.get()

    companion object {
        private val controllerCreations = AtomicInteger(0)

        fun resetCreationCountForTest() {
            controllerCreations.set(0)
        }
    }
}

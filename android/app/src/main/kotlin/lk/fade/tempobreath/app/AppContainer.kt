package lk.fade.tempobreath.app

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.storage.SessionStore
import lk.fade.tempobreath.engine.time.MonotonicClock
import lk.fade.tempobreath.engine.time.SessionIdGenerator
import lk.fade.tempobreath.engine.time.UuidSessionIdGenerator
import lk.fade.tempobreath.engine.time.WallClock
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single application-scoped dependency container per architecture.md.
 * Activity recreation and rotation reattach to the single [sessionController] instance.
 */
class AppContainer(
    val config: EngineConfig = EngineConfig(),
    val monotonicClock: MonotonicClock = AndroidMonotonicClock(),
    val wallClock: WallClock = AndroidWallClock(),
    val idGenerator: SessionIdGenerator = UuidSessionIdGenerator(),
    val cueOutput: RecordingCueOutput = RecordingCueOutput(),
    val fakeSessionStore: InMemorySessionStore = InMemorySessionStore(),
    val sessionStore: SessionStore = fakeSessionStore,
    val stepInputFactory: (StepSourceType) -> StepInputSource = {
        SyntheticPacedStepSource(monotonicClock = monotonicClock, cadenceSpm = 150)
    },
    val prerequisiteValidator: (SessionDraft) -> AttentionReason? = { null },
    val eventDispatcher: CoroutineDispatcher = Dispatchers.Default,
    val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    val autoTickEnabled: Boolean = true,
    initialOnboardingCompleted: Boolean = false,
) {
    val onboardingCompleted = MutableStateFlow(initialOnboardingCompleted)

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

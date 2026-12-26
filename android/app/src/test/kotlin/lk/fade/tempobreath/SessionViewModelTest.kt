package lk.fade.tempobreath

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import lk.fade.tempobreath.app.AppContainer
import lk.fade.tempobreath.engine.input.StepRecordingPlayer
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import lk.fade.tempobreath.ui.SessionViewModel
import lk.fade.tempobreath.ui.screens.formatDurationMmSs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        AppContainer.resetCreationCountForTest()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun formatDurationFormatsZeroPaddedMinutesAndSeconds() {
        assertEquals("00:00", formatDurationMmSs(0L))
        assertEquals("00:19", formatDurationMmSs(19_000L))
        assertEquals("00:40", formatDurationMmSs(40_000L))
        assertEquals("08:20", formatDurationMmSs(500_000L))
    }

    @Test
    fun multipleViewModelsShareSingleApplicationSessionController() = runTest(testDispatcher) {
        val clock = VirtualClock()
        val fakeStore = InMemorySessionStore()
        val container = AppContainer(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("vm-"),
            cueOutputOverride = RecordingCueOutput(),
            fakeSessionStore = fakeStore,
            stepInputFactory = { StepRecordingPlayer(emptyList(), StepSourceType.SYNTHETIC_TEST) },
            eventDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            autoTickEnabled = false,
            initialOnboardingCompleted = false,
        )

        val vm1 = SessionViewModel(container)
        val vm2 = SessionViewModel(container)

        assertEquals(1, container.controllerCreationCount)
        assertFalse(vm1.uiState.value.onboardingCompleted)

        vm1.completeOnboarding()
        vm1.updateRatio(BreathingRatio.TWO_THREE)
        vm1.updateCueChannel(CueChannel.HAPTIC)
        vm1.startRunWalk()
        advanceUntilIdle()

        // Both ViewModels observe the exact same active session in the single controller
        assertEquals(LifecyclePhase.FINDING, container.sessionController.state.value.phase)
        assertTrue(container.onboardingCompleted.value)
        assertEquals(1, container.controllerCreationCount)

        clock.advanceBySeconds(10)
        vm2.finish()
        vm2.finish()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.SAVED, container.sessionController.state.value.phase)
        assertEquals(1, fakeStore.listAll().size)
        assertEquals(10_000L, fakeStore.listAll().single().activeDurationMs)
    }
}

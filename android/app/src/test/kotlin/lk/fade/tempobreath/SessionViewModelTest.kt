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
import lk.fade.tempobreath.engine.model.GymEffort
import lk.fade.tempobreath.engine.model.SessionMode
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

    @Test
    fun gymConsentNeverCarriesOverAndTimersWorkWithoutAccelerometerAndCreateSeparateRecoveryRecord() =
        runTest(testDispatcher) {
            val clock = VirtualClock(0L)
            val fakeStore = InMemorySessionStore()
            // appContext = null => hasAccelerometer = false (sensorless device configuration!)
            val container = AppContainer(
                appContext = null,
                monotonicClock = clock,
                wallClock = clock,
                idGenerator = SequentialSessionIdGenerator("timer-"),
                cueOutputOverride = RecordingCueOutput(),
                fakeSessionStore = fakeStore,
                stepInputFactory = { error("Timers must never open step input") },
                eventDispatcher = testDispatcher,
                ioDispatcher = testDispatcher,
                autoTickEnabled = false,
                initialOnboardingCompleted = true,
            )
            assertFalse(container.accelerometerSource.hasAccelerometer)

            val vm = SessionViewModel(container)
            // Default Gym draft must be Unsure & breathing disabled
            assertEquals(GymEffort.UNSURE, vm.gymConfigDraft.value.effort)
            assertFalse(vm.gymConfigDraft.value.breathingEnabled)

            // Opt into Moderate + breathing for set 1
            vm.updateGymEffort(GymEffort.MODERATE)
            vm.updateGymBreathingOptIn(true)
            assertTrue(vm.gymConfigDraft.value.breathingEnabled)

            vm.startGym()
            advanceUntilIdle()
            assertEquals(LifecyclePhase.TIMING, container.sessionController.state.value.phase)
            // Consent MUST immediately reset back to Unsure / Tempo only for the next set!
            assertEquals(GymEffort.UNSURE, vm.gymConfigDraft.value.effort)
            assertFalse(vm.gymConfigDraft.value.breathingEnabled)

            // Finish Gym set 1 early after 12 s
            for (s in 1..12) {
                clock.advanceBySeconds(1)
                container.sessionController.tick()
                advanceUntilIdle()
            }
            vm.finish()
            advanceUntilIdle()
            val gymId = container.sessionController.state.value.savedSessionId!!
            vm.loadSummary(gymId.value)
            advanceUntilIdle()

            // Start Recovery from the finished Gym summary -> must create a separate SessionId!
            vm.startRecovery()
            advanceUntilIdle()
            assertEquals(LifecyclePhase.TIMING, container.sessionController.state.value.phase)
            val recId = container.sessionController.state.value.sessionId!!
            assertTrue(recId != gymId)

            for (s in 1..10) {
                clock.advanceBySeconds(1)
                container.sessionController.tick()
                advanceUntilIdle()
            }
            vm.finish()
            advanceUntilIdle()

            val all = fakeStore.listAll()
            assertEquals(2, all.size)
            val gymRec = all.first { it.mode == SessionMode.GYM }
            val recRec = all.first { it.mode == SessionMode.RECOVERY }
            assertEquals(2, gymRec.completedTimerIntervals) // 12s / 5s = 2 full intervals
            assertEquals(1, recRec.completedTimerIntervals) // 10s / 10s = 1 full cycle
            assertEquals(null, gymRec.counts)
            assertEquals(null, recRec.counts)
        }
}

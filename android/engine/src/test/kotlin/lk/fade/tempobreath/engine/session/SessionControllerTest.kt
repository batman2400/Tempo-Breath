package lk.fade.tempobreath.engine.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import lk.fade.tempobreath.engine.input.DeterministicStepFixture
import lk.fade.tempobreath.engine.input.StepRecordingPlayer
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionControllerTest {

    @Test
    fun phase1AcceptanceWalk_150spmPauseAt19sResume21sFinishTwiceAndStaleEvent() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(initialMonotonicNs = 0L, initialWallEpochMs = 1_700_000_000_000L)
        val idGen = SequentialSessionIdGenerator(prefix = "walk-")
        val cueOutput = RecordingCueOutput()
        val fakeStore = InMemorySessionStore()

        val (firstSegment, secondSegment) = DeterministicStepFixture.phase1WalkSegments(
            firstSegmentStartNs = 0L,
            resumeStartNs = 64_000_000_000L, // 19s active + 45s paused
            cadenceSpm = 150,
        )
        val players = ArrayDeque(
            listOf(
                StepRecordingPlayer(firstSegment, StepSourceType.SYNTHETIC_TEST),
                StepRecordingPlayer(secondSegment, StepSourceType.SYNTHETIC_TEST),
            ),
        )
        var currentPlayer: StepRecordingPlayer? = null

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = idGen,
            cueOutput = cueOutput,
            sessionStore = fakeStore,
            stepInputFactory = {
                players.removeFirst().also { currentPlayer = it }
            },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        val navLog = mutableListOf<NavigationCommand>()
        val navJob = launch(dispatcher) {
            controller.navigation.collect { navLog += it }
        }
        advanceUntilIdle()

        val draft = SessionDraft(
            mode = SessionMode.RUN_WALK,
            ratio = BreathingRatio.THREE_TWO,
            cueChannel = CueChannel.BOTH,
            ghostCueEnabled = true,
            sourceType = StepSourceType.SYNTHETIC_TEST,
        )

        // 1. Start session
        val sessionId = controller.startSession(draft)
        assertNotNull(sessionId)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)

        // 2. Advance 19 active seconds while feeding 150 spm steps
        clock.advanceBySeconds(19)
        currentPlayer!!.emitUpTo(clock.nowNs())
        controller.tick()
        advanceUntilIdle()
        assertEquals(LifecyclePhase.GUIDING, controller.state.value.phase)
        assertEquals(150, controller.state.value.currentCadenceSpm)
        assertEquals(19_000L, controller.state.value.activeDurationMs)
        assertTrue("Expected at least one queued cue before pause", cueOutput.pendingCues.isNotEmpty())

        // 3. Pause at 19 active seconds -> cancels queued cues immediately
        controller.pause(PauseReason.USER_PAUSED)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.PAUSED, controller.state.value.phase)
        assertEquals(19_000L, controller.state.value.activeDurationMs)
        assertTrue("No queued cue may survive Pause cancellation", cueOutput.pendingCues.isEmpty())

        // 4. Advance monotonic clock 45 seconds AND shift wall clock by +2 hours while paused
        clock.advanceBySeconds(45)
        clock.shiftWallClockMs(2 * 60 * 60 * 1_000L)
        controller.tick()
        advanceUntilIdle()
        assertEquals(19_000L, controller.state.value.activeDurationMs)

        // 5. Inject a stale event from an earlier session ID -> must be ignored
        controller.dispatch(
            SessionEvent.StepReceived(
                sessionId = SessionId("earlier-session-0"),
                generation = controller.state.value.generation,
                step = Step(index = 99L, tNs = clock.nowNs(), periodNs = 400_000_000L, locked = true),
            ),
        )
        advanceUntilIdle()
        assertEquals(LifecyclePhase.PAUSED, controller.state.value.phase)
        assertEquals(19_000L, controller.state.value.activeDurationMs)

        // 6. Resume and walk for 21 active seconds
        controller.resume()
        advanceUntilIdle()
        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)

        clock.advanceBySeconds(21)
        currentPlayer!!.emitUpTo(clock.nowNs())
        controller.tick()
        advanceUntilIdle()
        assertEquals(LifecyclePhase.GUIDING, controller.state.value.phase)
        assertEquals(40_000L, controller.state.value.activeDurationMs)
        assertTrue("Expected queued cue before finish", cueOutput.pendingCues.isNotEmpty())

        // 7. Tap Finish twice -> second tap is harmless, zero queued cues survive, exactly 1 summary at 40s
        controller.finish()
        controller.finish()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.SAVED, controller.state.value.phase)
        assertEquals(40_000L, controller.state.value.activeDurationMs)
        assertTrue("No queued cue may survive Finish cancellation", cueOutput.pendingCues.isEmpty())

        val stored = fakeStore.listAll()
        assertEquals(1, stored.size)
        assertEquals(1, fakeStore.saveAttemptCount)
        assertEquals(sessionId, stored.single().sessionId)
        assertEquals(40_000L, stored.single().activeDurationMs)
        assertTrue(stored.single().isSynthetic)

        // Verify navigation order
        assertEquals(
            listOf(
                NavigationCommand.OpenActive(sessionId!!),
                NavigationCommand.OpenPaused(sessionId),
                NavigationCommand.OpenActive(sessionId),
                NavigationCommand.OpenSummary(sessionId),
            ),
            navLog,
        )

        // Mark summary opened returns reducer to IDLE
        controller.markSummaryOpened(sessionId)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.IDLE, controller.state.value.phase)

        navJob.cancel()
    }

    @Test
    fun saveFailureSupportsIdempotentRetryWithSameSessionIdAndConfirmedDiscard() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock()
        val idGen = SequentialSessionIdGenerator(prefix = "retry-")
        val cueOutput = RecordingCueOutput()
        val fakeStore = InMemorySessionStore().apply { failNextSavesRemaining = 1 }

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = idGen,
            cueOutput = cueOutput,
            sessionStore = fakeStore,
            stepInputFactory = { StepRecordingPlayer(emptyList(), StepSourceType.SYNTHETIC_TEST) },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        val sessionId = controller.startSession(SessionDraft())!!
        advanceUntilIdle()
        clock.advanceBySeconds(12)
        controller.finish()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.SAVE_FAILED, controller.state.value.phase)
        assertEquals(AttentionReason.SAVE_FAILED, controller.state.value.attentionReason)
        assertEquals(0, fakeStore.listAll().size)

        // DismissAttention must NOT clear unresolved SAVE_FAILED panel
        controller.dismissAttention()
        advanceUntilIdle()
        assertEquals(AttentionReason.SAVE_FAILED, controller.state.value.attentionReason)

        // Retry with same ID commits exactly once
        controller.retrySave()
        advanceUntilIdle()
        assertEquals(LifecyclePhase.SAVED, controller.state.value.phase)
        assertEquals(1, fakeStore.listAll().size)
        assertEquals(sessionId, fakeStore.listAll().single().sessionId)
        assertEquals(12_000L, fakeStore.listAll().single().activeDurationMs)
    }

    @Test
    fun confirmedDiscardFromPausedLeavesStoreEmptyAndCancelsOutput() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock()
        val cueOutput = RecordingCueOutput()
        val fakeStore = InMemorySessionStore()

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("disc-"),
            cueOutput = cueOutput,
            sessionStore = fakeStore,
            stepInputFactory = { StepRecordingPlayer(emptyList(), StepSourceType.SYNTHETIC_TEST) },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        controller.startSession(SessionDraft())
        advanceUntilIdle()
        clock.advanceBySeconds(8)
        controller.pause(PauseReason.USER_PAUSED)
        advanceUntilIdle()
        controller.confirmDiscard()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.IDLE, controller.state.value.phase)
        assertTrue(fakeStore.listAll().isEmpty())
        assertTrue(cueOutput.pendingCues.isEmpty())
    }
}

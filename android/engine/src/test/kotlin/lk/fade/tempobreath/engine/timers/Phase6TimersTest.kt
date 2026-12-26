package lk.fade.tempobreath.engine.timers

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.GymConfig
import lk.fade.tempobreath.engine.model.GymEffort
import lk.fade.tempobreath.engine.model.GymExercise
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Phase6TimersTest {

    @Test
    fun t13_moderateCurlTempoOnlyCancelsQueuedBreathAndHeavyUnsureCannotEnableBreathing() = runTest {
        // Heavy & Unsure MUST NEVER enable breathing even if breathingOptIn = true!
        assertFalse(GymConfig(effort = GymEffort.UNSURE, breathingOptIn = true).breathingEnabled)
        assertFalse(GymConfig(effort = GymEffort.HEAVY, breathingOptIn = true).breathingEnabled)
        assertFalse(GymConfig(effort = GymEffort.MODERATE, breathingOptIn = false).breathingEnabled)
        assertTrue(GymConfig(effort = GymEffort.MODERATE, breathingOptIn = true).breathingEnabled)

        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(0L)
        val cueOutput = RecordingCueOutput()
        val store = InMemorySessionStore()

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("gym-"),
            cueOutput = cueOutput,
            sessionStore = store,
            // Prove Gym works with ZERO accelerometer / step input factory!
            stepInputFactory = { error("Gym must never access accelerometer or step input") },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        val moderateDraft = SessionDraft(
            mode = SessionMode.GYM,
            cueChannel = CueChannel.BOTH,
            sourceType = StepSourceType.LIVE_ACCELEROMETER,
            gymConfig = GymConfig(
                exercise = GymExercise.CURL,
                lowerSeconds = 3,
                liftSeconds = 2,
                totalIntervals = 8,
                effort = GymEffort.MODERATE,
                breathingOptIn = true,
            ),
        )

        controller.startSession(moderateDraft)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.TIMING, controller.state.value.phase)
        // Opening cue is INHALE (paired with Lower) queued into cueOutput
        assertEquals(1, cueOutput.pendingCues.size)
        assertEquals(Phase.INHALE, cueOutput.pendingCues.single().cue.phase)

        // Tap Tempo only while INHALE cue is queued -> pending breath cue cancelled IMMEDIATELY!
        controller.switchGymToTempoOnly()
        advanceUntilIdle()
        assertTrue("Pending breath sound/haptic MUST be cancelled immediately", cueOutput.pendingCues.isEmpty())
        assertTrue(controller.state.value.timerState!!.tempoOnlyLocked)
        assertFalse(controller.state.value.timerState!!.breathingActive)

        // Advance through all 8 intervals (8 * (3 + 2) = 40 active seconds): ONLY neutral LOWER/LIFT cues fire!
        val emittedPhasesAfterOverride = mutableListOf<Phase>()
        for (sec in 1..40) {
            clock.advanceBySeconds(1)
            controller.tick()
            advanceUntilIdle()
            emittedPhasesAfterOverride += cueOutput.dispatchDue(clock.nowNs()).map { it.cue.phase }
        }

        assertEquals(LifecyclePhase.SAVED, controller.state.value.phase)
        assertTrue(
            "ZERO stray breath cues allowed after Tempo only (saw: $emittedPhasesAfterOverride)",
            emittedPhasesAfterOverride.none { it == Phase.INHALE || it == Phase.EXHALE },
        )
        assertTrue("Neutral tempo cues must continue", emittedPhasesAfterOverride.contains(Phase.LIFT))
        assertTrue("Neutral tempo cues must continue", emittedPhasesAfterOverride.contains(Phase.LOWER))

        val summary = store.listAll().single()
        assertEquals(40_000L, summary.activeDurationMs)
        assertEquals(8, summary.completedTimerIntervals)
        assertNull("Gym summary must NEVER publish cadence", summary.counts)
    }

    @Test
    fun t14_recoveryEndsExactlyAt60ActiveSecondsWithZeroExtraInhaleAndOneMsPauseBoundaryWorks() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(0L)
        val cueOutput = RecordingCueOutput()
        val store = InMemorySessionStore()

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("rec-"),
            cueOutput = cueOutput,
            sessionStore = store,
            // Sensorless device test: Recovery never touches step input
            stepInputFactory = { error("Recovery must never access accelerometer or step input") },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        controller.startSession(
            SessionDraft(
                mode = SessionMode.RECOVERY,
                cueChannel = CueChannel.BOTH,
                sourceType = StepSourceType.LIVE_ACCELEROMETER,
            ),
        )
        advanceUntilIdle()

        // 0 s: Inhale
        val at0 = cueOutput.dispatchDue(clock.nowNs()).map { it.cue.phase }
        assertEquals(listOf(Phase.INHALE), at0)

        // Pause 1 ms BEFORE the 4 s phase change (at 3,999 ms)
        clock.advanceByMs(3_999L)
        controller.tick()
        advanceUntilIdle()
        controller.pause(PauseReason.USER_PAUSED)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.PAUSED, controller.state.value.phase)
        assertEquals(3_999L, controller.state.value.activeDurationMs)

        // Advance 30 seconds while paused -> paused seconds NEVER count!
        clock.advanceBySeconds(30)
        controller.tick()
        advanceUntilIdle()
        assertEquals(3_999L, controller.state.value.activeDurationMs)

        // Resume -> must NOT duplicate Inhale
        controller.resume()
        advanceUntilIdle()
        assertTrue("Resume must not duplicate current phase cue", cueOutput.pendingCues.isEmpty())

        // Advance 1 ms -> reaches exact 4,000 ms active -> Exhale fires ONCE!
        clock.advanceByMs(1L)
        controller.tick()
        advanceUntilIdle()
        val at4s = cueOutput.dispatchDue(clock.nowNs()).map { it.cue.phase }
        assertEquals(listOf(Phase.EXHALE), at4s)

        // Advance 6 s -> reaches 10 s active -> Cycle 2 Inhale fires ONCE!
        clock.advanceBySeconds(6)
        controller.tick()
        advanceUntilIdle()
        val at10s = cueOutput.dispatchDue(clock.nowNs()).map { it.cue.phase }
        assertEquals(listOf(Phase.INHALE), at10s)

        // Walk remaining 50 active seconds one second at a time up to exact 60 s active
        val cuesAt60 = mutableListOf<Phase>()
        for (s in 11..60) {
            clock.advanceBySeconds(1)
            controller.tick()
            advanceUntilIdle()
            val fired = cueOutput.dispatchDue(clock.nowNs()).map { it.cue.phase }
            if (s == 60) {
                cuesAt60 += fired
            }
        }

        assertEquals(LifecyclePhase.SAVED, controller.state.value.phase)
        assertTrue("No extra Inhale may fire at 60 s finish boundary", cuesAt60.isEmpty())
        assertTrue(cueOutput.pendingCues.isEmpty())

        val summary = store.listAll().single()
        assertEquals(60_000L, summary.activeDurationMs)
        assertEquals(6, summary.completedTimerIntervals)
        assertNull("Recovery summary must NEVER publish cadence", summary.counts)
    }

    @Test
    fun earlyStopCountsCompletedIntervalsOnlyAndLongStallPausesWithoutBurst() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(0L)
        val cueOutput = RecordingCueOutput()
        val store = InMemorySessionStore()

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("early-"),
            cueOutput = cueOutput,
            sessionStore = store,
            stepInputFactory = { error("No accelerometer needed") },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        // Start Recovery, complete 2 full cycles (20 s) + 5 s into cycle 3, then Finish early
        controller.startSession(SessionDraft(mode = SessionMode.RECOVERY, sourceType = StepSourceType.LIVE_ACCELEROMETER))
        advanceUntilIdle()
        cueOutput.dispatchDue(clock.nowNs())

        for (sec in 1..25) {
            clock.advanceBySeconds(1)
            controller.tick()
            advanceUntilIdle()
            cueOutput.dispatchDue(clock.nowNs())
        }
        controller.finish()
        advanceUntilIdle()

        val earlySummary = store.listAll().single()
        assertEquals(25_000L, earlySummary.activeDurationMs)
        assertEquals(2, earlySummary.completedTimerIntervals) // Cycle 3 was partial -> NOT counted!
        assertNull(earlySummary.counts)

        controller.markSummaryOpened(earlySummary.sessionId)
        advanceUntilIdle()

        // Test long scheduler stall (> 2 s past deadline) pauses cleanly with ZERO cue burst!
        controller.startSession(SessionDraft(mode = SessionMode.RECOVERY, sourceType = StepSourceType.LIVE_ACCELEROMETER))
        advanceUntilIdle()
        cueOutput.dispatchDue(clock.nowNs())

        clock.advanceBySeconds(12) // 8 s past the 4 s deadline -> long stall!
        controller.tick()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.PAUSED, controller.state.value.phase)
        assertTrue("Long stall must NOT burst missed cues", cueOutput.pendingCues.isEmpty())
    }
}

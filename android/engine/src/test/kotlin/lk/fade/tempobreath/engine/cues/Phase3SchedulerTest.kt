package lk.fade.tempobreath.engine.cues

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import lk.fade.tempobreath.engine.input.DeterministicStepFixture
import lk.fade.tempobreath.engine.input.StepRecordingPlayer
import lk.fade.tempobreath.engine.metrics.CueTimingEvaluator
import lk.fade.tempobreath.engine.metrics.IntendedCueEvent
import lk.fade.tempobreath.engine.metrics.ObservedCueEvent
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3SchedulerTest {

    private val sessionId = SessionId("t-session")

    @Test
    fun t01_150SpmAfterLock3To2ProducesExactRelativeIndicesAndDeadlines() {
        var state = PhaseTrackerState(activeRatio = BreathingRatio.THREE_TWO)
        val periodNs = 400_000_000L // 150 spm
        val lockStepIndex = 6L
        val lockTimeNs = 2_400_000_000L
        val anchorStep = lockStepIndex + 1L
        val anchorTimeNs = lockTimeNs + periodNs

        val cues = mutableListOf<Cue>()
        for (k in 0..11) {
            val step = Step(
                index = lockStepIndex + k,
                tNs = lockTimeNs + k * periodNs,
                periodNs = periodNs,
                locked = true,
            )
            val result = PhaseTracker.onLockedStep(state, sessionId, generation = 1L, step = step)
            state = result.state
            result.scheduledCue?.let { cues += it }
        }

        val firstFive = cues.take(5)
        assertEquals(5, firstFive.size)
        assertEquals(
            listOf(0L, 3L, 5L, 8L, 10L),
            firstFive.map { it.intendedStep!! - anchorStep },
        )
        assertEquals(
            listOf(0L, 1200L, 2000L, 3200L, 4000L),
            firstFive.map { (it.targetNs - anchorTimeNs) / 1_000_000L },
        )
        assertEquals(
            listOf(Phase.INHALE, Phase.EXHALE, Phase.INHALE, Phase.EXHALE, Phase.INHALE),
            firstFive.map { it.phase },
        )
    }

    @Test
    fun t02_150SpmAllFourPresetsMatchExpectedPromptRates() {
        val periodNs = 400_000_000L // 150 spm -> 150 steps per minute
        val expectedRates = mapOf(
            BreathingRatio.THREE_FOUR to 42.9, // 2 * 150 / 7 = 42.857
            BreathingRatio.TWO_THREE to 60.0,  // 2 * 150 / 5 = 60.0
            BreathingRatio.THREE_TWO to 60.0,  // 2 * 150 / 5 = 60.0
            BreathingRatio.TWO_TWO to 75.0,    // 2 * 150 / 4 = 75.0
        )

        // Simulate 10 full minutes (1500 steps) so edge quantization is tiny
        val totalSteps = 1500
        for ((ratio, expectedRatePerMin) in expectedRates) {
            var state = PhaseTrackerState(activeRatio = ratio)
            var cueCount = 0
            for (k in 0 until totalSteps) {
                val step = Step(index = k.toLong(), tNs = k * periodNs, periodNs = periodNs, locked = true)
                val res = PhaseTracker.onLockedStep(state, sessionId, generation = 1L, step = step)
                state = res.state
                if (res.scheduledCue != null) cueCount += 1
            }
            val observedRatePerMin = cueCount / 10.0
            assertEquals("Ratio ${ratio.label} rate mismatch", expectedRatePerMin, observedRatePerMin, 0.25)
        }
    }

    @Test
    fun t03_changeRatio3To2To2To3MidCycleAppliesOnceAtNextInhaleWithZeroDuplicates() {
        var state = PhaseTrackerState(activeRatio = BreathingRatio.THREE_TWO)
        val periodNs = 400_000_000L
        val lockStep = 6L
        val anchorStep = 7L

        val cues = mutableListOf<Cue>()

        // Step 6 locks -> schedules Inhale at step 7 (rel 0)
        PhaseTracker.onLockedStep(state, sessionId, 1L, Step(6L, 2_400_000_000L, periodNs, true)).also {
            state = it.state
            it.scheduledCue?.let(cues::add)
        }

        // Step 7 lands (Inhale 1 of 3); user requests 2:3 mid-cycle
        PhaseTracker.onLockedStep(state, sessionId, 1L, Step(7L, 2_800_000_000L, periodNs, true)).also {
            state = it.state
            it.scheduledCue?.let(cues::add)
        }
        state = PhaseTracker.requestRatioChange(state, BreathingRatio.TWO_THREE)
        assertEquals(BreathingRatio.THREE_TWO, state.activeRatio)
        assertEquals(BreathingRatio.TWO_THREE, state.pendingRatio)

        // Run steps 8..16
        for (idx in 8L..16L) {
            val res = PhaseTracker.onLockedStep(
                state,
                sessionId,
                1L,
                Step(idx, idx * periodNs, periodNs, true),
            )
            state = res.state
            res.scheduledCue?.let(cues::add)
        }

        // After next Inhale at step 12, ratio must be 2:3 with pendingRatio cleared
        assertEquals(BreathingRatio.TWO_THREE, state.activeRatio)
        assertNull(state.pendingRatio)

        // Expected scheduled cues (step indices relative to initial anchor 7):
        // Old 3:2 cycle 1: Inhale @ 7 (rel 0), Exhale @ 10 (rel 3)
        // New 2:3 cycle 2 (re-anchored at 12): Inhale @ 12 (rel 5), Exhale @ 14 (rel 7), Inhale @ 17 (rel 10)
        assertEquals(
            listOf(7L, 10L, 12L, 14L, 17L),
            cues.map { it.intendedStep },
        )
        assertEquals(
            listOf(Phase.INHALE, Phase.EXHALE, Phase.INHALE, Phase.EXHALE, Phase.INHALE),
            cues.map { it.phase },
        )
        // Zero duplicate cues on the same intended step
        assertEquals(cues.size, cues.map { it.intendedStep }.distinct().size)
    }

    @Test
    fun deadlineQueueDropsCommandsOver80MsLateDeduplicatesAndCancelsOldGeneration() {
        val queue = CueDeadlineQueue()
        val cue1 = Cue("s1", generation = 1L, cycle = 1L, phase = Phase.INHALE, intendedStep = 7L, targetNs = 1_000_000_000L)

        // Enqueue accepted; exact duplicate rejected
        assertTrue(queue.enqueue(cue1, CueChannel.BOTH, nowNs = 900_000_000L))
        assertFalse(queue.enqueue(cue1, CueChannel.BOTH, nowNs = 910_000_000L))
        assertEquals(1, queue.deduplicatedCount)

        // Poll at 1090 ms (90 ms late > 80 ms limit) -> dropped, NOT played!
        val latePoll = queue.pollDue(nowNs = 1_090_000_000L)
        assertTrue(latePoll.readyToPlay.isEmpty())
        assertEquals(1, latePoll.droppedLate.size)
        assertEquals(1, queue.droppedLateCount)

        // Enqueue a valid cue, then cancelAll advancing generation to 2
        val cue2 = Cue("s1", generation = 1L, cycle = 1L, phase = Phase.EXHALE, intendedStep = 10L, targetNs = 2_000_000_000L)
        assertTrue(queue.enqueue(cue2, CueChannel.BOTH, nowNs = 1_800_000_000L))
        queue.cancelAll("s1", newGeneration = 2L)
        assertEquals(0, queue.pendingCount())

        // Old generation 1 cannot re-enqueue after cancel
        val staleCue = Cue("s1", generation = 1L, cycle = 2L, phase = Phase.INHALE, intendedStep = 12L, targetNs = 2_500_000_000L)
        assertFalse(queue.enqueue(staleCue, CueChannel.BOTH, nowNs = 2_300_000_000L))
        assertEquals(1, queue.droppedStaleGenerationCount)

        // New generation 2 plays when within 80 ms (e.g. 20 ms late)
        val freshCue = Cue("s1", generation = 2L, cycle = 1L, phase = Phase.INHALE, intendedStep = 20L, targetNs = 3_000_000_000L)
        assertTrue(queue.enqueue(freshCue, CueChannel.BOTH, nowNs = 2_800_000_000L))
        val onTimePoll = queue.pollDue(nowNs = 3_020_000_000L)
        assertEquals(1, onTimePoll.readyToPlay.size)
        assertTrue(onTimePoll.droppedLate.isEmpty())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun t05_distinctPathsForMissingSensorAndDeniedRecognitionWithNoSyntheticFallback() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock()

        // Path 1: Missing accelerometer -> stays IDLE with NO_ACCELEROMETER, zero synthetic fallback
        val noSensorController = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("t05a-"),
            cueOutput = RecordingCueOutput(),
            sessionStore = InMemorySessionStore(),
            stepInputFactory = { error("Must never start input when sensor is missing") },
            prerequisiteValidator = { AttentionReason.NO_ACCELEROMETER },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        noSensorController.startSession(SessionDraft(sourceType = StepSourceType.LIVE_ACCELEROMETER))
        advanceUntilIdle()
        assertEquals(LifecyclePhase.IDLE, noSensorController.state.value.phase)
        assertEquals(AttentionReason.NO_ACCELEROMETER, noSensorController.state.value.attentionReason)

        // Path 2: Denied ACTIVITY_RECOGNITION -> stays IDLE with PERMISSION_DENIED, zero synthetic fallback
        val deniedRecController = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("t05b-"),
            cueOutput = RecordingCueOutput(),
            sessionStore = InMemorySessionStore(),
            stepInputFactory = { error("Must never start input when recognition is denied") },
            prerequisiteValidator = { AttentionReason.PERMISSION_DENIED },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        deniedRecController.startSession(SessionDraft(sourceType = StepSourceType.LIVE_ACCELEROMETER))
        advanceUntilIdle()
        assertEquals(LifecyclePhase.IDLE, deniedRecController.state.value.phase)
        assertEquals(AttentionReason.PERMISSION_DENIED, deniedRecController.state.value.attentionReason)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun t06_routeLossRequiresExplicitResumeAndDoubleFinishSavesOnceWithZeroStaleOutput() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock()
        val cueOutput = RecordingCueOutput()
        val store = InMemorySessionStore()
        val steps = DeterministicStepFixture.constantCadence(150, startNs = 0L, durationNs = 10_000_000_000L)
        val player = StepRecordingPlayer(steps, StepSourceType.LIVE_ACCELEROMETER)

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("t06-"),
            cueOutput = cueOutput,
            sessionStore = store,
            stepInputFactory = { player },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        val id = controller.startSession(SessionDraft(sourceType = StepSourceType.LIVE_ACCELEROMETER))!!
        advanceUntilIdle()
        clock.advanceBySeconds(6)
        player.emitUpTo(clock.nowNs())
        advanceUntilIdle()
        assertEquals(LifecyclePhase.GUIDING, controller.state.value.phase)
        assertTrue(cueOutput.pendingCues.isNotEmpty())

        // Headset unplugged (ROUTE_LOST): silences output immediately, pauses, requires explicit resume
        controller.pauseForSession(id, PauseReason.ROUTE_LOST)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.PAUSED, controller.state.value.phase)
        assertEquals(PauseReason.ROUTE_LOST, controller.state.value.pauseReason)
        assertTrue("Route loss must cancel all queued output", cueOutput.pendingCues.isEmpty())

        // Stale notification Finish for a different ID is ignored
        controller.finishForSession(SessionId("stale-notif-id"))
        advanceUntilIdle()
        assertEquals(LifecyclePhase.PAUSED, controller.state.value.phase)

        // Explicit Resume then double Finish -> one record, zero output
        controller.resume()
        advanceUntilIdle()
        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)

        clock.advanceBySeconds(4)
        controller.finish()
        controller.finish()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.SAVED, controller.state.value.phase)
        assertTrue(cueOutput.pendingCues.isEmpty())
        assertEquals(1, store.listAll().size)
        assertEquals(10_000L, store.listAll().single().activeDurationMs)
    }

    @Test
    fun t07_halfStepDelayAndFullStepSlipAt180SpmLeaveCadenceStabilityUnchanged() {
        // 180 spm = 3 steps/sec -> period = 333.333... ms; half-step = 166.667 ms
        val steps180 = DeterministicStepFixture.constantCadence(
            cadenceSpm = 180,
            startNs = 0L,
            durationNs = 40_000_000_000L,
        )
        val stepTimestamps = steps180.map { it.step.tNs }
        val stabilityBefore = CueTimingEvaluator.fixedReferenceStabilityPercent(
            stepTimestampsNs = stepTimestamps,
            referenceCadenceSpm = 180.0,
        )
        assertEquals(100.0, stabilityBefore, 0.01)

        // Generate intended cues for 3:2 over 180 spm
        var state = PhaseTrackerState(activeRatio = BreathingRatio.THREE_TWO)
        val intended = mutableListOf<IntendedCueEvent>()
        var ordinal = 1
        for (ev in steps180) {
            if (!ev.step.locked) continue
            val res = PhaseTracker.onLockedStep(state, sessionId, 1L, ev.step)
            state = res.state
            val cue = res.scheduledCue ?: continue
            intended += IntendedCueEvent(
                ordinal = ordinal++,
                cycle = cue.cycle,
                phase = cue.phase,
                intendedStep = cue.intendedStep!!,
                intendedFootfallNs = cue.targetNs,
            )
        }
        assertTrue(intended.size >= 20)

        // Inject exact half-step delay (+166.67 ms) on every cue
        val halfStepNs = 166_666_667L
        val halfDelayedObserved = intended.map {
            ObservedCueEvent(ordinal = it.ordinal, observedOnsetNs = it.intendedFootfallNs + halfStepNs)
        }
        val halfEval = CueTimingEvaluator.evaluate(intended, halfDelayedObserved)
        assertNotNull(halfEval.medianAbsErrorMs)
        assertEquals(166.7, halfEval.medianAbsErrorMs!!, 1.0)
        assertEquals(0, halfEval.missedCount)
        assertEquals(0, halfEval.duplicateCount)

        // Cadence stability is strictly independent of cue playback delay
        val stabilityAfterDelay = CueTimingEvaluator.fixedReferenceStabilityPercent(
            stepTimestampsNs = stepTimestamps,
            referenceCadenceSpm = 180.0,
        )
        assertEquals(stabilityBefore, stabilityAfterDelay, 0.0)

        // Inject a full-step slip (+333.33 ms): ordinal matching MUST report ~333 ms (never snap to next step!)
        val fullStepNs = 333_333_333L
        val fullSlipObserved = intended.map {
            ObservedCueEvent(ordinal = it.ordinal, observedOnsetNs = it.intendedFootfallNs + fullStepNs)
        }
        val slipEval = CueTimingEvaluator.evaluate(intended, fullSlipObserved)
        assertEquals(333.3, slipEval.medianAbsErrorMs!!, 1.0)
    }
}

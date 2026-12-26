package lk.fade.tempobreath.engine.signal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.Sample
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SignalLossReason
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
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StepDetectorTest {

    @Test
    fun stationary60SecondTraceNeverLocksAndHasZeroFalseSteps() {
        val detector = StepDetector()
        val samples = SyntheticMotionFixtures.stationary(durationSec = 60.0)
        val emitted = samples.flatMap { detector.process(it) }

        assertTrue("Stationary phone must emit zero step/loss events", emitted.isEmpty())
        assertFalse(detector.locked)
        val diag = detector.diagnostics()
        assertEquals(0L, diag.detectedSteps)
        assertEquals(50.0, diag.measuredSampleRateHz, 1.5)
    }

    @Test
    fun regular120SpmTraceLocksOnSeventhPeakWith500MsPeriod() {
        val detector = StepDetector()
        val samples = SyntheticMotionFixtures.regularSteps(cadenceSpm = 120, durationSec = 10.0)
        val steps = samples.flatMap { detector.process(it) }.filterIsInstance<StepInputEvent.StepDetected>()

        assertTrue("Expected at least 15 steps in 10s at 120 spm, got ${steps.size}", steps.size >= 15)
        // First 6 peaks (0..5) must NOT be locked; 7th peak (index 6, 6 intervals) MUST lock!
        for (i in 0 until 6) {
            assertFalse("Peak ${i + 1} should not lock before 6 intervals", steps[i].step.locked)
        }
        assertTrue("7th credible peak (6 intervals) must acquire lock", steps[6].step.locked)
        val periodMs = steps[6].step.periodNs / 1_000_000.0
        assertEquals(500.0, periodMs, 10.0)
        assertEquals(120, detector.diagnostics().cadenceSpm)
    }

    @Test
    fun regular150SpmTraceLocksOnSeventhPeakWith400MsPeriod() {
        val detector = StepDetector()
        val samples = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 10.0)
        val steps = samples.flatMap { detector.process(it) }.filterIsInstance<StepInputEvent.StepDetected>()

        assertTrue("Expected at least 20 steps in 10s at 150 spm, got ${steps.size}", steps.size >= 20)
        for (i in 0 until 6) {
            assertFalse("Peak ${i + 1} must remain unlocked", steps[i].step.locked)
        }
        assertTrue("7th peak must acquire lock", steps[6].step.locked)
        val periodMs = steps[6].step.periodNs / 1_000_000.0
        assertEquals(400.0, periodMs, 10.0)
        assertEquals(150, detector.diagnostics().cadenceSpm)
    }

    @Test
    fun asymmetricFrontPocketWalkDetectsBothLegsWithoutHalvingCadence() {
        val detector = StepDetector()
        val samples = SyntheticMotionFixtures.regularSteps(
            cadenceSpm = 120,
            durationSec = 10.0,
            peakAmplitudeMps2 = 3.2,
            weakLegScale = 0.5,
        )
        val steps = samples.flatMap { detector.process(it) }.filterIsInstance<StepInputEvent.StepDetected>()
        val lockedSteps = steps.filter { it.step.locked }

        assertTrue("Expected lock on asymmetric front-pocket walk", lockedSteps.isNotEmpty())
        val medianPeriodMs = lockedSteps.last().step.periodNs / 1_000_000.0
        assertEquals("Should not halve cadence to 1000 ms", 500.0, medianPeriodMs, 15.0)
    }

    @Test
    fun isolatedSpikeNeverLocksAndCountsZeroFalseSteps() {
        val detector = StepDetector()
        val samples = SyntheticMotionFixtures.isolatedSpike(durationSec = 8.0, spikeAtSec = 3.0)
        val events = samples.flatMap { detector.process(it) }

        assertFalse("Isolated spike must never lock", detector.locked)
        assertEquals(
            "Single wrist-turn / phone-setdown impulse must count 0 confirmed steps",
            0L,
            detector.diagnostics().detectedSteps,
        )
        assertTrue(events.filterIsInstance<StepInputEvent.StepDetected>().isEmpty())
    }

    @Test
    fun twoPhoneHandlingBumpsWhileStandingStillCountZeroSteps() {
        val detector = StepDetector()
        // Pick up / look at screen at 1.5s, put phone down at 4.0s (2.5s apart -> not walking!)
        val part1 = SyntheticMotionFixtures.isolatedSpike(durationSec = 3.0, spikeAtSec = 1.5, startNs = 0L)
        val part2 = SyntheticMotionFixtures.isolatedSpike(durationSec = 3.0, spikeAtSec = 1.0, startNs = 3_000_000_000L)
        val events = (part1 + part2).flatMap { detector.process(it) }

        assertFalse(detector.locked)
        assertEquals(0L, detector.diagnostics().detectedSteps)
        assertTrue(events.filterIsInstance<StepInputEvent.StepDetected>().isEmpty())
    }

    @Test
    fun pauseDropsLockAndResumeRequiresSixFreshIntervalsWithoutBurst() {
        val detector = StepDetector()
        val walk1 = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 6.0, startNs = 0L)
        val pause = SyntheticMotionFixtures.stationary(durationSec = 3.0, startNs = 6_000_000_000L)
        val walk2 = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 6.0, startNs = 9_000_000_000L)

        val events1 = walk1.flatMap { detector.process(it) }
        assertTrue("Should lock during first walk", events1.filterIsInstance<StepInputEvent.StepDetected>().any { it.step.locked })

        val pauseEvents = pause.flatMap { detector.process(it) }
        val lossEvent = pauseEvents.filterIsInstance<StepInputEvent.SignalLost>().firstOrNull()
        assertNotNull("Watchdog/step-absence must drop lock during pause", lossEvent)
        assertEquals(SignalLossReason.WATCHDOG_TIMEOUT, lossEvent!!.reason)
        assertFalse(detector.locked)

        val events2 = walk2.flatMap { detector.process(it) }.filterIsInstance<StepInputEvent.StepDetected>()
        assertTrue("Expected steps on resume", events2.size >= 7)
        for (i in 0 until 6) {
            assertFalse("Resume peak ${i + 1} must be unlocked before 6 fresh intervals", events2[i].step.locked)
        }
        assertTrue("Resume 7th peak must re-lock", events2[6].step.locked)
        assertTrue(
            "No burst on resume: intervals must stay near 400 ms",
            abs((events2[6].step.periodNs / 1_000_000.0) - 400.0) <= 15.0,
        )
    }

    @Test
    fun staleBatchOver250MsLateDropsLockAndProducesNoBurst() {
        val detector = StepDetector()
        val walk = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 5.0, startNs = 0L)
        walk.forEach { detector.process(it) }
        assertTrue(detector.locked)

        // Deliver a stale batch arriving 350 ms late
        val staleBatch = SyntheticMotionFixtures.regularSteps(
            cadenceSpm = 150,
            durationSec = 1.0,
            startNs = 5_000_000_000L,
            arrivalLagNs = 350_000_000L,
        )
        val staleEvents = staleBatch.flatMap { detector.process(it) }
        assertEquals(
            1,
            staleEvents.filterIsInstance<StepInputEvent.SignalLost>().count { it.reason == SignalLossReason.LATE_ARRIVAL },
        )
        assertTrue(
            "Stale batch must emit zero step events",
            staleEvents.filterIsInstance<StepInputEvent.StepDetected>().isEmpty(),
        )
        assertFalse(detector.locked)
    }

    @Test
    fun independentWatchdogDropsLockWhenCallbacksStopCompletely() {
        val detector = StepDetector()
        val walk = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 5.0, startNs = 0L)
        walk.forEach { detector.process(it) }
        assertTrue(detector.locked)

        val lastArrival = walk.last().arrivalNs
        // 100 ms later: still within 250 ms delivery gap
        assertEquals(null, detector.checkWatchdog(lastArrival + 100_000_000L))
        assertTrue(detector.locked)

        // 300 ms later with ZERO sensor callbacks: watchdog drops lock
        val loss = detector.checkWatchdog(lastArrival + 300_000_000L)
        assertNotNull(loss)
        assertEquals(SignalLossReason.SENSOR_GAP, loss!!.reason)
        assertFalse(detector.locked)
    }

    @Test
    fun queueOverflowAndOutOfOrderTimestampsResetDetectorAndDropLock() {
        // Queue overflow
        val detector1 = StepDetector()
        SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 5.0).forEach { detector1.process(it) }
        assertTrue(detector1.locked)
        val overflowLoss = detector1.onQueueOverflow(atNs = 5_020_000_000L)
        assertNotNull(overflowLoss)
        assertEquals(SignalLossReason.QUEUE_OVERFLOW, overflowLoss!!.reason)
        assertFalse(detector1.locked)
        assertEquals(1, detector1.diagnostics().queueOverflows)

        // Out-of-order timestamp
        val detector2 = StepDetector()
        val walk = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 5.0)
        walk.forEach { detector2.process(it) }
        assertTrue(detector2.locked)
        val lastTs = walk.last().sample.tNs
        val oooEvents = detector2.process(
            TimestampedSample(
                sample = Sample(tNs = lastTs - 20_000_000L, x = 0f, y = 0f, z = 9.81f),
                arrivalNs = lastTs + 5_000_000L,
            ),
        )
        assertTrue(oooEvents.any { it is StepInputEvent.SignalLost && it.reason == SignalLossReason.INVALID_INTERVAL })
        assertFalse(detector2.locked)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun t04_stopStepsDeliverLateSamplesThenResumeThroughSessionController() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(initialMonotonicNs = 0L)
        val cueOutput = RecordingCueOutput()
        val fakeStore = InMemorySessionStore()
        val detector = StepDetector()

        var emitCallback: ((StepInputEvent) -> Unit)? = null
        val manualSource = object : StepInputSource {
            override val sourceType: StepSourceType = StepSourceType.RECORDED_REPLAY
            override fun start(onEvent: (StepInputEvent) -> Unit) {
                emitCallback = onEvent
            }

            override fun stop() {
                emitCallback = null
            }
        }

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("t04-"),
            cueOutput = cueOutput,
            sessionStore = fakeStore,
            stepInputFactory = { manualSource },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        controller.startSession(SessionDraft(sourceType = StepSourceType.RECORDED_REPLAY))
        advanceUntilIdle()
        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)

        // 1. Walk at 150 spm until locked & cue is queued
        val walk1 = SyntheticMotionFixtures.regularSteps(cadenceSpm = 150, durationSec = 5.0, startNs = 0L)
        for (sample in walk1) {
            detector.process(sample).forEach { emitCallback?.invoke(it) }
        }
        advanceUntilIdle()
        assertEquals(LifecyclePhase.GUIDING, controller.state.value.phase)
        val lockedGeneration = controller.state.value.generation
        assertTrue("Expected queued cue while guiding", cueOutput.pendingCues.isNotEmpty())

        // 2. Steps stop & callbacks stall -> independent watchdog silences output & advances generation
        val stallNow = walk1.last().arrivalNs + 400_000_000L
        val watchdogLoss = detector.checkWatchdog(stallNow)
        assertNotNull(watchdogLoss)
        emitCallback?.invoke(watchdogLoss!!)
        advanceUntilIdle()

        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)
        assertTrue("Watchdog must silence queued output immediately", cueOutput.pendingCues.isEmpty())
        assertTrue("Generation must advance so old cues never play", controller.state.value.generation > lockedGeneration)

        // Attempt to enqueue a stale cue from the old generation -> must be rejected by CueOutput
        cueOutput.enqueue(
            cue = lk.fade.tempobreath.engine.model.Cue(
                sessionId = controller.state.value.sessionId!!.value,
                generation = lockedGeneration,
                cycle = 99L,
                phase = lk.fade.tempobreath.engine.model.Phase.INHALE,
                intendedStep = 99L,
                targetNs = stallNow + 100_000_000L,
            ),
            channel = lk.fade.tempobreath.engine.model.CueChannel.BOTH,
        )
        assertTrue("Old-generation cue must never enqueue or play", cueOutput.pendingCues.isEmpty())

        // 3. Deliver late samples (> 250 ms late) -> rejected, stay in FINDING, zero queued cues
        val lateSamples = SyntheticMotionFixtures.regularSteps(
            cadenceSpm = 150,
            durationSec = 1.5,
            startNs = 5_500_000_000L,
            arrivalLagNs = 350_000_000L,
        )
        for (sample in lateSamples) {
            detector.process(sample).forEach { emitCallback?.invoke(it) }
        }
        advanceUntilIdle()
        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)
        assertTrue(cueOutput.pendingCues.isEmpty())

        // 4. Resume fresh 150 spm walk -> must require 6 fresh valid intervals (7th peak) before GUIDING
        val walk2 = SyntheticMotionFixtures.regularSteps(
            cadenceSpm = 150,
            durationSec = 5.0,
            startNs = 8_000_000_000L,
            arrivalLagNs = 5_000_000L,
        )
        var resumedStepsSeen = 0
        var firstRelockedAtStepCount = -1
        for (sample in walk2) {
            val events = detector.process(sample)
            for (event in events) {
                emitCallback?.invoke(event)
                advanceUntilIdle()
                if (event is StepInputEvent.StepDetected) {
                    resumedStepsSeen += 1
                    if (controller.state.value.phase == LifecyclePhase.GUIDING && firstRelockedAtStepCount == -1) {
                        firstRelockedAtStepCount = resumedStepsSeen
                    }
                }
            }
        }
        assertEquals("Six fresh valid intervals (7th credible peak) must precede restart", 7, firstRelockedAtStepCount)
        assertEquals(LifecyclePhase.GUIDING, controller.state.value.phase)
    }
}

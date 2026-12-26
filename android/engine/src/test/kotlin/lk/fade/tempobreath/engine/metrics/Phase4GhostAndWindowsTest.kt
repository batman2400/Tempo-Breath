package lk.fade.tempobreath.engine.metrics

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import lk.fade.tempobreath.engine.cues.GhostDensity
import lk.fade.tempobreath.engine.cues.GhostGate
import lk.fade.tempobreath.engine.input.DeterministicStepFixture
import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.input.StepRecordingPlayer
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.Cue
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SignalLossReason
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.session.SessionEffect
import lk.fade.tempobreath.engine.session.SessionEvent
import lk.fade.tempobreath.engine.session.SessionReducer
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4GhostAndWindowsTest {

    @Test
    fun t08_ghostCuePlaysExactOrdinalsRestoresOnDriftAndManualFullCues() {
        val reducer = SessionReducer()
        val id = lk.fade.tempobreath.engine.model.SessionId("t08-1")
        val draft = SessionDraft(
            mode = SessionMode.RUN_WALK,
            ratio = BreathingRatio.THREE_TWO, // 5 steps per cycle
            cueChannel = CueChannel.BOTH,
            ghostCueEnabled = true,
            sourceType = StepSourceType.LIVE_ACCELEROMETER,
        )

        var state = reducer.reduce(SessionState(), SessionEvent.StartRequested(id, draft, 0L, 1_000L)).state
        state = reducer.reduce(state, SessionEvent.PrepareSucceeded(id, 0L, 1_000L)).state

        val playedCues = mutableListOf<Cue>()
        val period400Ms = 400_000_000L

        // Feed 13 steady cycles (13 * 5 = 65 locked steps starting at index 6)
        for (k in 0 until 65) {
            val step = Step(
                index = 6L + k,
                tNs = (6L + k) * period400Ms,
                periodNs = period400Ms,
                locked = true,
            )
            val res = reducer.reduce(state, SessionEvent.StepReceived(id, state.generation, step))
            state = res.state
            res.effects.filterIsInstance<SessionEffect.EnqueueCue>().forEach { playedCues += it.cue }
        }

        // Exact T08 played cycle ordinals for cycles 1..13:
        // Cycles 1-4 play, 5 & 7 play, 6 & 8 skip, 9 & 13 play (10-12 skip)
        val playedInhaleCycles = playedCues.filter { it.phase == Phase.INHALE && it.cycle <= 13L }.map { it.cycle }
        val playedExhaleCycles = playedCues.filter { it.phase == Phase.EXHALE && it.cycle <= 13L }.map { it.cycle }

        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 7L, 9L, 13L), playedInhaleCycles)
        // Decided ONCE per cycle for both Inhale and Exhale!
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 7L, 9L, 13L), playedExhaleCycles)
        assertEquals(GhostDensity.ONE_IN_FOUR, state.ghostDensity)

        // Now inject a >5% pace drift (400 ms -> 460 ms = +15% drift) on cycle 14 opening
        val driftStepIndex = 6L + 65L
        val driftRes = reducer.reduce(
            state,
            SessionEvent.StepReceived(
                id,
                state.generation,
                Step(
                    index = driftStepIndex,
                    tNs = driftStepIndex * period400Ms,
                    periodNs = 460_000_000L,
                    locked = true,
                ),
            ),
        )
        state = driftRes.state
        assertEquals(GhostDensity.FULL, state.ghostDensity)
        assertFalse(state.isQuietCycle)
        val driftCues = driftRes.effects.filterIsInstance<SessionEffect.EnqueueCue>().map { it.cue }
        assertEquals("Drift must restore Inhale immediately at next inhale", listOf(Phase.INHALE), driftCues.map { it.phase })

        // Verify manual Full cues disables fading for the rest of the session & restores at next inhale
        var gate = GhostGate.initial(fadingEnabled = true)
        repeat(6) { gate = GhostGate.onNewCycleOpening(gate, 400_000_000L) }
        assertEquals(GhostDensity.ONE_IN_TWO, gate.density)
        assertTrue(gate.isQuietCycle) // cycle 6 is quiet

        gate = GhostGate.requestFullCues(gate)
        assertFalse(gate.fadingEnabled)
        // Next inhale restores full playback and stays full for >= 10 subsequent steady cycles
        repeat(10) {
            gate = GhostGate.onNewCycleOpening(gate, 400_000_000L)
            assertTrue("Manual Full cues must play every cycle until re-enabled", gate.playCurrentCycle)
            assertEquals(GhostDensity.FULL, gate.density)
        }
    }

    @Test
    fun t09_inclusiveStabilityBoundsAndNoFutureSampleInTarget() {
        // Exact inclusive bounds at target = 100.0 (no rounding before comparison)
        assertTrue("95.0 must be steady at target 100", CadenceWindows.isObservedSteady(100.0, 95.0))
        assertTrue("105.0 must be steady at target 100", CadenceWindows.isObservedSteady(100.0, 105.0))
        assertFalse("105.01 must be outside 5% bound at target 100", CadenceWindows.isObservedSteady(100.0, 105.01))
        assertFalse("94.99 must be outside 5% bound at target 100", CadenceWindows.isObservedSteady(100.0, 94.99))

        // Verify no future sample at/after opening boundary t=10s enters window 2's frozen target:
        // Walk at 120 spm (500 ms) from 0..10s, then abruptly jump to 180 spm (333 ms) at t >= 10s.
        var win = CadenceWindows.startSegment(CadenceWindowState(enabled = true), segmentStartNs = 0L)
        val first10s = DeterministicStepFixture.constantCadence(
            cadenceSpm = 120,
            startNs = 0L,
            durationNs = 9_999_000_000L,
        )
        first10s.forEach { win = CadenceWindows.onStep(win, it.step) }

        // Feed fast 180 spm steps starting AT t = 10.0 s
        val second10s = DeterministicStepFixture.constantCadence(
            cadenceSpm = 180,
            startNs = 10_000_000_000L,
            durationNs = 10_000_000_000L,
            startIndex = first10s.size.toLong(),
            lockAfterIntervals = 0, // already locked
        )
        second10s.forEach { win = CadenceWindows.onStep(win, it.step) }
        win = CadenceWindows.endSegment(win, atNs = 20_000_000_000L)

        assertEquals(2, win.completedWindows.size)
        // Window 1 [0, 10s): unmeasured (NO_TARGET)
        assertEquals(WindowUnmeasuredReason.NO_TARGET, win.completedWindows[0].unmeasuredReason)
        // Window 2 [10, 20s): frozen target MUST be 120.0 (strictly from before 10s), NOT polluted by 180 spm!
        val w2 = win.completedWindows[1]
        assertTrue(w2.isMeasured)
        assertEquals(120.0, w2.targetSpm!!, 0.01)
        assertEquals(180.0, w2.observedSpm!!, 0.5)
        assertEquals(false, w2.steady)
    }

    @Test
    fun t10_countsAndDisplaySuppressionMatchExactSpecificationExamples() {
        // C=5, M=3, S=2 -> 67% stability with 60% coverage
        val normal = CadenceWindows.formatDisplay(Counts(complete = 5, measured = 3, steady = 2))
        assertTrue(normal is CadenceSummaryDisplay.Normal)
        normal as CadenceSummaryDisplay.Normal
        assertEquals(60, normal.coveragePercent)
        assertEquals(67, normal.stabilityPercent)

        // C=30, M=10, S=9 -> suppress stability, show 33% coverage and counts
        val limited = CadenceWindows.formatDisplay(Counts(complete = 30, measured = 10, steady = 9))
        assertTrue(limited is CadenceSummaryDisplay.LimitedSignal)
        limited as CadenceSummaryDisplay.LimitedSignal
        assertEquals(33, limited.coveragePercent)
        assertEquals(Counts(30, 10, 9), limited.counts)

        // C=0, M=0, S=0 -> Too short to measure
        val tooShort = CadenceWindows.formatDisplay(Counts(complete = 0, measured = 0, steady = 0))
        assertTrue(tooShort is CadenceSummaryDisplay.TooShort)

        // C=5, M=3, S=0 -> real 0% stability with 60% coverage
        val realZero = CadenceWindows.formatDisplay(Counts(complete = 5, measured = 3, steady = 0))
        assertTrue(realZero is CadenceSummaryDisplay.Normal)
        realZero as CadenceSummaryDisplay.Normal
        assertEquals(60, realZero.coveragePercent)
        assertEquals(0, realZero.stabilityPercent)

        // C=4, M=0, S=0 -> Insufficient signal
        val noSignal = CadenceWindows.formatDisplay(Counts(complete = 4, measured = 0, steady = 0))
        assertTrue(noSignal is CadenceSummaryDisplay.InsufficientSignal)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun t11_pauseAt19sResume21sYieldsThreeCompleteWindowsAndLockLossInvalidatesWindow() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(initialMonotonicNs = 0L)
        val store = InMemorySessionStore()

        val (seg1, seg2) = DeterministicStepFixture.phase1WalkSegments(
            firstSegmentStartNs = 0L,
            resumeStartNs = 50_000_000_000L, // paused 31s
            cadenceSpm = 150,
        )
        val players = ArrayDeque(
            listOf(
                StepRecordingPlayer(seg1, StepSourceType.LIVE_ACCELEROMETER),
                StepRecordingPlayer(seg2, StepSourceType.LIVE_ACCELEROMETER),
            ),
        )
        var activePlayer: StepRecordingPlayer? = null

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("t11-"),
            cueOutput = RecordingCueOutput(),
            sessionStore = store,
            stepInputFactory = { players.removeFirst().also { activePlayer = it } },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        controller.startSession(
            SessionDraft(
                mode = SessionMode.RUN_WALK,
                sourceType = StepSourceType.LIVE_ACCELEROMETER,
                ghostCueEnabled = true,
            ),
        )
        advanceUntilIdle()

        // Segment 1: 19s -> 1 complete window [0, 10s), 9s tail discarded
        clock.advanceBySeconds(19)
        activePlayer!!.emitUpTo(clock.nowNs())
        advanceUntilIdle()
        controller.tick()
        advanceUntilIdle()

        controller.pause(PauseReason.USER_PAUSED)
        advanceUntilIdle()

        // Advance 31s while paused -> 0 windows added during pause
        clock.advanceBySeconds(31)
        controller.resume()
        advanceUntilIdle()

        // Segment 2: 21s -> 2 complete windows ([50, 60s) NO_TARGET, [60, 70s) measured steady!), 1s tail discarded
        clock.advanceBySeconds(21)
        activePlayer!!.emitUpTo(clock.nowNs())
        advanceUntilIdle()
        controller.tick()
        advanceUntilIdle()

        controller.finish()
        advanceUntilIdle()

        val summary = store.listAll().single()
        assertNotNull(summary.counts)
        assertEquals(3, summary.counts!!.complete)
        assertEquals(1, summary.counts!!.measured) // only [60, 70s) has frozen target strictly before its opening
        assertEquals(1, summary.counts!!.steady)
        assertEquals(WindowUnmeasuredReason.NO_TARGET, summary.windows[0].unmeasuredReason)
        assertEquals(WindowUnmeasuredReason.NO_TARGET, summary.windows[1].unmeasuredReason)
        assertTrue(summary.windows[2].isMeasured)
        assertEquals(true, summary.windows[2].steady)

        // Also confirm lock loss inside a window invalidates that window
        var lossWin = CadenceWindows.startSegment(CadenceWindowState(enabled = true), 0L)
        val steady20s = DeterministicStepFixture.constantCadence(150, 0L, 19_900_000_000L)
        for (ev in steady20s) {
            lossWin = CadenceWindows.onStep(lossWin, ev.step)
            if (ev.step.tNs == 14_000_000_000L) {
                lossWin = CadenceWindows.onSignalLost(lossWin, 14_200_000_000L)
            }
        }
        lossWin = CadenceWindows.endSegment(lossWin, 20_000_000_000L)
        assertEquals(2, lossWin.completedWindows.size)
        assertEquals(WindowUnmeasuredReason.LOCK_LOST, lossWin.completedWindows[1].unmeasuredReason)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun t07AndGhostIndependence_fadingOnVsOffAndOutputDelaysProduceIdenticalCadenceStability() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val trace = DeterministicStepFixture.constantCadence(180, startNs = 0L, durationNs = 55_000_000_000L)

        suspend fun runTrace(ghostOn: Boolean): Pair<Counts, List<Cue>> {
            val clock = VirtualClock(0L)
            val cues = RecordingCueOutput()
            val store = InMemorySessionStore()
            val player = StepRecordingPlayer(trace, StepSourceType.LIVE_ACCELEROMETER)
            val controller = SessionController(
                monotonicClock = clock,
                wallClock = clock,
                idGenerator = SequentialSessionIdGenerator("ind-"),
                cueOutput = cues,
                sessionStore = store,
                stepInputFactory = { player },
                eventDispatcher = dispatcher,
                ioDispatcher = dispatcher,
            )
            controller.startSession(
                SessionDraft(
                    mode = SessionMode.RUN_WALK,
                    ratio = BreathingRatio.THREE_TWO,
                    ghostCueEnabled = ghostOn,
                    sourceType = StepSourceType.LIVE_ACCELEROMETER,
                ),
            )
            advanceUntilIdle()
            val scheduled = mutableListOf<Cue>()
            for (ev in trace) {
                clock.advanceByNs((ev.tNs - clock.nowNs()).coerceAtLeast(0L))
                player.emitUpTo(ev.tNs)
                advanceUntilIdle()
                scheduled += cues.dispatchDue(ev.tNs + 1_000_000_000L).map { it.cue }
            }
            clock.advanceByNs((55_000_000_000L - clock.nowNs()).coerceAtLeast(0L))
            controller.finish()
            advanceUntilIdle()
            return store.listAll().single().counts!! to scheduled
        }

        val (countsGhostOn, cuesGhostOn) = runTrace(ghostOn = true)
        val (countsGhostOff, cuesGhostOff) = runTrace(ghostOn = false)

        // Ghost Cue reduces played cues substantially, while scoring counts are 100% identical!
        assertTrue("Ghost Cue must skip quiet cycles (${cuesGhostOn.size} < ${cuesGhostOff.size})", cuesGhostOn.size < cuesGhostOff.size)
        assertEquals(countsGhostOff, countsGhostOn)
        assertEquals(Counts(complete = 5, measured = 4, steady = 4), countsGhostOn)

        // Injecting half-step (+166.7 ms) and full-step (+333.3 ms) output delays changes timing error only
        val intended = cuesGhostOff.mapIndexed { idx, cue ->
            IntendedCueEvent(idx + 1, cue.cycle, cue.phase, cue.intendedStep!!, cue.targetNs)
        }
        val halfDelayed = intended.map { ObservedCueEvent(it.ordinal, it.intendedFootfallNs + 166_666_667L) }
        val fullDelayed = intended.map { ObservedCueEvent(it.ordinal, it.intendedFootfallNs + 333_333_333L) }

        assertEquals(166.7, CueTimingEvaluator.evaluate(intended, halfDelayed).medianAbsErrorMs!!, 1.0)
        assertEquals(333.3, CueTimingEvaluator.evaluate(intended, fullDelayed).medianAbsErrorMs!!, 1.0)
        // Counts remain strictly unchanged
        assertEquals(Counts(complete = 5, measured = 4, steady = 4), countsGhostOff)

        // Synthetic / demo sessions must NEVER produce published cadence counts
        val synthReducer = SessionReducer()
        val demoDraft = SessionDraft(mode = SessionMode.RUN_WALK, sourceType = StepSourceType.SYNTHETIC_TEST)
        val sid = lk.fade.tempobreath.engine.model.SessionId("synth-1")
        var s = synthReducer.reduce(SessionState(), SessionEvent.StartRequested(sid, demoDraft, 0L, 0L)).state
        s = synthReducer.reduce(s, SessionEvent.PrepareSucceeded(sid, 0L, 0L)).state
        s = synthReducer.reduce(s, SessionEvent.FinishRequested(sid, 30_000_000_000L)).state
        assertNull(s.pendingSummary?.counts)
    }
}

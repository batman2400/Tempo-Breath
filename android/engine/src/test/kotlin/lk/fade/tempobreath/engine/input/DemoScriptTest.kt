package lk.fade.tempobreath.engine.input

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import lk.fade.tempobreath.engine.cues.GhostDensity
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.DiscardSessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DemoScriptTest {

    @Test
    fun seventySecondDemoExercisesFadingPaceShiftSignalLossRelockAndLeavesZeroPersistedState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = VirtualClock(0L)
        val cueOutput = RecordingCueOutput()
        val discardStore = DiscardSessionStore()

        val timeline = DemoScript.buildTimeline(baseMonotonicNs = 0L)
        val player = StepRecordingPlayer(timeline.map { it.inputEvent }, StepSourceType.DEMO)

        val controller = SessionController(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("demo-"),
            cueOutput = cueOutput,
            sessionStore = discardStore,
            stepInputFactory = { player },
            eventDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )

        val demoDraft = SessionDraft(
            mode = SessionMode.DEMO,
            ratio = BreathingRatio.THREE_TWO,
            cueChannel = CueChannel.BOTH,
            ghostCueEnabled = true,
            sourceType = StepSourceType.DEMO,
        )

        controller.startSession(demoDraft)
        advanceUntilIdle()
        assertEquals(LifecyclePhase.FINDING, controller.state.value.phase)

        var sawOneInTwo = false
        var sawPaceShift150 = false
        var sawSignalLoss = false
        var sawRelockAfter55s = false

        for (item in timeline) {
            clock.advanceByNs((item.inputEvent.tNs - clock.nowNs()).coerceAtLeast(0L))
            player.emitUpTo(clock.nowNs())
            advanceUntilIdle()
            val s = controller.state.value
            if (s.ghostDensity == GhostDensity.ONE_IN_TWO) sawOneInTwo = true
            if (item.offsetMs in 30_000L until 50_000L && s.currentCadenceSpm == 150) sawPaceShift150 = true
            if (item.offsetMs in 50_000L until 55_000L && s.phase == LifecyclePhase.FINDING) sawSignalLoss = true
            if (item.offsetMs >= 58_000L && s.phase == LifecyclePhase.GUIDING && s.currentCadenceSpm == 120) {
                sawRelockAfter55s = true
            }
        }

        assertTrue("Expected Ghost Cue to reach 1-in-2 during 0..30s steady stage", sawOneInTwo)
        assertTrue("Expected 150 spm pace shift during 30..50s stage", sawPaceShift150)
        assertTrue("Expected signal loss during 50..55s gap", sawSignalLoss)
        assertTrue("Expected relock at 120 spm during 55..70s stage", sawRelockAfter55s)

        clock.advanceByNs((DemoScript.TOTAL_DURATION_NS - clock.nowNs()).coerceAtLeast(0L))
        controller.finish()
        advanceUntilIdle()

        assertEquals(LifecyclePhase.IDLE, controller.state.value.phase)
        assertTrue(cueOutput.pendingCues.isEmpty())
        assertTrue(discardStore.listAll().isEmpty())
    }
}

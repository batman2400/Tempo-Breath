package lk.fade.tempobreath.engine.session

import lk.fade.tempobreath.engine.input.DeterministicStepFixture
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionReducerTest {

    private val reducer = SessionReducer()
    private val session1 = SessionId("s-1")
    private val staleSession = SessionId("s-old")
    private val defaultDraft = SessionDraft(
        mode = SessionMode.RUN_WALK,
        ratio = BreathingRatio.THREE_TWO,
        cueChannel = CueChannel.BOTH,
        ghostCueEnabled = true,
        sourceType = StepSourceType.SYNTHETIC_TEST,
    )

    @Test
    fun startDisablesRepeatedStartWhilePreparingAndPreservesDraftOnFailure() {
        val started = reducer.reduce(
            SessionState(),
            SessionEvent.StartRequested(session1, defaultDraft, atMonotonicNs = 1_000L, atWallEpochMs = 500L),
        )
        assertEquals(LifecyclePhase.PREPARING, started.state.phase)
        assertTrue(started.state.isStartDisabled)
        assertEquals(listOf(SessionEffect.ValidateStart(session1, defaultDraft)), started.effects)

        // Second start while Preparing is ignored
        val repeated = reducer.reduce(
            started.state,
            SessionEvent.StartRequested(SessionId("s-2"), defaultDraft, atMonotonicNs = 2_000L, atWallEpochMs = 600L),
        )
        assertEquals(started.state, repeated.state)
        assertTrue(repeated.effects.isEmpty())

        // Validation failure returns to IDLE, keeps draft, sets attention reason
        val failed = reducer.reduce(
            started.state,
            SessionEvent.PrepareFailed(session1, AttentionReason.NO_CUE_CHANNEL),
        )
        assertEquals(LifecyclePhase.IDLE, failed.state.phase)
        assertFalse(failed.state.isStartDisabled)
        assertEquals(defaultDraft, failed.state.draft)
        assertEquals(AttentionReason.NO_CUE_CHANNEL, failed.state.attentionReason)
    }

    @Test
    fun pauseCancelsOutputBeforeNavigationAndFreezesActiveTime() {
        val preparing = reducer.reduce(
            SessionState(),
            SessionEvent.StartRequested(session1, defaultDraft, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state
        val finding = reducer.reduce(
            preparing,
            SessionEvent.PrepareSucceeded(session1, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state

        val lockedStep = Step(index = 6L, tNs = 2_400_000_000L, periodNs = 400_000_000L, locked = true)
        val guiding = reducer.reduce(
            finding,
            SessionEvent.StepReceived(session1, finding.generation, lockedStep),
        )
        assertEquals(LifecyclePhase.GUIDING, guiding.state.phase)
        assertEquals(150, guiding.state.currentCadenceSpm)
        assertEquals(Phase.INHALE, guiding.state.currentCuePhase)

        // Pause at 19s
        val paused = reducer.reduce(
            guiding.state,
            SessionEvent.PauseRequested(session1, PauseReason.USER_PAUSED, atMonotonicNs = 19_000_000_000L),
        )
        assertEquals(LifecyclePhase.PAUSED, paused.state.phase)
        assertEquals(19_000L, paused.state.activeDurationMs)
        assertTrue(paused.state.generation > guiding.state.generation)
        assertNull(paused.state.currentCadenceSpm)

        // CancelOutput MUST precede StopInput and NavigateToPaused
        assertEquals(
            listOf(
                SessionEffect.CancelOutput(session1, paused.state.generation),
                SessionEffect.StopInput(session1),
                SessionEffect.NavigateToPaused(session1),
            ),
            paused.effects,
        )

        // Clock ticks while paused do not add active time
        val tickedWhilePaused = reducer.reduce(
            paused.state,
            SessionEvent.ClockTick(session1, atMonotonicNs = 99_000_000_000L),
        )
        assertEquals(19_000L, tickedWhilePaused.state.activeDurationMs)
    }

    @Test
    fun staleSessionIdAndOldGenerationEventsAreIgnored() {
        val preparing = reducer.reduce(
            SessionState(),
            SessionEvent.StartRequested(session1, defaultDraft, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state
        val finding = reducer.reduce(
            preparing,
            SessionEvent.PrepareSucceeded(session1, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state

        val staleStep = Step(index = 6L, tNs = 2_400_000_000L, periodNs = 400_000_000L, locked = true)

        // Wrong session ID
        val wrongSession = reducer.reduce(
            finding,
            SessionEvent.StepReceived(staleSession, finding.generation, staleStep),
        )
        assertEquals(finding, wrongSession.state)
        assertTrue(wrongSession.effects.isEmpty())

        // Wrong generation
        val wrongGen = reducer.reduce(
            finding,
            SessionEvent.StepReceived(session1, finding.generation - 1L, staleStep),
        )
        assertEquals(finding, wrongGen.state)
        assertTrue(wrongGen.effects.isEmpty())

        // Pause from wrong session ID
        val wrongPause = reducer.reduce(
            finding,
            SessionEvent.PauseRequested(staleSession, PauseReason.USER_PAUSED, atMonotonicNs = 5_000_000_000L),
        )
        assertEquals(finding, wrongPause.state)
        assertTrue(wrongPause.effects.isEmpty())
    }

    @Test
    fun finishCancelsOutputBeforeSavingAndIgnoresDuplicateFinish() {
        val preparing = reducer.reduce(
            SessionState(),
            SessionEvent.StartRequested(session1, defaultDraft, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state
        val finding = reducer.reduce(
            preparing,
            SessionEvent.PrepareSucceeded(session1, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state

        val ending = reducer.reduce(
            finding,
            SessionEvent.FinishRequested(session1, atMonotonicNs = 10_000_000_000L),
        )
        assertEquals(LifecyclePhase.ENDING, ending.state.phase)
        assertFalse(ending.state.isFinishEnabled)
        assertEquals(10_000L, ending.state.activeDurationMs)
        assertEquals(
            listOf(
                SessionEffect.CancelOutput(session1, ending.state.generation),
                SessionEffect.StopInput(session1),
                SessionEffect.CompleteFinishCleanup(session1),
            ),
            ending.effects,
        )

        // Second Finish in ENDING is a no-op
        val secondFinish = reducer.reduce(
            ending.state,
            SessionEvent.FinishRequested(session1, atMonotonicNs = 11_000_000_000L),
        )
        assertEquals(ending.state, secondFinish.state)
        assertTrue(secondFinish.effects.isEmpty())

        // Late step after Ending is ignored
        val lateStep = reducer.reduce(
            ending.state,
            SessionEvent.StepReceived(
                session1,
                finding.generation,
                Step(index = 9L, tNs = 10_400_000_000L, periodNs = 400_000_000L, locked = true),
            ),
        )
        assertEquals(ending.state, lateStep.state)
        assertTrue(lateStep.effects.isEmpty())
    }

    @Test
    fun demoFinishBypassesSavingAndReturnsHome() {
        val demoDraft = defaultDraft.copy(mode = SessionMode.DEMO, sourceType = StepSourceType.DEMO)
        val preparing = reducer.reduce(
            SessionState(),
            SessionEvent.StartRequested(session1, demoDraft, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state
        val finding = reducer.reduce(
            preparing,
            SessionEvent.PrepareSucceeded(session1, atMonotonicNs = 0L, atWallEpochMs = 1_000L),
        ).state
        val ending = reducer.reduce(
            finding,
            SessionEvent.FinishRequested(session1, atMonotonicNs = 5_000_000_000L),
        ).state
        val exited = reducer.reduce(ending, SessionEvent.FinishCleanupCompleted(session1))

        assertEquals(LifecyclePhase.IDLE, exited.state.phase)
        assertEquals(listOf(SessionEffect.NavigateToHome), exited.effects)
    }

    @Test
    fun deterministicFixtureUsesCumulativeRationalPeriodsAndLocksAtSeventhPeak() {
        val steps150 = DeterministicStepFixture.constantCadence(
            cadenceSpm = 150,
            startNs = 0L,
            durationNs = 4_000_000_000L,
        )
        // 150 spm => 400 ms period => 0, 400, 800, ..., 4000 ms (11 steps)
        assertEquals(11, steps150.size)
        assertEquals(400_000_000L, steps150.first().step.periodNs)
        assertFalse(steps150[5].step.locked)
        assertTrue(steps150[6].step.locked)
        assertEquals(2_400_000_000L, steps150[6].step.tNs)
        assertEquals(4_000_000_000L, steps150.last().step.tNs)

        val steps120 = DeterministicStepFixture.constantCadence(
            cadenceSpm = 120,
            startNs = 0L,
            durationNs = 3_000_000_000L,
        )
        // 120 spm => 500 ms period => 7 steps
        assertEquals(7, steps120.size)
        assertEquals(500_000_000L, steps120.first().step.periodNs)
        assertFalse(steps120[5].step.locked)
        assertTrue(steps120[6].step.locked)
    }
}

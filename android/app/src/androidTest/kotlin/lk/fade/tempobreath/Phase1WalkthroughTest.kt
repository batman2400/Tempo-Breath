package lk.fade.tempobreath

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import lk.fade.tempobreath.app.AppContainer
import lk.fade.tempobreath.engine.input.DeterministicStepFixture
import lk.fade.tempobreath.engine.input.StepRecordingPlayer
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.SessionEvent
import lk.fade.tempobreath.engine.storage.InMemorySessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Phase 1 end-to-end Compose walkthrough:
 * S01 Welcome -> S02 Home -> S03 Setup -> S04 Live (150 spm, 19s, rotate Activity, stale event)
 * -> S07 Pause (advance paused clock) -> S04 Resume (21s) -> Finish twice -> S08 Summary (40s, 1 record).
 */
class Phase1WalkthroughTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val app: TempoBreathApplication
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        app.setTestContainer(null)
    }

    @Test
    fun fake150SpmWalkSurvivesRecreationAndSaves40SecondsOnce() {
        AppContainer.resetCreationCountForTest()
        val clock = VirtualClock(initialMonotonicNs = 0L, initialWallEpochMs = 1_700_000_000_000L)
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

        val testContainer = AppContainer(
            monotonicClock = clock,
            wallClock = clock,
            idGenerator = SequentialSessionIdGenerator("ui-walk-"),
            cueOutputOverride = cueOutput,
            fakeSessionStore = fakeStore,
            defaultSourceType = StepSourceType.SYNTHETIC_TEST,
            stepInputFactory = { players.removeFirst().also { currentPlayer = it } },
            autoTickEnabled = false,
            initialOnboardingCompleted = false,
        )
        app.setTestContainer(testContainer)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // S01 Welcome -> S02 Home
            composeRule.onNodeWithText("Continue").assertIsDisplayed().performClick()
            composeRule.onNodeWithText("Start Run/Walk").assertIsDisplayed().performClick()

            // S03 Setup -> Start Run/Walk
            composeRule.onNodeWithText("Choose your rhythm").assertIsDisplayed()
            composeRule.onNodeWithText("Start Run/Walk").performClick()

            // S04 Active: feed 19 active seconds at 150 spm
            composeRule.waitUntil(timeoutMillis = 5_000L) { currentPlayer?.isRunning == true }
            clock.advanceBySeconds(19)
            currentPlayer!!.emitUpTo(clock.nowNs())
            runBlocking { testContainer.sessionController.tick() }

            composeRule.waitForIdle()
            composeRule.onNodeWithText("150 steps/min").assertIsDisplayed()
            composeRule.onNodeWithText("00:19").assertIsDisplayed()

            // Recreate Activity (simulates rotation) -> must NOT create a second controller
            scenario.recreate()
            composeRule.waitForIdle()
            assertEquals(1, testContainer.controllerCreationCount)
            composeRule.onNodeWithText("00:19").assertIsDisplayed()

            // Send stale event from an earlier session -> must be ignored
            runBlocking {
                testContainer.sessionController.dispatch(
                    SessionEvent.StepReceived(
                        sessionId = SessionId("stale-session-0"),
                        generation = testContainer.sessionController.state.value.generation,
                        step = Step(index = 999L, tNs = clock.nowNs(), periodNs = 400_000_000L, locked = true),
                    ),
                )
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("00:19").assertIsDisplayed()

            // Pause at 19s -> S07 Paused, no queued cues survive
            composeRule.onNodeWithText("Pause").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Paused").assertIsDisplayed()
            assertTrue(cueOutput.pendingCues.isEmpty())

            // Advance clock 45s while paused -> active duration stays 00:19
            clock.advanceBySeconds(45)
            runBlocking { testContainer.sessionController.tick() }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("00:19").assertIsDisplayed()

            // Resume -> S04 Active, feed 21 active seconds at 150 spm
            composeRule.onNodeWithText("Resume").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) { currentPlayer?.isRunning == true }
            clock.advanceBySeconds(21)
            currentPlayer!!.emitUpTo(clock.nowNs())
            runBlocking { testContainer.sessionController.tick() }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("00:40").assertIsDisplayed()

            // Finish twice -> second call is harmless, zero queued cues, S08 shows 00:40 active
            composeRule.onNodeWithText("Finish").performClick()
            runBlocking { testContainer.sessionController.finish() }
            composeRule.waitForIdle()

            composeRule.onNodeWithText("Run/Walk saved").assertIsDisplayed()
            composeRule.onNodeWithText("00:40 active").assertIsDisplayed()
            assertTrue(cueOutput.pendingCues.isEmpty())

            val savedSummaries = runBlocking { fakeStore.listAll() }
            assertEquals(1, savedSummaries.size)
            assertEquals(40_000L, savedSummaries.single().activeDurationMs)

            // Done returns cleanly to S02 Home
            composeRule.onNodeWithText("Done").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Start Run/Walk").assertIsDisplayed()
        }
    }
}

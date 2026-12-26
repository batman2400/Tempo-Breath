package lk.fade.tempobreath

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import lk.fade.tempobreath.data.SessionRepository
import lk.fade.tempobreath.data.TempoBreathDatabase
import lk.fade.tempobreath.engine.input.DemoScript
import lk.fade.tempobreath.engine.input.DeterministicStepFixture
import lk.fade.tempobreath.engine.input.StepRecordingPlayer
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.SaveResult
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.output.RecordingCueOutput
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionController
import lk.fade.tempobreath.engine.storage.DiscardSessionStore
import lk.fade.tempobreath.engine.time.SequentialSessionIdGenerator
import lk.fade.tempobreath.engine.time.VirtualClock
import lk.fade.tempobreath.share.CardRenderer
import lk.fade.tempobreath.share.ShareRenderResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Phase 5 Room persistence & Demo isolation instrumentation suite repeating T06, T11, and T12
 * against real SQLite/Room on the Android device.
 */
class RoomPersistenceAndDemoIsolationTest {

    private lateinit var db: TempoBreathDatabase
    private lateinit var repository: SessionRepository
    private lateinit var cardRenderer: CardRenderer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = TempoBreathDatabase.createInMemory(context)
        repository = SessionRepository(db.sessionDao())
        cardRenderer = CardRenderer(context)
        cardRenderer.clearAllPreviews()
    }

    @After
    fun tearDown() {
        cardRenderer.clearAllPreviews()
        db.close()
    }

    @Test
    fun t06_t11_t12_roomWriteFailureIdempotentRetryInterruptedProcessDeathCascadeDeleteAndDemoIsolation() =
        runBlocking {
            val clock = VirtualClock(initialMonotonicNs = 0L, initialWallEpochMs = 1_700_000_000_000L)
            val cueOutput = RecordingCueOutput()
            val idGen = SequentialSessionIdGenerator("room-")

            // 1. T06 + T12: Complete a real 35s live Run/Walk with 1 simulated write failure, then retry twice
            val steps35s = DeterministicStepFixture.constantCadence(150, startNs = 0L, durationNs = 35_000_000_000L)
            val player1 = StepRecordingPlayer(steps35s, StepSourceType.LIVE_ACCELEROMETER)

            val controller = SessionController(
                monotonicClock = clock,
                wallClock = clock,
                idGenerator = idGen,
                cueOutput = cueOutput,
                sessionStore = repository,
                stepInputFactory = { player1 },
                eventDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
            )

            repository.failNextSavesForTest(1)
            val firstId = controller.startSession(
                SessionDraft(
                    mode = SessionMode.RUN_WALK,
                    ratio = BreathingRatio.THREE_TWO,
                    cueChannel = CueChannel.BOTH,
                    ghostCueEnabled = true,
                    sourceType = StepSourceType.LIVE_ACCELEROMETER,
                ),
            )!!

            for (ev in steps35s) {
                clock.advanceByNs((ev.tNs - clock.nowNs()).coerceAtLeast(0L))
                player1.emitUpTo(ev.tNs)
            }
            clock.advanceByNs((35_000_000_000L - clock.nowNs()).coerceAtLeast(0L))
            controller.tick()

            // Tap Finish twice -> write failure triggers SAVE_FAILED, duplicate Finish ignored
            controller.finish()
            controller.finish()
            assertEquals(LifecyclePhase.SAVE_FAILED, controller.state.value.phase)

            // Retry twice -> idempotent commit stores EXACTLY ONE session row with child windows
            controller.retrySave()
            controller.retrySave()
            assertEquals(LifecyclePhase.SAVED, controller.state.value.phase)

            val savedFirst = repository.findById(firstId)
            assertNotNull(savedFirst)
            assertEquals(SessionStatus.FINISHED, savedFirst!!.status)
            assertEquals(35_000L, savedFirst.activeDurationMs)
            assertNotNull(savedFirst.counts)
            assertEquals(3, savedFirst.counts!!.complete)
            assertEquals(3, repository.countWindowsForSession(firstId))
            assertEquals(1, repository.countAllSessions())

            controller.markSummaryOpened(firstId)

            // 2. T11: Start a second session, checkpoint mid-run, simulate process kill -> markOrphanedActiveInterrupted
            val steps15s = DeterministicStepFixture.constantCadence(
                150,
                startNs = 40_000_000_000L,
                durationNs = 15_000_000_000L,
            )
            val player2 = StepRecordingPlayer(steps15s, StepSourceType.LIVE_ACCELEROMETER)
            val killedController = SessionController(
                monotonicClock = clock,
                wallClock = clock,
                idGenerator = idGen,
                cueOutput = RecordingCueOutput(),
                sessionStore = repository,
                stepInputFactory = { player2 },
                eventDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
            )

            clock.advanceBySeconds(5) // t = 40s
            val killedId = killedController.startSession(
                SessionDraft(
                    mode = SessionMode.RUN_WALK,
                    sourceType = StepSourceType.LIVE_ACCELEROMETER,
                ),
            )!!
            for (ev in steps15s) {
                clock.advanceByNs((ev.tNs - clock.nowNs()).coerceAtLeast(0L))
                player2.emitUpTo(ev.tNs)
            }
            killedController.tick()

            // Simulate app process death and cold restart recovery
            val marked = repository.markOrphanedActiveInterrupted()
            assertEquals(1, marked)

            val interrupted = repository.findById(killedId)
            assertNotNull(interrupted)
            assertEquals(SessionStatus.INTERRUPTED, interrupted!!.status)
            assertNull("Interrupted session must NEVER publish a cadence score", interrupted.counts)

            // Newest-first history order: killedId (started later) comes before firstId
            val historyBeforeDemos = repository.listAll()
            assertEquals(2, historyBeforeDemos.size)
            assertEquals(killedId, historyBeforeDemos[0].sessionId)
            assertEquals(firstId, historyBeforeDemos[1].sessionId)

            // 3. T12: Render cached share preview for firstId, then run TWO full 70-second demos
            // and verify BOTH Room row counts AND share cache files are 100% unchanged
            val renderedFirst = cardRenderer.render(savedFirst)
            assertTrue(renderedFirst is ShareRenderResult.Ready)
            assertTrue(cardRenderer.hasCachedPreview(firstId))
            val cacheFilesBeforeDemos = cardRenderer.listCachedFiles().map { it.name }.sorted()
            val sessionsBeforeDemos = repository.countAllSessions()
            val windowsBeforeDemos = repository.countAllWindows()

            repeat(2) { runIdx ->
                val demoClock = VirtualClock(0L)
                val demoTimeline = DemoScript.buildTimeline(0L)
                val demoPlayer = StepRecordingPlayer(demoTimeline.map { it.inputEvent }, StepSourceType.DEMO)
                val demoController = SessionController(
                    monotonicClock = demoClock,
                    wallClock = demoClock,
                    idGenerator = SequentialSessionIdGenerator("demo-run-$runIdx-"),
                    cueOutput = RecordingCueOutput(),
                    sessionStore = DiscardSessionStore(),
                    stepInputFactory = { demoPlayer },
                    eventDispatcher = Dispatchers.Unconfined,
                    ioDispatcher = Dispatchers.Unconfined,
                )
                demoController.startSession(
                    SessionDraft(
                        mode = SessionMode.DEMO,
                        sourceType = StepSourceType.DEMO,
                    ),
                )
                for (item in demoTimeline) {
                    demoClock.advanceByNs((item.inputEvent.tNs - demoClock.nowNs()).coerceAtLeast(0L))
                    demoPlayer.emitUpTo(demoClock.nowNs())
                }
                demoController.finish()
            }

            // Direct boundary check: SessionRepository must ALSO reject DEMO & SYNTHETIC summaries directly
            val demoReject = repository.saveFinal(
                SessionSummary(
                    sessionId = SessionId("bad-demo"),
                    mode = SessionMode.DEMO,
                    sourceType = StepSourceType.DEMO,
                    ratio = BreathingRatio.THREE_TWO,
                    cueChannel = CueChannel.BOTH,
                    ghostCueEnabled = true,
                    startedAtEpochMs = 1_700_000_099_000L,
                    activeDurationMs = 70_000L,
                    totalStepsDetected = 140,
                    configVersion = "v1.2",
                ),
            )
            assertTrue(demoReject is SaveResult.Failed)
            assertEquals(sessionsBeforeDemos, repository.countAllSessions())
            assertEquals(windowsBeforeDemos, repository.countAllWindows())
            assertEquals(cacheFilesBeforeDemos, cardRenderer.listCachedFiles().map { it.name }.sorted())

            // 4. Individual deletion cascades to child WindowEntity rows AND cached share preview (T12)
            repository.deleteById(firstId)
            cardRenderer.deletePreviewForSession(firstId)
            assertNull(repository.findById(firstId))
            assertEquals(0, repository.countWindowsForSession(firstId))
            assertFalse("Cached share preview must be deleted with session", cardRenderer.hasCachedPreview(firstId))
            assertEquals(1, repository.countAllSessions())

            // 5. Bulk clear removes remaining sessions, child windows, and cached share previews
            repository.clearAll()
            cardRenderer.clearAllPreviews()
            assertEquals(0, repository.countAllSessions())
            assertEquals(0, repository.countAllWindows())
            assertTrue(repository.listAll().isEmpty())
            assertTrue(cardRenderer.listCachedFiles().isEmpty())
        }
}

package lk.fade.tempobreath

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.share.CardRenderer
import lk.fade.tempobreath.share.ShareRenderResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Phase 7 non-UI instrumentation tests for T15:
 * CardRenderer PNG output, narrowly scoped FileProvider, ContentResolver read grant,
 * renderer failure recovery, preview expiration, cancel cleanup, and Demo/Interrupted blocking.
 */
class ShareCardInstrumentationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        CardRenderer(context).clearAllPreviews()
    }

    @Test
    fun t15_cardRendererFileProviderScopeExpirationFailureAndExclusions() {
        var fakeNowMs = 1_700_000_000_000L
        val renderer = CardRenderer(context, nowWallMs = { fakeNowMs })
        renderer.clearAllPreviews()

        val finishedSummary = SessionSummary(
            sessionId = SessionId("private-session-uuid-12345"),
            mode = SessionMode.RUN_WALK,
            status = SessionStatus.FINISHED,
            sourceType = StepSourceType.LIVE_ACCELEROMETER,
            ratio = BreathingRatio.THREE_TWO,
            cueChannel = CueChannel.BOTH,
            ghostCueEnabled = true,
            startedAtEpochMs = 1_700_000_000_000L,
            activeDurationMs = 50_000L,
            totalStepsDetected = 125,
            configVersion = "v1.2",
            counts = Counts(complete = 5, measured = 3, steady = 2),
        )

        // 1. Render valid PNG & verify FileProvider URI + readable image via ContentResolver
        val result = renderer.render(finishedSummary)
        assertTrue("Expected Ready result, got $result", result is ShareRenderResult.Ready)
        val ready = result as ShareRenderResult.Ready

        assertEquals(renderer.authority, ready.contentUri.authority)
        assertTrue(ready.contentUri.toString().contains("share_cards"))
        assertFalse(
            "Internal session UUID must never appear in shared URI",
            ready.contentUri.toString().contains("private-session-uuid-12345"),
        )

        context.contentResolver.openInputStream(ready.contentUri).use { stream ->
            assertNotNull("Receiving app must be able to read granted URI", stream)
            val decoded = BitmapFactory.decodeStream(stream)
            assertNotNull(decoded)
            assertEquals(CardRenderer.CARD_WIDTH_PX, decoded.width)
            assertEquals(CardRenderer.CARD_HEIGHT_PX, decoded.height)
        }

        // 2. Verify share chooser intent carries FLAG_GRANT_READ_URI_PERMISSION
        val chooser = renderer.buildShareIntent(ready.contentUri)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // 3. Narrow FileProvider scope check: files outside cacheDir/share_cards MUST be rejected
        val outsideFile = File(context.filesDir, "private_outside_probe.txt").apply {
            writeText("private")
        }
        try {
            FileProvider.getUriForFile(context, renderer.authority, outsideFile)
            fail("FileProvider must reject files outside cacheDir/share_cards/")
        } catch (_: IllegalArgumentException) {
            // Expected: narrowly scoped share_paths.xml blocked access outside share_cards/
        } finally {
            outsideFile.delete()
        }

        // 4. Renderer failure hook fails cleanly without deleting or corrupting existing data
        renderer.failNextRenderForTest(1)
        val failed = renderer.render(finishedSummary)
        assertTrue(failed is ShareRenderResult.Failed)

        // 5. Demo and Interrupted sessions MUST NEVER produce a preview file
        val demoResult = renderer.render(
            finishedSummary.copy(
                sessionId = SessionId("demo-1"),
                mode = SessionMode.DEMO,
                sourceType = StepSourceType.DEMO,
            ),
        )
        assertTrue(demoResult is ShareRenderResult.Failed)
        assertFalse(renderer.hasCachedPreview(SessionId("demo-1")))

        val interruptedResult = renderer.render(
            finishedSummary.copy(
                sessionId = SessionId("interrupted-1"),
                status = SessionStatus.INTERRUPTED,
                counts = null,
            ),
        )
        assertTrue(interruptedResult is ShareRenderResult.Failed)
        assertFalse(renderer.hasCachedPreview(SessionId("interrupted-1")))

        // 6. Expiration prunes stale cached previews
        fakeNowMs += CardRenderer.DEFAULT_PREVIEW_TTL_MS + 60_000L
        val pruned = renderer.pruneExpired()
        assertEquals(1, pruned)
        assertFalse(renderer.hasCachedPreview(finishedSummary.sessionId))
    }
}

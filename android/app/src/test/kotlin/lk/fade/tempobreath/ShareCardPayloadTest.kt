package lk.fade.tempobreath

import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.share.ShareCardPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 7 unit tests for S10 ShareCardPayload strict allowlist and redaction rules (T15).
 */
class ShareCardPayloadTest {

    private fun baseSummary(
        mode: SessionMode = SessionMode.RUN_WALK,
        status: SessionStatus = SessionStatus.FINISHED,
        sourceType: StepSourceType = StepSourceType.LIVE_ACCELEROMETER,
        counts: Counts? = Counts(complete = 50, measured = 40, steady = 34),
        completedTimerIntervals: Int? = null,
    ) = SessionSummary(
        sessionId = SessionId("secret-uuid-987654321"),
        mode = mode,
        status = status,
        sourceType = sourceType,
        ratio = BreathingRatio.THREE_TWO,
        cueChannel = CueChannel.BOTH,
        ghostCueEnabled = true,
        startedAtEpochMs = 1_767_225_600_000L, // 2026-01-01
        activeDurationMs = 500_000L, // 08:20
        totalStepsDetected = 1250,
        configVersion = "v1.2-secret",
        counts = counts,
        completedTimerIntervals = completedTimerIntervals,
    )

    @Test
    fun finishedRunWalkNormal_includesAllowlistAndOmitsPrivateFields() {
        val summary = baseSummary()
        val payload = ShareCardPayload.fromSummary(summary)
        assertNotNull(payload)
        val text = payload!!.allRenderedText()

        assertEquals("Run/Walk", payload.modeLabel)
        assertEquals("08:20 active", payload.activeDurationLabel)
        assertTrue(text.contains("85%"))
        assertTrue(text.contains("34 of 40 measured steady"))
        assertTrue(text.contains("80%"))
        assertTrue(text.contains("40 of 50 measured"))
        assertTrue(text.contains("cannot sense breathing"))

        // Strict non-leakage checks
        assertFalse(text.contains("secret-uuid"))
        assertFalse(text.contains("987654321"))
        assertFalse(text.contains("1767225600"))
        assertFalse(text.contains("2026"))
        assertFalse(text.contains("v1.2-secret"))
        assertFalse(text.contains("Both"))
        assertFalse(text.contains("1250"))
    }

    @Test
    fun limitedSignal_withholdsStabilityPercentageAndShowsCounts() {
        val payload = ShareCardPayload.fromSummary(
            baseSummary(counts = Counts(complete = 30, measured = 10, steady = 9)),
        )
        assertNotNull(payload)
        val text = payload!!.allRenderedText()
        assertTrue(text.contains("33% coverage"))
        assertTrue(text.contains("10 of 30 measured"))
        assertFalse("Stability 90% must be withheld below 60% coverage", text.contains("90%"))
    }

    @Test
    fun insufficientSignalAndTooShort_formatHonestly() {
        val insufficient = ShareCardPayload.fromSummary(
            baseSummary(counts = Counts(complete = 6, measured = 0, steady = 0)),
        )!!
        assertTrue(insufficient.allRenderedText().contains("Insufficient signal"))
        assertTrue(insufficient.allRenderedText().contains("0 of 6 measured"))

        val tooShort = ShareCardPayload.fromSummary(
            baseSummary(counts = Counts(complete = 0, measured = 0, steady = 0)),
        )!!
        assertTrue(tooShort.allRenderedText().contains("Too short to measure"))
    }

    @Test
    fun gymAndRecovery_reportTimerCountsOnlyWithoutCadence() {
        val gym = ShareCardPayload.fromSummary(
            baseSummary(mode = SessionMode.GYM, counts = null, completedTimerIntervals = 8),
        )!!
        assertEquals("Gym", gym.modeLabel)
        assertTrue(gym.allRenderedText().contains("8"))
        assertFalse(gym.allRenderedText().contains("Cadence"))

        val recovery = ShareCardPayload.fromSummary(
            baseSummary(mode = SessionMode.RECOVERY, counts = null, completedTimerIntervals = 6),
        )!!
        assertEquals("Recovery", recovery.modeLabel)
        assertTrue(recovery.allRenderedText().contains("6 of 6"))
        assertFalse(recovery.allRenderedText().contains("Cadence"))
    }

    @Test
    fun demoSyntheticInterruptedAndActiveRecords_areStrictlyRejected() {
        assertNull(ShareCardPayload.fromSummary(baseSummary(mode = SessionMode.DEMO)))
        assertNull(ShareCardPayload.fromSummary(baseSummary(sourceType = StepSourceType.DEMO)))
        assertNull(ShareCardPayload.fromSummary(baseSummary(sourceType = StepSourceType.SYNTHETIC_TEST)))
        assertNull(ShareCardPayload.fromSummary(baseSummary(status = SessionStatus.INTERRUPTED)))
        assertNull(ShareCardPayload.fromSummary(baseSummary(status = SessionStatus.ACTIVE)))
    }
}

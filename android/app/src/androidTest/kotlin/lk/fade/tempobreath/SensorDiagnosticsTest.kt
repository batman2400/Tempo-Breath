package lk.fade.tempobreath

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Phase 2 device instrumentation check: opens debug Sensor Diagnostics on the real device,
 * starts the live accelerometer listener, verifies samples arrive, and verifies clean detach on Stop.
 */
class SensorDiagnosticsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun debugSensorDiagnosticsReceivesLiveSamplesAndDetachesOnStop() {
        val app = ApplicationProvider.getApplicationContext<TempoBreathApplication>()
        val source = app.container.accelerometerSource

        // Move past S01 Welcome if shown
        val continueNodes = composeRule.onAllNodes(
            androidx.compose.ui.test.hasText("Continue"),
        ).fetchSemanticsNodes()
        if (continueNodes.isNotEmpty()) {
            composeRule.onNodeWithText("Continue").performClick()
        }

        composeRule.onNodeWithText("Debug: Sensor diagnostics").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Sensor diagnostics").assertIsDisplayed()

        assertTrue("Expected physical/emulator accelerometer sensor", source.hasAccelerometer)

        composeRule.onNodeWithText("Start sensor").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            source.diagnostics.value.isRunning &&
                source.diagnostics.value.detector.totalSamplesReceived >= 10L
        }

        val snapshotWhileRunning = source.diagnostics.value
        assertTrue(snapshotWhileRunning.isRunning)
        assertTrue(
            "Expected live accelerometer samples, got ${snapshotWhileRunning.detector.totalSamplesReceived}",
            snapshotWhileRunning.detector.totalSamplesReceived >= 10L,
        )

        composeRule.onNodeWithText("Stop sensor").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse("Listener must detach immediately on Stop", source.diagnostics.value.isRunning)
    }
}

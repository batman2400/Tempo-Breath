package lk.fade.tempobreath

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import lk.fade.tempobreath.engine.cues.GhostDensity
import lk.fade.tempobreath.engine.cues.GhostGateState
import lk.fade.tempobreath.engine.cues.PhaseTrackerState
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.output.OutputReadiness
import lk.fade.tempobreath.ui.screens.PausedScreen
import lk.fade.tempobreath.ui.screens.RunSetupScreen
import lk.fade.tempobreath.ui.screens.RunWorkoutScreen
import lk.fade.tempobreath.ui.screens.SummaryScreen
import lk.fade.tempobreath.ui.theme.TempoBreathTheme
import org.junit.Rule
import org.junit.Test

/**
 * Phase 7 Compose accessibility & sharing UI tests covering T15 (Interrupted hides share button)
 * and T16 (200% font scale, reduced motion, muted device warning, interrupted route pause,
 * and phase text equivalents independent of color).
 */
class Phase7SharingAndAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun t16_200PercentFontReducedMotionKeepsPhaseTextAndPauseFinishReachable() {
        val activeState = SessionState(
            sessionId = SessionId("a11y-run"),
            phase = LifecyclePhase.GUIDING,
            draft = SessionDraft(
                mode = SessionMode.RUN_WALK,
                ratio = BreathingRatio.THREE_TWO,
                cueChannel = CueChannel.BOTH,
                ghostCueEnabled = true,
            ),
            accumulatedActiveNs = 95_000_000_000L,
            currentCadenceSpm = 150,
            phaseTracker = PhaseTrackerState(
                activeRatio = BreathingRatio.THREE_TWO,
                currentPhase = Phase.INHALE,
                stepInPhase = 2,
                totalStepsInPhase = 3,
            ),
            ghostGate = GhostGateState(
                fadingEnabled = true,
                density = GhostDensity.ONE_IN_TWO,
                playCurrentCycle = false,
            ),
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                RunWorkoutScreen(
                    state = activeState,
                    onSelectRatio = {},
                    onRequestFullCues = {},
                    onEnableGhostCue = {},
                    onPause = {},
                    onFinish = {},
                    onRetrySave = {},
                    onConfirmDiscard = {},
                    reducedMotion = true,
                )
            }
        }

        // Primary stop/pause controls remain pinned & visible even at 200% font scale
        composeRule.onNodeWithText("Pause").assertIsDisplayed()
        composeRule.onNodeWithText("Finish").assertIsDisplayed()
        // Phase has an explicit text equivalent independent of color
        composeRule.onNodeWithText("↑ Inhale", substring = true).assertIsDisplayed()
    }

    @Test
    fun t16_mutedAudioSurfacesExplicitWarningWithoutSilentFailure() {
        composeRule.setContent {
            TempoBreathTheme {
                RunSetupScreen(
                    draft = SessionDraft(cueChannel = CueChannel.AUDIO),
                    outputReadiness = OutputReadiness(
                        audioReady = true,
                        hapticAvailable = true,
                        isAudioMuted = true,
                        audioRouteLabel = "Phone speaker",
                    ),
                    isStartDisabled = false,
                    attentionReason = null,
                    onSelectRatio = {},
                    onSelectChannel = {},
                    onToggleGhostCue = {},
                    onTogglePreview = {},
                    onStart = {},
                    onContinueWithoutNotifications = {},
                    onOpenSettings = {},
                    onBack = {},
                    onDismissAttention = {},
                )
            }
        }
        composeRule.onNodeWithText("Media volume is muted. Raise volume or choose Haptic.")
            .assertIsDisplayed()
    }

    @Test
    fun t16_interruptedRoutePauseExplainsReasonAndOffersResumeOrFinish() {
        val pausedState = SessionState(
            sessionId = SessionId("route-loss-1"),
            phase = LifecyclePhase.PAUSED,
            pauseReason = PauseReason.ROUTE_LOST,
            accumulatedActiveNs = 45_000_000_000L,
        )
        composeRule.setContent {
            TempoBreathTheme {
                PausedScreen(
                    state = pausedState,
                    audioRouteLabel = "Phone speaker",
                    onResume = {},
                    onFinish = {},
                    onRetrySave = {},
                    onConfirmDiscard = {},
                )
            }
        }
        composeRule.onNodeWithText("Headphones disconnected").assertIsDisplayed()
        composeRule.onNodeWithText("Resume").assertIsDisplayed()
        composeRule.onNodeWithText("Finish").assertIsDisplayed()
    }

    @Test
    fun t15_interruptedSummaryHidesPreviewShareCardButton() {
        val interrupted = SessionSummary(
            sessionId = SessionId("interrupted-ui-1"),
            mode = SessionMode.RUN_WALK,
            status = SessionStatus.INTERRUPTED,
            sourceType = StepSourceType.LIVE_ACCELEROMETER,
            ratio = BreathingRatio.THREE_TWO,
            cueChannel = CueChannel.BOTH,
            ghostCueEnabled = true,
            startedAtEpochMs = 1_700_000_000_000L,
            activeDurationMs = 20_000L,
            totalStepsDetected = 50,
            configVersion = "v1.2",
            counts = null,
        )
        composeRule.setContent {
            TempoBreathTheme {
                SummaryScreen(
                    summary = interrupted,
                    loadFailed = false,
                    onPreviewShare = {},
                    onDelete = {},
                    onDone = {},
                )
            }
        }
        composeRule.onNodeWithText("Run/Walk interrupted").assertIsDisplayed()
        composeRule.onNodeWithText("Preview share card").assertDoesNotExist()
    }
}

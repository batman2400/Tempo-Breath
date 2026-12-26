package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.GymConfig
import lk.fade.tempobreath.engine.model.GymEffort
import lk.fade.tempobreath.engine.model.GymExercise
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.output.OutputReadiness
import lk.fade.tempobreath.ui.theme.TempoBreathTheme
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S05 · Gym setup.
 * Curl/Squat, 1-5 s Lower/Lift, 1-20 intervals, defaults to 3 s / 2 s / 8 intervals / Unsure / tempo only.
 * Optional breathing cues enabled ONLY on explicit Moderate opt-in; never persisted across sets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GymSetupScreen(
    config: GymConfig,
    cueChannel: CueChannel,
    outputReadiness: OutputReadiness,
    isStartDisabled: Boolean,
    attentionReason: AttentionReason?,
    onSelectExercise: (GymExercise) -> Unit,
    onChangeLower: (Int) -> Unit,
    onChangeLift: (Int) -> Unit,
    onChangeIntervals: (Int) -> Unit,
    onSelectEffort: (GymEffort) -> Unit,
    onToggleBreathingOptIn: (Boolean) -> Unit,
    onSelectChannel: (CueChannel) -> Unit,
    onTogglePreview: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    onDismissAttention: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalSeconds = config.totalIntervals * (config.lowerSeconds + config.liftSeconds)

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("‹ Back", style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    text = "Gym tempo timer",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (attentionReason != null) {
                    AttentionBannerCard(
                        reason = attentionReason,
                        onRetry = onStart,
                        onDismiss = onDismissAttention,
                    )
                }

                // Exercise template (Curl / Squat only in v1)
                SportCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "EXERCISE",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GymExercise.entries.forEach { ex ->
                                SportOptionPill(
                                    label = ex.displayName,
                                    selected = config.exercise == ex,
                                    onClick = { onSelectExercise(ex) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Timing controls with live SegmentedBreathArc tempo dial
                SportCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "TEMPO CADENCE",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${formatDurationMmSs(totalSeconds * 1_000L)} total",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            SegmentedBreathArc(
                                firstPhaseSegments = config.lowerSeconds,
                                secondPhaseSegments = config.liftSeconds,
                                isFirstPhaseActive = true,
                                activeStepInPhase = 0,
                                firstPhaseColor = MaterialTheme.colorScheme.secondary,
                                secondPhaseColor = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                                size = 76.dp,
                                strokeWidth = 6.dp,
                            ) {
                                Text(
                                    text = "${config.lowerSeconds}:${config.liftSeconds}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        SportStepperRow(
                            label = "Lower",
                            valueText = "${config.lowerSeconds} s",
                            canDecrement = config.lowerSeconds > 1,
                            canIncrement = config.lowerSeconds < 5,
                            onDecrement = { onChangeLower(config.lowerSeconds - 1) },
                            onIncrement = { onChangeLower(config.lowerSeconds + 1) },
                        )
                        SportStepperRow(
                            label = "Lift",
                            valueText = "${config.liftSeconds} s",
                            canDecrement = config.liftSeconds > 1,
                            canIncrement = config.liftSeconds < 5,
                            onDecrement = { onChangeLift(config.liftSeconds - 1) },
                            onIncrement = { onChangeLift(config.liftSeconds + 1) },
                        )
                        SportStepperRow(
                            label = "Intervals",
                            valueText = "${config.totalIntervals}",
                            canDecrement = config.totalIntervals > 1,
                            canIncrement = config.totalIntervals < 20,
                            onDecrement = { onChangeIntervals(config.totalIntervals - 1) },
                            onIncrement = { onChangeIntervals(config.totalIntervals + 1) },
                        )
                    }
                }

                // Effort & optional Moderate breathing opt-in (defaults Unsure / Tempo only)
                SportCard(
                    accentColor = if (!config.breathingEnabled) MaterialTheme.colorScheme.tertiary else null,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "EFFORT LEVEL",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SportPillBadge(
                                text = if (config.breathingEnabled) "BREATH OPT-IN" else "TEMPO ONLY",
                                containerColor = if (config.breathingEnabled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                                },
                                contentColor = if (config.breathingEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(GymEffort.UNSURE, GymEffort.MODERATE, GymEffort.HEAVY).forEach { effort ->
                                SportOptionPill(
                                    label = effort.displayName,
                                    selected = config.effort == effort,
                                    onClick = { onSelectEffort(effort) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        val breathSwitchEnabled = config.effort == GymEffort.MODERATE
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Optional breathing cues",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (breathSwitchEnabled && config.breathingOptIn) {
                                        "Pairs Lower with In and Lift with Out. Switch to Tempo only anytime."
                                    } else {
                                        "Tempo only. Follow the movement timer."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = config.breathingEnabled,
                                enabled = breathSwitchEnabled,
                                onCheckedChange = onToggleBreathingOptIn,
                            )
                        }
                    }
                }

                // Cue channel + preview
                SportCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "CUE OUTPUT",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (cueChannel == CueChannel.AUDIO || cueChannel == CueChannel.BOTH) {
                                SportPillBadge(
                                    text = outputReadiness.audioRouteLabel,
                                    containerColor = MaterialTheme.colorScheme.background,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    dotColor = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CueChannel.entries.forEach { ch ->
                                SportOptionPill(
                                    label = ch.displayName,
                                    selected = cueChannel == ch,
                                    enabled = outputReadiness.isChannelSupported(ch),
                                    onClick = { onSelectChannel(ch) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (!outputReadiness.hapticAvailable) {
                            Text(
                                text = "Haptic unavailable on this device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        if ((cueChannel == CueChannel.AUDIO || cueChannel == CueChannel.BOTH) &&
                            outputReadiness.isAudioMuted
                        ) {
                            Text(
                                text = "Media volume is muted. Raise volume or choose Haptic.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        OutlinedButton(
                            onClick = onTogglePreview,
                            enabled = outputReadiness.isChannelSupported(cueChannel),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(24.dp),
                        ) {
                            Text(
                                text = if (outputReadiness.isPreviewPlaying) "Stop preview" else "Preview cues",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SportPillBadge(
                        text = "Keep screen open",
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SportPillBadge(
                        text = "No motion sensor needed",
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = onStart,
                enabled = !isStartDisabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp),
                shape = RoundedCornerShape(28.dp),
            ) {
                Text(
                    text = "Start Gym",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/**
 * S05 · Active Gym Timer cockpit HUD.
 * Auto-pauses on ON_STOP (background/lock). Displays permanent Tempo only label when active.
 * Switching to Tempo only is immediate and irreversible within this set.
 */
@Composable
fun GymTimerScreen(
    state: SessionState,
    onSwitchToTempoOnly: () -> Unit,
    onPause: (PauseReason) -> Unit,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    onConfirmDiscard: () -> Unit,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showDiscardDialog by remember { mutableStateOf(false) }
    val timer = state.timerState
    val gymConfig = timer?.gymConfig ?: state.draft.gymConfig

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (state.phase == LifecyclePhase.TIMING) {
            onPause(PauseReason.APP_BACKGROUNDED)
        }
    }

    TempoBreathTheme(darkTheme = true) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = Color.Transparent,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(SportSurfaces.CockpitTop, SportSurfaces.CockpitBottom),
                        ),
                    )
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (timer == null || !timer.breathingActive) {
                    SyntheticTestBanner(
                        text = "TEMPO ONLY · Follow the movement timer",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = gymConfig?.exercise?.displayName ?: "Gym",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (timer != null) {
                            SportPillBadge(
                                text = "Interval ${timer.currentInterval} of ${timer.totalIntervals}",
                                containerColor = TempoColors.DarkSurface,
                                contentColor = TempoColors.DarkSecondaryText,
                            )
                        }
                    }
                    Text(
                        text = formatDurationMmSs(state.activeDurationMs),
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (state.phase == LifecyclePhase.SAVE_FAILED) {
                        SaveFailedRetryPanel(
                            activeDurationMs = state.activeDurationMs,
                            onRetrySave = onRetrySave,
                            onRequestDiscard = { showDiscardDialog = true },
                        )
                    } else if (timer != null) {
                        val lowerSec = gymConfig?.lowerSeconds ?: 3
                        val liftSec = gymConfig?.liftSeconds ?: 2
                        val currentPhaseTotal = if (timer.isFirstHalf) lowerSec else liftSec
                        val remainingSec = timer.remainingSecondsCeil.coerceIn(0, currentPhaseTotal)
                        val elapsedSec = (currentPhaseTotal - remainingSec + 1).coerceIn(1, currentPhaseTotal)
                        val movementWord = if (timer.isFirstHalf) "Lower" else "Lift"
                        val phaseColor = if (timer.isFirstHalf) TempoColors.DarkInhale else TempoColors.DarkExhale

                        SportCard(
                            modifier = Modifier.semantics(mergeDescendants = true) {},
                            containerColor = TempoColors.DarkSurface.copy(alpha = 0.72f),
                            accentColor = phaseColor,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SegmentedBreathArc(
                                    firstPhaseSegments = lowerSec,
                                    secondPhaseSegments = liftSec,
                                    isFirstPhaseActive = timer.isFirstHalf,
                                    activeStepInPhase = elapsedSec,
                                    firstPhaseColor = TempoColors.DarkInhale,
                                    secondPhaseColor = TempoColors.DarkExhale,
                                    size = 240.dp,
                                    strokeWidth = 15.dp,
                                    reducedMotion = reducedMotion,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = movementWord,
                                            style = MaterialTheme.typography.displayMedium,
                                            color = phaseColor,
                                            textAlign = TextAlign.Center,
                                        )
                                        // Show breath mapping ONLY while Moderate opt-in is active; NEVER in tempo-only!
                                        if (timer.breathingActive && !timer.tempoOnlyLocked) {
                                            Text(
                                                text = if (timer.isFirstHalf) "↑ Inhale" else "↓ Exhale",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = phaseColor,
                                            )
                                        }
                                        Text(
                                            text = "${timer.remainingSecondsCeil} s",
                                            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                            color = TempoColors.DarkPrimaryText,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Irreversible Tempo only safety override shown ONLY while breathing is active
                    if (timer != null && timer.breathingActive && !timer.tempoOnlyLocked) {
                        OutlinedButton(
                            onClick = onSwitchToTempoOnly,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.5.dp, TempoColors.DarkAttention),
                        ) {
                            Text(
                                text = "Tempo only (stop breath prompts)",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = TempoColors.DarkAttention,
                            )
                        }
                    }
                }

                // Pinned athletic bottom Pause / Finish controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val pauseEnabled = state.phase == LifecyclePhase.TIMING
                    OutlinedButton(
                        onClick = { onPause(PauseReason.USER_PAUSED) },
                        enabled = pauseEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 58.dp),
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(
                            1.5.dp,
                            TempoColors.DarkSecondaryText.copy(alpha = if (pauseEnabled) 0.55f else 0.2f),
                        ),
                    ) {
                        Text(
                            text = "Pause",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = TempoColors.DarkPrimaryText,
                        )
                    }
                    Button(
                        onClick = onFinish,
                        enabled = state.isFinishEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 58.dp),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TempoColors.DarkInhale,
                            contentColor = TempoColors.DarkBackground,
                        ),
                    ) {
                        Text(
                            text = "Finish",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }

            if (showDiscardDialog) {
                ConfirmDiscardDialog(
                    onConfirm = {
                        showDiscardDialog = false
                        onConfirmDiscard()
                    },
                    onDismiss = { showDiscardDialog = false },
                )
            }
        }
    }
}

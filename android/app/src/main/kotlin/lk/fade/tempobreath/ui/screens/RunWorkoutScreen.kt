package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.ui.theme.TempoBreathTheme
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S04 · Active Run/Walk cockpit HUD (always calm dark high-contrast palette per ui-ux.md).
 * Centerpiece SegmentedBreathArc (discrete step segments, never a breathing waveform).
 * Pause and Finish remain pinned above the system gesture area.
 */
@Composable
fun RunWorkoutScreen(
    state: SessionState,
    onSelectRatio: (BreathingRatio) -> Unit,
    onRequestFullCues: () -> Unit,
    onEnableGhostCue: () -> Unit,
    onPause: () -> Unit,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    onConfirmDiscard: () -> Unit,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }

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
                if (state.isSynthetic) {
                    SyntheticTestBanner(text = stringResource(R.string.synthetic_banner))
                }

                // Cockpit Header: Mode + active chronograph
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Run/Walk",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )
                        SportPillBadge(
                            text = if (state.ghostFadingEnabled) {
                                "Ghost Cue · ${state.ghostDensity.label}"
                            } else {
                                "Ghost Cue · Off"
                            },
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = if (state.ghostFadingEnabled) {
                                TempoColors.DarkInhale
                            } else {
                                TempoColors.DarkSecondaryText
                            },
                            dotColor = if (state.ghostFadingEnabled) {
                                TempoColors.DarkInhale
                            } else {
                                TempoColors.DarkSecondaryText
                            },
                        )
                    }
                    Text(
                        text = formatDurationMmSs(state.activeDurationMs),
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                // Scrollable middle cockpit content so Pause & Finish stay pinned on 320 dp / 200% font
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Telemetry strip: live cadence + active/pending pattern
                    SportCard(
                        containerColor = TempoColors.DarkSurface.copy(alpha = 0.82f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "CADENCE",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TempoColors.DarkSecondaryText,
                                )
                                val cadenceLabel = state.currentCadenceSpm?.let { "$it steps/min" } ?: "—"
                                Text(
                                    text = cadenceLabel,
                                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                    color = TempoColors.DarkPrimaryText,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "PATTERN",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TempoColors.DarkSecondaryText,
                                )
                                val patternText = state.pendingRatio?.let { pending ->
                                    "${state.activeRatio.label} → ${pending.label}"
                                } ?: state.activeRatio.label
                                SportPillBadge(
                                    text = patternText,
                                    containerColor = if (state.pendingRatio != null) {
                                        TempoColors.DarkAttention.copy(alpha = 0.2f)
                                    } else {
                                        TempoColors.DarkBackground
                                    },
                                    contentColor = if (state.pendingRatio != null) {
                                        TempoColors.DarkAttention
                                    } else {
                                        TempoColors.DarkPrimaryText
                                    },
                                )
                            }
                        }
                    }

                    state.pendingRatio?.let { pending ->
                        Text(
                            text = "${state.activeRatio.label} → ${pending.label} at next inhale",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TempoColors.DarkAttention,
                        )
                    }

                    if (state.phase == LifecyclePhase.SAVE_FAILED) {
                        SaveFailedRetryPanel(
                            activeDurationMs = state.activeDurationMs,
                            onRetrySave = onRetrySave,
                            onRequestDiscard = { showDiscardDialog = true },
                        )
                    } else {
                        RunArcHudCard(
                            state = state,
                            reducedMotion = reducedMotion,
                        )
                    }

                    // Mid-session controls: Full cues / Enable Ghost Cue + Pattern (T03, T08)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val controlsEnabled =
                            state.phase == LifecyclePhase.FINDING || state.phase == LifecyclePhase.GUIDING
                        OutlinedButton(
                            onClick = if (state.ghostFadingEnabled) onRequestFullCues else onEnableGhostCue,
                            enabled = controlsEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(
                                1.dp,
                                TempoColors.DarkSecondaryText.copy(alpha = if (controlsEnabled) 0.4f else 0.15f),
                            ),
                        ) {
                            Text(
                                text = if (state.ghostFadingEnabled) "Full cues" else "Enable Ghost Cue",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                        OutlinedButton(
                            onClick = { showPatternDialog = true },
                            enabled = controlsEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(
                                1.dp,
                                TempoColors.DarkSecondaryText.copy(alpha = if (controlsEnabled) 0.4f else 0.15f),
                            ),
                        ) {
                            Text(
                                text = "Pattern",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }

                // Pinned athletic bottom controls (min 58 dp height, high contrast)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val pauseEnabled = state.phase == LifecyclePhase.FINDING || state.phase == LifecyclePhase.GUIDING
                    OutlinedButton(
                        onClick = onPause,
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
                            text = if (state.phase == LifecyclePhase.SAVING) "Saving…" else "Finish",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }

            if (showPatternDialog) {
                AlertDialog(
                    onDismissRequest = { showPatternDialog = false },
                    title = {
                        Text(
                            text = "Change pattern",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Applies on your next inhale.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            BreathingRatio.entries.forEach { ratio ->
                                val selected = (state.pendingRatio ?: state.activeRatio) == ratio
                                SportOptionPill(
                                    label = if (selected) {
                                        "${ratio.label} · Selected"
                                    } else {
                                        "${ratio.label} · ${ratio.description}"
                                    },
                                    selected = selected,
                                    onClick = {
                                        onSelectRatio(ratio)
                                        showPatternDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showPatternDialog = false }) {
                            Text("Cancel")
                        }
                    },
                )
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

@Composable
private fun RunArcHudCard(
    state: SessionState,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    SportCard(
        modifier = modifier.semantics(mergeDescendants = true) {},
        containerColor = TempoColors.DarkSurface.copy(alpha = 0.72f),
        accentColor = when {
            state.phase == LifecyclePhase.FINDING && state.lastSignalLossReason != null -> TempoColors.DarkAttention
            state.phase == LifecyclePhase.GUIDING && state.currentCuePhase == Phase.INHALE -> TempoColors.DarkInhale
            state.phase == LifecyclePhase.GUIDING -> TempoColors.DarkExhale
            else -> null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.phase) {
                LifecyclePhase.GUIDING -> {
                    if (state.isQuietCycle) {
                        SportPillBadge(
                            text = "Quiet cycle · ${state.ghostDensity.label}",
                            containerColor = TempoColors.DarkAttention.copy(alpha = 0.22f),
                            contentColor = TempoColors.DarkAttention,
                            dotColor = TempoColors.DarkAttention,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    val isInhale = state.currentCuePhase == Phase.INHALE
                    val phaseColor = if (isInhale) TempoColors.DarkInhale else TempoColors.DarkExhale
                    val totalInPhase = state.totalStepsInPhase ?: state.activeRatio.inhaleSteps
                    val currentStep = state.stepInPhase ?: 1

                    SegmentedBreathArc(
                        firstPhaseSegments = state.activeRatio.inhaleSteps,
                        secondPhaseSegments = state.activeRatio.exhaleSteps,
                        isFirstPhaseActive = isInhale,
                        activeStepInPhase = currentStep,
                        firstPhaseColor = TempoColors.DarkInhale,
                        secondPhaseColor = TempoColors.DarkExhale,
                        size = 240.dp,
                        strokeWidth = 15.dp,
                        reducedMotion = reducedMotion,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (isInhale) "↑ Inhale" else "↓ Exhale",
                                style = MaterialTheme.typography.displayMedium,
                                color = phaseColor,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Step $currentStep of $totalInPhase",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TempoColors.DarkPrimaryText,
                            )
                        }
                    }
                }

                LifecyclePhase.FINDING -> {
                    val signalWasLost = state.lastSignalLossReason != null
                    SegmentedBreathArc(
                        firstPhaseSegments = state.activeRatio.inhaleSteps,
                        secondPhaseSegments = state.activeRatio.exhaleSteps,
                        isFirstPhaseActive = true,
                        activeStepInPhase = 0,
                        firstPhaseColor = if (signalWasLost) TempoColors.DarkAttention else TempoColors.DarkInhale,
                        secondPhaseColor = if (signalWasLost) TempoColors.DarkAttention else TempoColors.DarkExhale,
                        size = 200.dp,
                        strokeWidth = 12.dp,
                        reducedMotion = reducedMotion,
                    ) {
                        Text(
                            text = if (signalWasLost) "HOLD" else "SYNC",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (signalWasLost) TempoColors.DarkAttention else TempoColors.DarkInhale,
                        )
                    }
                    Text(
                        text = if (signalWasLost) "Steps unclear. Cues are off." else "Finding your rhythm",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (signalWasLost) TempoColors.DarkAttention else TempoColors.DarkPrimaryText,
                        textAlign = TextAlign.Center,
                        modifier = if (signalWasLost) {
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        } else {
                            Modifier
                        },
                    )
                    Text(
                        text = if (signalWasLost) {
                            "Check that your phone is secure."
                        } else {
                            "Walk naturally with your phone in a front pocket."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = TempoColors.DarkSecondaryText,
                        textAlign = TextAlign.Center,
                    )
                }

                LifecyclePhase.ENDING, LifecyclePhase.SAVING -> {
                    Text(
                        text = "Finishing session…",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = TempoColors.DarkPrimaryText,
                    )
                }

                else -> {
                    Text(
                        text = "Preparing session…",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = TempoColors.DarkPrimaryText,
                    )
                }
            }
        }
    }
}

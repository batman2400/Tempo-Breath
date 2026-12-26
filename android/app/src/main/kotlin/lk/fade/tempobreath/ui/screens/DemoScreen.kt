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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.session.DemoStagePhase
import lk.fade.tempobreath.session.DemoUiState
import lk.fade.tempobreath.ui.theme.TempoBreathTheme
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S13 · Isolated Stage Simulator (70-second 3:2 demo with Ghost Cue).
 *
 * Guardrails (ui-ux.md & app-flow.md):
 * - Persistent amber "DEMO SIMULATOR ACTIVE" banner on EVERY surface (ready, playing, paused, finished).
 * - Pauses automatically when app leaves foreground (ON_STOP).
 * - Disables saving, sharing, and motion permission requests; leaves zero persistent trace.
 */
@Composable
fun DemoScreen(
    state: DemoUiState,
    onPlay: () -> Unit,
    onPause: (PauseReason) -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (state.stagePhase == DemoStagePhase.PLAYING) {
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
                // Persistent amber simulator banner on every state (ready, active, paused, finished)
                SyntheticTestBanner(text = "DEMO SIMULATOR ACTIVE · Synthetic steps · Not saved or shared")

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Stage demo (3:2)",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "${formatDurationMmSs(state.elapsedMs)} / ${formatDurationMmSs(state.totalDurationMs)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                    // Stage & synthetic cadence strip
                    SportCard(
                        containerColor = TempoColors.DarkSurface.copy(alpha = 0.82f),
                        accentColor = TempoColors.DarkAttention,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SportPillBadge(
                                text = state.stageLabel,
                                containerColor = TempoColors.DarkAttention.copy(alpha = 0.2f),
                                contentColor = TempoColors.DarkAttention,
                                dotColor = TempoColors.DarkAttention,
                            )
                            val cadenceText = state.cadenceSpm?.let { "$it steps/min (synthetic)" } ?: "—"
                            Text(
                                text = cadenceText,
                                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                color = TempoColors.DarkPrimaryText,
                            )
                        }
                    }

                    // Center SegmentedBreathArc HUD card
                    SportCard(
                        modifier = Modifier.semantics(mergeDescendants = true) {},
                        containerColor = TempoColors.DarkSurface.copy(alpha = 0.72f),
                        accentColor = when {
                            state.signalLost -> TempoColors.DarkAttention
                            state.cuePhase == Phase.INHALE -> TempoColors.DarkInhale
                            state.cuePhase == Phase.EXHALE -> TempoColors.DarkExhale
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
                            when {
                                state.stagePhase == DemoStagePhase.READY -> {
                                    SegmentedBreathArc(
                                        firstPhaseSegments = 3,
                                        secondPhaseSegments = 2,
                                        isFirstPhaseActive = true,
                                        activeStepInPhase = 0,
                                        firstPhaseColor = TempoColors.DarkInhale,
                                        secondPhaseColor = TempoColors.DarkExhale,
                                        size = 180.dp,
                                        strokeWidth = 12.dp,
                                        reducedMotion = reducedMotion,
                                    ) {
                                        Text(
                                            text = "3:2",
                                            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                            color = TempoColors.DarkPrimaryText,
                                        )
                                    }
                                    Text(
                                        text = "Press Play to start",
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TempoColors.DarkPrimaryText,
                                    )
                                    Text(
                                        text = "70-second script: 120 spm (30 s) → 150 spm (20 s) → 5 s signal loss → 120 spm relock (15 s). Uses the live phase & Ghost Cue engine with zero saved data.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TempoColors.DarkSecondaryText,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                state.stagePhase == DemoStagePhase.PAUSED -> {
                                    Text(
                                        text = "Demo paused",
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TempoColors.DarkAttention,
                                    )
                                    Text(
                                        text = "Press Resume to continue or Restart from 00:00.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TempoColors.DarkSecondaryText,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                state.stagePhase == DemoStagePhase.FINISHED -> {
                                    SportPillBadge(
                                        text = "ZERO TRACE VERIFIED",
                                        containerColor = TempoColors.DarkInhale.copy(alpha = 0.18f),
                                        contentColor = TempoColors.DarkInhale,
                                        dotColor = TempoColors.DarkInhale,
                                    )
                                    Text(
                                        text = "Demo finished",
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TempoColors.DarkInhale,
                                    )
                                    Text(
                                        text = "Nothing was saved to History and no motion permissions were used.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TempoColors.DarkSecondaryText,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                state.signalLost -> {
                                    SegmentedBreathArc(
                                        firstPhaseSegments = 3,
                                        secondPhaseSegments = 2,
                                        isFirstPhaseActive = true,
                                        activeStepInPhase = 0,
                                        firstPhaseColor = TempoColors.DarkAttention,
                                        secondPhaseColor = TempoColors.DarkAttention,
                                        size = 180.dp,
                                        strokeWidth = 12.dp,
                                        reducedMotion = reducedMotion,
                                    ) {
                                        Text(
                                            text = "HOLD",
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = TempoColors.DarkAttention,
                                        )
                                    }
                                    Text(
                                        text = "Steps unclear. Cues are off.",
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TempoColors.DarkAttention,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = "Simulated 5-second signal drop — waiting for 6 fresh intervals to relock.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TempoColors.DarkSecondaryText,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                state.cuePhase != null -> {
                                    if (state.isQuietCycle) {
                                        SportPillBadge(
                                            text = "Quiet cycle · ${state.ghostDensity.label}",
                                            containerColor = TempoColors.DarkAttention.copy(alpha = 0.22f),
                                            contentColor = TempoColors.DarkAttention,
                                            dotColor = TempoColors.DarkAttention,
                                        )
                                    }
                                    val isInhale = state.cuePhase == Phase.INHALE
                                    val phaseColor = if (isInhale) TempoColors.DarkInhale else TempoColors.DarkExhale
                                    val total = state.totalStepsInPhase ?: 3
                                    val current = state.stepInPhase ?: 1

                                    SegmentedBreathArc(
                                        firstPhaseSegments = 3,
                                        secondPhaseSegments = 2,
                                        isFirstPhaseActive = isInhale,
                                        activeStepInPhase = current,
                                        firstPhaseColor = TempoColors.DarkInhale,
                                        secondPhaseColor = TempoColors.DarkExhale,
                                        size = 228.dp,
                                        strokeWidth = 14.dp,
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
                                                text = "Step $current of $total",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = TempoColors.DarkPrimaryText,
                                            )
                                        }
                                    }

                                    Text(
                                        text = "Ghost Cue · ${state.ghostDensity.label}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TempoColors.DarkSecondaryText,
                                    )
                                }

                                else -> {
                                    Text(
                                        text = "Finding rhythm (synthetic)…",
                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                        color = TempoColors.DarkPrimaryText,
                                    )
                                }
                            }
                        }
                    }
                }

                // Controls: Play / Pause, Restart, Exit demo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.stagePhase == DemoStagePhase.PLAYING) {
                        Button(
                            onClick = { onPause(PauseReason.USER_PAUSED) },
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
                                text = "Pause",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    } else if (state.stagePhase != DemoStagePhase.FINISHED) {
                        Button(
                            onClick = onPlay,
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
                                text = if (state.stagePhase == DemoStagePhase.PAUSED) "Resume" else "Play",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onRestart,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 58.dp),
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(1.5.dp, TempoColors.DarkSecondaryText.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = "Restart",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = TempoColors.DarkPrimaryText,
                        )
                    }
                }

                OutlinedButton(
                    onClick = onExit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, TempoColors.DarkSecondaryText.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = "Exit demo",
                        style = MaterialTheme.typography.labelLarge,
                        color = TempoColors.DarkSecondaryText,
                    )
                }
            }
        }
    }
}

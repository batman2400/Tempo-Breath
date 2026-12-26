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
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.output.OutputReadiness
import lk.fade.tempobreath.ui.theme.TempoBreathTheme
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S06 · Recovery setup.
 * One minute: six 4-second inhale and 6-second exhale cycles. Requires no accelerometer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecoverySetupScreen(
    cueChannel: CueChannel,
    outputReadiness: OutputReadiness,
    isStartDisabled: Boolean,
    attentionReason: AttentionReason?,
    onSelectChannel: (CueChannel) -> Unit,
    onTogglePreview: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    onDismissAttention: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                    text = "Recovery",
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

                // Athletic 4:6 Recovery overview card with live SegmentedBreathArc
                SportCard(accentColor = MaterialTheme.colorScheme.primary) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SportPillBadge(
                                text = "6 CYCLES · 01:00",
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                contentColor = MaterialTheme.colorScheme.primary,
                                dotColor = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "4s inhale · 6s exhale",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Six calm guided cycles. Pause or finish early anytime.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SegmentedBreathArc(
                            firstPhaseSegments = 4,
                            secondPhaseSegments = 6,
                            isFirstPhaseActive = true,
                            activeStepInPhase = 0,
                            firstPhaseColor = MaterialTheme.colorScheme.primary,
                            secondPhaseColor = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                            size = 84.dp,
                            strokeWidth = 6.dp,
                        ) {
                            Text(
                                text = "4:6",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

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
                    text = "Start Recovery",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/**
 * S06 · Active Recovery Timer cockpit HUD.
 * Six 4 s Inhale / 6 s Exhale cycles = 60 active seconds. Auto-pauses on ON_STOP.
 */
@Composable
fun RecoveryTimerScreen(
    state: SessionState,
    onPause: (PauseReason) -> Unit,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    onConfirmDiscard: () -> Unit,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showDiscardDialog by remember { mutableStateOf(false) }
    val timer = state.timerState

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Recovery",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (timer != null) {
                            SportPillBadge(
                                text = "Cycle ${timer.currentInterval} of ${timer.totalIntervals}",
                                containerColor = TempoColors.DarkSurface,
                                contentColor = TempoColors.DarkInhale,
                                dotColor = TempoColors.DarkInhale,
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
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (state.phase == LifecyclePhase.SAVE_FAILED) {
                        SaveFailedRetryPanel(
                            activeDurationMs = state.activeDurationMs,
                            onRetrySave = onRetrySave,
                            onRequestDiscard = { showDiscardDialog = true },
                        )
                    } else if (timer != null) {
                        val isInhale = timer.isFirstHalf
                        val phaseColor = if (isInhale) TempoColors.DarkInhale else TempoColors.DarkExhale
                        val totalSeconds = if (isInhale) 4 else 6
                        val remainingSec = timer.remainingSecondsCeil.coerceIn(0, totalSeconds)
                        val elapsedSec = (totalSeconds - remainingSec + 1).coerceIn(1, totalSeconds)

                        SportCard(
                            modifier = Modifier.semantics(mergeDescendants = true) {},
                            containerColor = TempoColors.DarkSurface.copy(alpha = 0.72f),
                            accentColor = phaseColor,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                // Discrete per-second 4:6 segmented arc (never a breathing waveform)
                                SegmentedBreathArc(
                                    firstPhaseSegments = 4,
                                    secondPhaseSegments = 6,
                                    isFirstPhaseActive = isInhale,
                                    activeStepInPhase = elapsedSec,
                                    firstPhaseColor = TempoColors.DarkInhale,
                                    secondPhaseColor = TempoColors.DarkExhale,
                                    size = 246.dp,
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
                                            text = "$remainingSec s remaining",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = TempoColors.DarkPrimaryText,
                                        )
                                    }
                                }

                                Text(
                                    text = "4s inhale · 6s exhale",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TempoColors.DarkSecondaryText,
                                )
                            }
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

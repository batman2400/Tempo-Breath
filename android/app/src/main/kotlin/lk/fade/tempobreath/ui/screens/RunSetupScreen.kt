package lk.fade.tempobreath.ui.screens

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.SessionDraft
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.output.OutputReadiness

/**
 * S03 · Run/Walk setup.
 * Live dynamic SegmentedBreathArc preview, precision SportOptionPills, route indicator,
 * 120 spm cue preview, and Ghost Cue switch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunSetupScreen(
    draft: SessionDraft,
    outputReadiness: OutputReadiness,
    isStartDisabled: Boolean,
    attentionReason: AttentionReason?,
    onSelectRatio: (BreathingRatio) -> Unit,
    onSelectChannel: (CueChannel) -> Unit,
    onToggleGhostCue: (Boolean) -> Unit,
    onTogglePreview: () -> Unit,
    onStart: () -> Unit,
    onContinueWithoutNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    onDismissAttention: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSynthetic = draft.sourceType != StepSourceType.LIVE_ACCELEROMETER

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
                    text = "Choose your rhythm",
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
                if (isSynthetic) {
                    SyntheticTestBanner(text = stringResource(R.string.synthetic_banner))
                }

                if (attentionReason != null) {
                    when (attentionReason) {
                        AttentionReason.PERMISSION_DENIED -> {
                            AttentionBannerCard(
                                reason = attentionReason,
                                primaryLabel = "Open settings",
                                onRetry = onOpenSettings,
                                secondaryLabel = "Retry",
                                onSecondary = onStart,
                                onDismiss = onDismissAttention,
                            )
                        }

                        AttentionReason.NOTIFICATION_DENIED -> {
                            AttentionBannerCard(
                                reason = attentionReason,
                                primaryLabel = "Continue in app",
                                onRetry = onContinueWithoutNotifications,
                                secondaryLabel = "Open settings",
                                onSecondary = onOpenSettings,
                                onDismiss = onDismissAttention,
                            )
                        }

                        else -> {
                            AttentionBannerCard(
                                reason = attentionReason,
                                onRetry = onStart,
                                onDismiss = onDismissAttention,
                            )
                        }
                    }
                }

                // Dynamic rhythm card with live SegmentedBreathArc preview
                SportCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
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
                                    text = "STEPS IN / STEPS OUT",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = draft.ratio.description,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            SegmentedBreathArc(
                                firstPhaseSegments = draft.ratio.inhaleSteps,
                                secondPhaseSegments = draft.ratio.exhaleSteps,
                                isFirstPhaseActive = true,
                                activeStepInPhase = 0,
                                firstPhaseColor = MaterialTheme.colorScheme.primary,
                                secondPhaseColor = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                                size = 80.dp,
                                strokeWidth = 6.dp,
                            ) {
                                Text(
                                    text = draft.ratio.label,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BreathingRatio.entries.forEach { ratio ->
                                SportOptionPill(
                                    label = ratio.label,
                                    selected = draft.ratio == ratio,
                                    onClick = { onSelectRatio(ratio) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // Cue output + route status + 120 spm preview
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
                            if (draft.cueChannel == CueChannel.AUDIO || draft.cueChannel == CueChannel.BOTH) {
                                SportPillBadge(
                                    text = outputReadiness.audioRouteLabel,
                                    containerColor = MaterialTheme.colorScheme.background,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    dotColor = if (outputReadiness.isAudioMuted) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CueChannel.entries.forEach { channel ->
                                SportOptionPill(
                                    label = channel.displayName,
                                    selected = draft.cueChannel == channel,
                                    enabled = outputReadiness.isChannelSupported(channel),
                                    onClick = { onSelectChannel(channel) },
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
                        if (!outputReadiness.audioReady) {
                            Text(
                                text = "Loading audio cues…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if ((draft.cueChannel == CueChannel.AUDIO || draft.cueChannel == CueChannel.BOTH) &&
                            outputReadiness.isAudioMuted
                        ) {
                            Text(
                                text = "Media volume is muted. Raise volume or choose Haptic.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }

                        OutlinedButton(
                            onClick = onTogglePreview,
                            enabled = outputReadiness.isChannelSupported(draft.cueChannel),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(24.dp),
                        ) {
                            Text(
                                text = if (outputReadiness.isPreviewPlaying) {
                                    "Stop preview · Sample pace (120 spm)"
                                } else {
                                    "Preview cues · Sample pace (120 spm)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                // Ghost Cue toggle card
                SportCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Ghost Cue",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Ghost Cue leaves whole cycles quiet as steps settle.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = draft.ghostCueEnabled,
                            onCheckedChange = onToggleGhostCue,
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SportPillBadge(
                        text = "Front pocket recommended",
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SportPillBadge(
                        text = "Works screen-off",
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
                    text = if (isStartDisabled) "Preparing…" else "Start Run/Walk",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

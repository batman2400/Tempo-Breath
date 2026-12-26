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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
 * Defaults to 3:2, Both when supported, and shows channel readiness, active audio route,
 * one-cycle 120 spm preview, and S12 permission/prerequisite guidance.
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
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

                // Steps in / steps out selector
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Steps in / steps out",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BreathingRatio.entries.forEach { ratio ->
                                FilterChip(
                                    selected = draft.ratio == ratio,
                                    onClick = { onSelectRatio(ratio) },
                                    label = { Text(ratio.label) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                        Text(
                            text = draft.ratio.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Cue channel selector + route + 120 spm preview
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Cue output",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CueChannel.entries.forEach { channel ->
                                val enabled = outputReadiness.isChannelSupported(channel)
                                FilterChip(
                                    selected = draft.cueChannel == channel,
                                    enabled = enabled,
                                    onClick = { onSelectChannel(channel) },
                                    label = { Text(channel.displayName) },
                                    modifier = Modifier.heightIn(min = 48.dp),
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

                        if (draft.cueChannel == CueChannel.AUDIO || draft.cueChannel == CueChannel.BOTH) {
                            Text(
                                text = "Audio route: ${outputReadiness.audioRouteLabel}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (outputReadiness.isAudioMuted) {
                                Text(
                                    text = "Media volume is muted. Raise volume or choose Haptic.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onTogglePreview,
                            enabled = outputReadiness.isChannelSupported(draft.cueChannel),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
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

                // Ghost Cue toggle (default On per ui-ux.md)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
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
                                style = MaterialTheme.typography.titleMedium,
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

                Text(
                    text = "Front pocket recommended. Screen lock keeps live tracking active.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = onStart,
                enabled = !isStartDisabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = if (isStartDisabled) "Preparing…" else "Start Run/Walk",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

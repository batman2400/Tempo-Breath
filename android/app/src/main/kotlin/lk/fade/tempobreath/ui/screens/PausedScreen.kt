package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S07 · Paused screen.
 * Freezes duration, names pause reason, states selected output route before resuming,
 * and requires confirmation before Discard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PausedScreen(
    state: SessionState,
    audioRouteLabel: String,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    onConfirmDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDiscardDialog by remember { mutableStateOf(false) }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.isSynthetic) {
                    SyntheticTestBanner(text = stringResource(R.string.synthetic_banner))
                }

                Text(
                    text = "Paused",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )

                // Dark-teal athletic frozen-chrono hero card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = SportSurfaces.HeroCardBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(TempoColors.DarkBackground, TempoColors.DarkSurface),
                                ),
                            )
                            .padding(22.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SportPillBadge(
                                text = state.draft.mode.displayTitle().uppercase() + " · CLOCK FROZEN",
                                containerColor = TempoColors.DarkAttention.copy(alpha = 0.2f),
                                contentColor = TempoColors.DarkAttention,
                                dotColor = TempoColors.DarkAttention,
                            )
                            Text(
                                text = formatDurationMmSs(state.activeDurationMs),
                                style = MaterialTheme.typography.displayMedium,
                                color = TempoColors.DarkPrimaryText,
                            )
                            Text(
                                text = state.pauseReason?.userMessage ?: "Session paused",
                                style = MaterialTheme.typography.bodyLarge,
                                color = TempoColors.DarkSecondaryText,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }

                // Route & session config card before resuming
                SportCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "READY TO RESUME",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SportPillBadge(
                                text = state.draft.cueChannel.displayName,
                                containerColor = MaterialTheme.colorScheme.background,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                dotColor = MaterialTheme.colorScheme.primary,
                            )
                            SportPillBadge(
                                text = audioRouteLabel,
                                containerColor = MaterialTheme.colorScheme.background,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                            if (state.draft.mode == SessionMode.RUN_WALK) {
                                SportPillBadge(
                                    text = "Pattern ${state.activeRatio.label}",
                                    containerColor = MaterialTheme.colorScheme.background,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                if (state.phase == LifecyclePhase.SAVE_FAILED) {
                    SaveFailedRetryPanel(
                        activeDurationMs = state.activeDurationMs,
                        onRetrySave = onRetrySave,
                        onRequestDiscard = { showDiscardDialog = true },
                    )
                }
            }

            if (state.phase != LifecyclePhase.SAVE_FAILED) {
                Button(
                    onClick = onResume,
                    enabled = state.phase == LifecyclePhase.PAUSED,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp),
                    shape = RoundedCornerShape(28.dp),
                ) {
                    Text(
                        text = "Resume",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }

                OutlinedButton(
                    onClick = onFinish,
                    enabled = state.isFinishEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = "Finish",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }

                TextButton(
                    onClick = { showDiscardDialog = true },
                    enabled = state.phase == LifecyclePhase.PAUSED,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(
                        text = "Discard session",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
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

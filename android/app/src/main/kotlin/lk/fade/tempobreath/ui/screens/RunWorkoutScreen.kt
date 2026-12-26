package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.model.Phase
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.ui.theme.TempoBreathTheme

/**
 * S04 · Active Run/Walk screen (always uses calm dark high-contrast palette per ui-ux.md).
 * Pause and Finish remain pinned above the system gesture area.
 */
@Composable
fun RunWorkoutScreen(
    state: SessionState,
    onPause: () -> Unit,
    onFinish: () -> Unit,
    onRetrySave: () -> Unit,
    onConfirmDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDiscardDialog by remember { mutableStateOf(false) }

    TempoBreathTheme(darkTheme = true) {
        Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.isSynthetic) {
                    SyntheticTestBanner(text = stringResource(R.string.synthetic_banner))
                }

                // Header: Mode + active duration
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Run/Walk",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = formatDurationMmSs(state.activeDurationMs),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                // Scrollable middle content so Pause & Finish stay pinned on 320 dp / 200% font
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val cadenceLabel = state.currentCadenceSpm?.let { "$it steps/min" } ?: "—"
                    Text(
                        text = cadenceLabel,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (state.phase == LifecyclePhase.SAVE_FAILED) {
                        SaveFailedRetryPanel(
                            activeDurationMs = state.activeDurationMs,
                            onRetrySave = onRetrySave,
                            onRequestDiscard = { showDiscardDialog = true },
                        )
                    } else {
                        PhaseIndicatorCard(state = state)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Pattern ${state.draft.ratio.label}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.draft.cueChannel.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Pinned bottom controls (min 56 dp height)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onPause,
                        enabled = state.phase == LifecyclePhase.FINDING || state.phase == LifecyclePhase.GUIDING,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text("Pause", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = onFinish,
                        enabled = state.isFinishEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            text = if (state.phase == LifecyclePhase.SAVING) "Saving…" else "Finish",
                            style = MaterialTheme.typography.labelLarge,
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

@Composable
private fun PhaseIndicatorCard(
    state: SessionState,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (state.phase) {
                LifecyclePhase.GUIDING -> {
                    val isInhale = state.currentCuePhase == Phase.INHALE
                    val phaseColor = if (isInhale) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                    val phaseWord = if (isInhale) "↑ Inhale" else "↓ Exhale"
                    Text(
                        text = phaseWord,
                        style = MaterialTheme.typography.displayMedium,
                        color = phaseColor,
                    )

                    // Discrete segmented step indicator (never a fake breathing waveform)
                    val totalInPhase = state.totalStepsInPhase ?: state.draft.ratio.inhaleSteps
                    val currentStep = state.stepInPhase ?: 1
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (index in 1..totalInPhase) {
                            val filled = index <= currentStep
                            Box(
                                modifier = Modifier
                                    .size(if (filled) 16.dp else 12.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (filled) phaseColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    ),
                            )
                        }
                    }

                    Text(
                        text = "Step $currentStep of $totalInPhase",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                LifecyclePhase.FINDING -> {
                    Text(
                        text = "Finding your rhythm",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Walk naturally with your phone in a front pocket.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                LifecyclePhase.ENDING, LifecyclePhase.SAVING -> {
                    Text(
                        text = "Finishing session…",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                else -> {
                    Text(
                        text = "Preparing session…",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

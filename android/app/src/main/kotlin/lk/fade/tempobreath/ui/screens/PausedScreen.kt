package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.SessionState

/**
 * S07 · Paused screen.
 * Freezes duration, names pause reason, states selected output route before resuming,
 * and requires confirmation before Discard.
 */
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
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = formatDurationMmSs(state.activeDurationMs),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.pauseReason?.userMessage ?: "Session paused",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Output: ${state.draft.cueChannel.displayName} · $audioRouteLabel · Pattern ${state.activeRatio.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Resume", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = onFinish,
                    enabled = state.isFinishEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Finish", style = MaterialTheme.typography.labelLarge)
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
                    Text("Discard session", style = MaterialTheme.typography.labelLarge)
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

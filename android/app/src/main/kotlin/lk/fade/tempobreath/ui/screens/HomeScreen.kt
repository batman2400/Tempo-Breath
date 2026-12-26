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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.BuildFlags
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.session.SessionState

/**
 * S02 · Home.
 * Displays Run/Walk (or Return to session when active/paused). Unavailable modes
 * (Gym, Recovery, Demo, History, Settings) remain hidden in Phase 1 per implementation.md.
 */
@Composable
fun HomeScreen(
    sessionState: SessionState,
    attentionReason: AttentionReason?,
    onStartRunWalk: () -> Unit,
    onReturnToSession: () -> Unit,
    onDismissAttention: () -> Unit,
    onOpenSensorDiagnostics: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )

            if (attentionReason != null) {
                AttentionBannerCard(
                    reason = attentionReason,
                    onDismiss = onDismissAttention,
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (sessionState.hasLiveOwner) {
                        Button(
                            onClick = onReturnToSession,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                text = "Return to session",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        Text(
                            text = "An active session is currently running.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Button(
                            onClick = onStartRunWalk,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                text = "Start Run/Walk",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        Text(
                            text = "Timed to your steps",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (BuildFlags.IS_DEBUG_BUILD && onOpenSensorDiagnostics != null) {
                OutlinedButton(
                    onClick = onOpenSensorDiagnostics,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = "Debug: Sensor diagnostics",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

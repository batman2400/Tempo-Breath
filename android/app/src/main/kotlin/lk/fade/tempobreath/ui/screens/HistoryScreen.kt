package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import java.text.DateFormat
import java.util.Date

fun formatLocalDate(epochMs: Long): String {
    val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    return formatter.format(Date(epochMs))
}

fun SessionMode.displayTitle(): String = when (this) {
    SessionMode.RUN_WALK -> "Run/Walk"
    SessionMode.GYM -> "Gym"
    SessionMode.RECOVERY -> "Recovery"
    SessionMode.DEMO -> "Demo"
}

/**
 * S09 · History.
 * Sorted newest first. Shows mode with color-coded AccentRail, local date, active duration,
 * and interrupted marker. Deletion confirms by mode & date.
 */
@Composable
fun HistoryScreen(
    sessions: List<SessionSummary>,
    onOpenSummary: (SessionId) -> Unit,
    onDeleteSession: (SessionId) -> Unit,
    bottomBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<SessionSummary?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = bottomBar,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "History",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                SportPillBadge(
                    text = "${sessions.size} SAVED",
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (sessions.isEmpty()) {
                SportCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ModeGlyphBadge(
                            accentColor = MaterialTheme.colorScheme.primary,
                            segments = 5,
                        )
                        Text(
                            text = "No saved sessions yet",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Your first saved session will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(items = sessions, key = { it.sessionId.value }) { item ->
                        HistoryRowCard(
                            summary = item,
                            onClick = { onOpenSummary(item.sessionId) },
                            onRequestDelete = { pendingDelete = item },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        val dateLabel = formatLocalDate(target.startedAtEpochMs)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${target.mode.displayTitle()}?") },
            text = {
                Text(
                    "Remove ${target.mode.displayTitle()} from $dateLabel and its cadence windows from this device. Any shared copies already sent remain outside app control.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(target.sessionId)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun HistoryRowCard(
    summary: SessionSummary,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val railColor = when {
        summary.status == SessionStatus.INTERRUPTED -> MaterialTheme.colorScheme.tertiary
        summary.mode == SessionMode.GYM -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }

    SportCard(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentRail(color = railColor, height = 52.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = summary.mode.displayTitle(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (summary.status == SessionStatus.INTERRUPTED) {
                        SportPillBadge(
                            text = "Interrupted",
                            containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                            contentColor = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                Text(
                    text = formatLocalDate(summary.startedAtEpochMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${formatDurationMmSs(summary.activeDurationMs)} active",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            TextButton(
                onClick = onRequestDelete,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text("Delete", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

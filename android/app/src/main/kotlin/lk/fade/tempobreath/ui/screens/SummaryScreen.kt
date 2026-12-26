package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.metrics.CadenceSummaryDisplay
import lk.fade.tempobreath.engine.metrics.CadenceWindows
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S08 · Saved summary.
 * Loaded strictly from SessionStore by session ID. Displays Cadence Stability v1 counts,
 * telemetry bars, and coverage suppression states honestly without ever grading breathing.
 * Interrupted records display active duration and Delete only (no score).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryScreen(
    summary: SessionSummary?,
    loadFailed: Boolean,
    onStartRecovery: (() -> Unit)? = null,
    onPreviewShare: ((SessionId) -> Unit)? = null,
    onDelete: ((SessionId) -> Unit)? = null,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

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
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when {
                    loadFailed -> {
                        AttentionBannerCard(
                            reason = AttentionReason.MISSING_SESSION,
                            onDismiss = onDone,
                        )
                    }

                    summary == null -> {
                        Text(
                            text = "Loading summary…",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }

                    else -> {
                        if (summary.isSynthetic) {
                            SyntheticTestBanner(text = stringResource(R.string.synthetic_summary_banner))
                        }

                        val headingText = if (summary.status == SessionStatus.INTERRUPTED) {
                            "${summary.mode.displayTitle()} interrupted"
                        } else {
                            "${summary.mode.displayTitle()} saved"
                        }
                        Text(
                            text = headingText,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() },
                        )

                        if (summary.status == SessionStatus.INTERRUPTED) {
                            SportCard(accentColor = MaterialTheme.colorScheme.tertiary) {
                                Text(
                                    text = "This session ended unexpectedly before finishing. No cadence score was published, and sensing did not restart automatically.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }

                        // Dark-teal athletic summary hero card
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
                                        text = if (summary.status == SessionStatus.INTERRUPTED) {
                                            "INTERRUPTED RECORD"
                                        } else {
                                            summary.mode.displayTitle().uppercase() + " COMPLETE"
                                        },
                                        containerColor = if (summary.status == SessionStatus.INTERRUPTED) {
                                            TempoColors.DarkAttention.copy(alpha = 0.2f)
                                        } else {
                                            TempoColors.DarkInhale.copy(alpha = 0.16f)
                                        },
                                        contentColor = if (summary.status == SessionStatus.INTERRUPTED) {
                                            TempoColors.DarkAttention
                                        } else {
                                            TempoColors.DarkInhale
                                        },
                                        dotColor = if (summary.status == SessionStatus.INTERRUPTED) {
                                            TempoColors.DarkAttention
                                        } else {
                                            TempoColors.DarkInhale
                                        },
                                    )

                                    Text(
                                        text = "${formatDurationMmSs(summary.activeDurationMs)} active",
                                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                        color = TempoColors.DarkPrimaryText,
                                    )

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        when (summary.mode) {
                                            SessionMode.GYM -> {
                                                SportPillBadge(
                                                    text = "Completed intervals: ${summary.completedTimerIntervals ?: 0}",
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkPrimaryText,
                                                )
                                                SportPillBadge(
                                                    text = summary.cueChannel.displayName,
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkSecondaryText,
                                                )
                                            }

                                            SessionMode.RECOVERY -> {
                                                SportPillBadge(
                                                    text = "Completed cycles: ${summary.completedTimerIntervals ?: 0} of 6",
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkPrimaryText,
                                                )
                                                SportPillBadge(
                                                    text = summary.cueChannel.displayName,
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkSecondaryText,
                                                )
                                            }

                                            else -> {
                                                SportPillBadge(
                                                    text = "Pattern ${summary.ratio.label}",
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkPrimaryText,
                                                )
                                                SportPillBadge(
                                                    text = "${summary.totalStepsDetected} steps",
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkInhale,
                                                )
                                                SportPillBadge(
                                                    text = summary.cueChannel.displayName,
                                                    containerColor = TempoColors.DarkSurface,
                                                    contentColor = TempoColors.DarkSecondaryText,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Live Run/Walk Cadence Stability v1 metrics ONLY (never for Gym, Recovery, or Interrupted)
                        if (summary.mode == SessionMode.RUN_WALK && summary.status == SessionStatus.FINISHED) {
                            summary.counts?.let { counts ->
                                CadenceStabilityCard(counts = counts)
                            }
                        }

                        // Honest measurement disclosure card
                        SportCard {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "HOW THIS IS MEASURED",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = when (summary.mode) {
                                        SessionMode.GYM -> "Gym reports active timer duration and completed intervals only. TempoBreath cannot sense breathing, effort, or completed repetitions."
                                        SessionMode.RECOVERY -> "Recovery reports active timer duration and completed 10-second cycles only. TempoBreath cannot sense breathing."
                                        else -> "Steady means average cadence within 5% of the recent reference across a ten-second window. Changing speed can change this number. We measure steps only — TempoBreath cannot sense breathing."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Offer Start Recovery shortcut ONLY on finished Run/Walk or Gym summaries (never on Recovery)
            if (summary != null &&
                summary.status == SessionStatus.FINISHED &&
                summary.mode != SessionMode.RECOVERY &&
                onStartRecovery != null
            ) {
                OutlinedButton(
                    onClick = onStartRecovery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Text(
                        text = "Start Recovery",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Offer Preview share card ONLY on saved FINISHED non-demo, non-synthetic summaries (S10)
            if (summary != null &&
                summary.status == SessionStatus.FINISHED &&
                summary.mode != SessionMode.DEMO &&
                !summary.isSynthetic &&
                onPreviewShare != null
            ) {
                OutlinedButton(
                    onClick = { onPreviewShare(summary.sessionId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                ) {
                    Text(
                        text = "Preview share card",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            if (summary != null && onDelete != null) {
                TextButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(
                        text = "Delete session",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }

            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp),
                shape = RoundedCornerShape(28.dp),
            ) {
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }

    if (showDeleteDialog && summary != null && onDelete != null) {
        val dateLabel = formatLocalDate(summary.startedAtEpochMs)
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete ${summary.mode.displayTitle()}?") },
            text = {
                Text(
                    "Remove ${summary.mode.displayTitle()} from $dateLabel and its cadence windows from this device. Shared copies already sent remain outside app control.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete(summary.sessionId)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CadenceStabilityCard(
    counts: Counts,
    modifier: Modifier = Modifier,
) {
    val display = CadenceWindows.formatDisplay(counts)

    SportCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (display) {
                is CadenceSummaryDisplay.Normal -> {
                    MetricBlock(
                        label = "Cadence stability",
                        percentText = "${display.stabilityPercent}%",
                        fractionText = "${counts.steady} of ${counts.measured} measured steady",
                        fraction = display.stabilityPercent / 100f,
                        barColor = MaterialTheme.colorScheme.primary,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f))
                    MetricBlock(
                        label = "Signal coverage",
                        percentText = "${display.coveragePercent}%",
                        fractionText = "${counts.measured} of ${counts.complete} measured",
                        fraction = display.coveragePercent / 100f,
                        barColor = MaterialTheme.colorScheme.secondary,
                    )
                }

                is CadenceSummaryDisplay.LimitedSignal -> {
                    SportPillBadge(
                        text = "LIMITED SIGNAL",
                        containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.tertiary,
                        dotColor = MaterialTheme.colorScheme.tertiary,
                    )
                    MetricBlock(
                        label = "Signal coverage",
                        percentText = "${display.coveragePercent}%",
                        fractionText = "${counts.measured} of ${counts.complete} measured",
                        fraction = display.coveragePercent / 100f,
                        barColor = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = "Stability percentage is withheld below 3 measured windows or 60% coverage (${counts.steady} of ${counts.measured} measured steady).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is CadenceSummaryDisplay.InsufficientSignal -> {
                    SportPillBadge(
                        text = "INSUFFICIENT SIGNAL",
                        containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.tertiary,
                        dotColor = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = "${display.coveragePercent}% coverage · 0 of ${counts.complete} measured",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                is CadenceSummaryDisplay.TooShort -> {
                    Text(
                        text = "Too short to measure",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "0 of 0 ten-second windows completed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricBlock(
    label: String,
    percentText: String,
    fractionText: String,
    fraction: Float,
    barColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = percentText,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = barColor,
            )
        }
        TelemetryProgressBar(
            fraction = fraction,
            fillColor = barColor,
        )
        Text(
            text = fractionText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

package lk.fade.tempobreath.ui.screens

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.metrics.CadenceSummaryDisplay
import lk.fade.tempobreath.engine.metrics.CadenceWindows
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.SessionSummary

/**
 * S08 · Saved summary.
 * Loaded strictly from SessionStore by session ID. Displays Cadence Stability v1 counts
 * and coverage suppression states honestly without ever grading breathing.
 */
@Composable
fun SummaryScreen(
    summary: SessionSummary?,
    loadFailed: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

                        Text(
                            text = "Run/Walk saved",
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
                                    text = "${formatDurationMmSs(summary.activeDurationMs)} active",
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Pattern ${summary.ratio.label} · ${summary.cueChannel.displayName}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Detected steps: ${summary.totalStepsDetected}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Live Run/Walk Cadence Stability v1 metrics (suppressed for synthetic/timer/interrupted)
                        summary.counts?.let { counts ->
                            CadenceStabilityCard(counts = counts)
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "How this is measured",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Steady means average cadence within 5% of the recent reference across a ten-second window. Changing speed can change this number. We measure steps only — TempoBreath cannot sense breathing.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Done", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun CadenceStabilityCard(
    counts: Counts,
    modifier: Modifier = Modifier,
) {
    val display = CadenceWindows.formatDisplay(counts)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (display) {
                is CadenceSummaryDisplay.Normal -> {
                    MetricBlock(
                        label = "Cadence stability",
                        percentText = "${display.stabilityPercent}%",
                        fractionText = "${counts.steady} of ${counts.measured} measured steady",
                    )
                    HorizontalDivider()
                    MetricBlock(
                        label = "Signal coverage",
                        percentText = "${display.coveragePercent}%",
                        fractionText = "${counts.measured} of ${counts.complete} measured",
                    )
                }

                is CadenceSummaryDisplay.LimitedSignal -> {
                    Text(
                        text = "Limited signal · ${display.coveragePercent}% coverage",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = "Stability percentage is withheld below 3 measured windows or 60% coverage.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${counts.steady} of ${counts.measured} measured steady",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${counts.measured} of ${counts.complete} measured",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                is CadenceSummaryDisplay.InsufficientSignal -> {
                    Text(
                        text = "Insufficient signal",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.tertiary,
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
                        style = MaterialTheme.typography.titleMedium,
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
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = percentText,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = fractionText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.sensors.SensorDiagnosticsSnapshot
import java.util.Locale

/**
 * Debug-only sensor diagnostics screen (Phase 2).
 * Displays live accelerometer sample rate, detected steps, cadence, confidence, and event delay.
 * Raw traces remain strictly in memory and are never written to disk or History.
 */
@Composable
fun SensorDiagnosticsScreen(
    snapshot: SensorDiagnosticsSnapshot,
    onStartSensor: () -> Unit,
    onStopSensor: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val det = snapshot.detector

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
                    text = "Sensor diagnostics",
                    style = MaterialTheme.typography.headlineMedium,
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
                SyntheticTestBanner(
                    text = "DEBUG DIAGNOSTICS ONLY · Live accelerometer · Raw traces stay in memory only",
                )

                // Primary trial readout card (Steps + Elapsed + Lock)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Detected steps",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatDurationMmSs(snapshot.elapsedMs),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${det.detectedSteps}",
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val confidenceLabel = if (det.isLocked) {
                            "Locked · ${det.cadenceSpm ?: 0} steps/min"
                        } else {
                            "Unlocked (${det.intervalsInChain}/6 intervals)"
                        }
                        Text(
                            text = "Confidence: $confidenceLabel",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (det.isLocked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                // Detailed telemetry card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetricRow(
                            label = "Measured sample rate",
                            value = String.format(Locale.US, "%.1f Hz", det.measuredSampleRateHz),
                        )
                        MetricRow(
                            label = "Event delay (last / max)",
                            value = String.format(
                                Locale.US,
                                "%.1f ms / %.1f ms",
                                det.lastEventDelayMs,
                                det.maxEventDelayMs,
                            ),
                        )
                        MetricRow(
                            label = "Dispersion (MAD/med)",
                            value = det.dispersionRatio?.let { String.format(Locale.US, "%.3f", it) } ?: "—",
                        )
                        MetricRow(
                            label = "Last signal loss",
                            value = det.lastLossReason?.name ?: "None",
                        )
                        MetricRow(
                            label = "Queue overflows",
                            value = "${det.queueOverflows}",
                        )
                        MetricRow(
                            label = "Samples received",
                            value = "${det.totalSamplesReceived}",
                        )
                        MetricRow(
                            label = "In-memory trace buffer",
                            value = "${det.inMemoryTraceSize} samples",
                        )
                        MetricRow(
                            label = "Hardware sensor",
                            value = when {
                                !snapshot.hasAccelerometer -> "Missing"
                                snapshot.isWakeUpSensor == true -> "Accelerometer (wake-up)"
                                else -> "Accelerometer (non-wake-up)"
                            },
                        )
                    }
                }

                if (snapshot.registrationFailed) {
                    Text(
                        text = "Could not register accelerometer listener on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = if (snapshot.isRunning) onStopSensor else onStartSensor,
                    enabled = snapshot.hasAccelerometer,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = if (snapshot.isRunning) "Stop sensor" else "Start sensor",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

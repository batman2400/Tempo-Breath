package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.BuildFlags
import lk.fade.tempobreath.R
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.session.SessionState
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * S02 · Home.
 * Athletic dashboard with a dark-teal Run/Walk hero card, Gym & Recovery mode tiles,
 * and a clearly separated amber-accented Stage Demo card.
 */
@Composable
fun HomeScreen(
    sessionState: SessionState,
    attentionReason: AttentionReason?,
    onStartRunWalk: () -> Unit,
    onStartGym: () -> Unit,
    onStartRecovery: () -> Unit,
    onReturnToSession: () -> Unit,
    onOpenDemo: () -> Unit,
    onDismissAttention: () -> Unit,
    onOpenSensorDiagnostics: (() -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = bottomBar,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Athletic header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(id = R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                SportPillBadge(
                    text = if (sessionState.hasLiveOwner) "ACTIVE" else "OFFLINE",
                    containerColor = if (sessionState.hasLiveOwner) {
                        TempoColors.DarkAttention.copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    },
                    contentColor = if (sessionState.hasLiveOwner) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    dotColor = if (sessionState.hasLiveOwner) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }

            if (attentionReason != null) {
                AttentionBannerCard(
                    reason = attentionReason,
                    onDismiss = onDismissAttention,
                )
            }

            // Hero Run/Walk Athletic Card (dark teal gradient + mint CTA per ui-ux.md)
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
                                colors = listOf(
                                    TempoColors.DarkBackground,
                                    TempoColors.DarkSurface,
                                ),
                            ),
                        )
                        .padding(22.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SportPillBadge(
                                    text = "STEP-COUPLED PACING",
                                    containerColor = TempoColors.DarkInhale.copy(alpha = 0.15f),
                                    contentColor = TempoColors.DarkInhale,
                                    dotColor = TempoColors.DarkInhale,
                                )
                                Text(
                                    text = "Run / Walk",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TempoColors.DarkPrimaryText,
                                )
                                Text(
                                    text = if (sessionState.hasLiveOwner) {
                                        "Session in progress · ${formatDurationMmSs(sessionState.activeDurationMs)}"
                                    } else {
                                        "Timed to your steps · Ghost Cue ready"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TempoColors.DarkSecondaryText,
                                )
                            }

                            SegmentedBreathArc(
                                firstPhaseSegments = 3,
                                secondPhaseSegments = 2,
                                isFirstPhaseActive = true,
                                activeStepInPhase = 0,
                                firstPhaseColor = TempoColors.DarkInhale,
                                secondPhaseColor = TempoColors.DarkExhale,
                                trackColor = TempoColors.DarkSecondaryText.copy(alpha = 0.25f),
                                size = 72.dp,
                                strokeWidth = 6.dp,
                            ) {
                                Text(
                                    text = "3:2",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TempoColors.DarkPrimaryText,
                                )
                            }
                        }

                        if (sessionState.hasLiveOwner) {
                            Button(
                                onClick = onReturnToSession,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 58.dp),
                                shape = RoundedCornerShape(28.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TempoColors.DarkInhale,
                                    contentColor = TempoColors.DarkBackground,
                                ),
                            ) {
                                Text(
                                    text = "Return to session",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        } else {
                            Button(
                                onClick = onStartRunWalk,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 58.dp),
                                shape = RoundedCornerShape(28.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TempoColors.DarkInhale,
                                    contentColor = TempoColors.DarkBackground,
                                ),
                            ) {
                                Text(
                                    text = "Start Run/Walk",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    }
                }
            }

            // Section label for foreground timers
            Text(
                text = "TIMED MODES",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Side-by-side Athletic Mode Tiles (Gym & Recovery)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SportModeTile(
                    title = "Gym",
                    subtitle = "Set a tempo",
                    detail = "3s / 2s · 8 sets",
                    accentColor = MaterialTheme.colorScheme.secondary,
                    segments = 2,
                    enabled = !sessionState.hasLiveOwner,
                    onClick = onStartGym,
                    modifier = Modifier.weight(1f),
                )
                SportModeTile(
                    title = "Recovery",
                    subtitle = "One minute",
                    detail = "4s in · 6s out",
                    accentColor = MaterialTheme.colorScheme.primary,
                    segments = 6,
                    enabled = !sessionState.hasLiveOwner,
                    onClick = onStartRecovery,
                    modifier = Modifier.weight(1f),
                )
            }

            // Visually separate isolated stage simulator strip (S13)
            SportCard(accentColor = MaterialTheme.colorScheme.tertiary) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SportPillBadge(
                            text = "SIMULATOR · NOT SAVED",
                            containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.tertiary,
                        )
                        Text(
                            text = "Try the demo",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "70-second 3:2 walkthrough with synthetic steps.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenDemo,
                        enabled = !sessionState.hasLiveOwner,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                    ) {
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }

            if (BuildFlags.IS_DEBUG_BUILD && onOpenSensorDiagnostics != null) {
                OutlinedButton(
                    onClick = onOpenSensorDiagnostics,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = "Debug: Sensor diagnostics",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

@Composable
private fun SportModeTile(
    title: String,
    subtitle: String,
    detail: String,
    accentColor: androidx.compose.ui.graphics.Color,
    segments: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (enabled) 0.30f else 0.12f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeGlyphBadge(accentColor = accentColor, segments = segments)
                Text(
                    text = "→",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
            )
        }
    }
}

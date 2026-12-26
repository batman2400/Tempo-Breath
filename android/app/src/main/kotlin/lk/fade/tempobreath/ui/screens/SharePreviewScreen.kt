package lk.fade.tempobreath.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lk.fade.tempobreath.share.CardRenderer
import lk.fade.tempobreath.ui.SharePreviewUiState

/**
 * S10 · Share preview.
 *
 * Contracts (ui-ux.md & app-flow.md):
 * - Displays the exact redacted PNG rendered from a saved, FINISHED summary only.
 * - Omits personal names, dates/timestamps, device details, routes, and internal IDs.
 * - Cancel/Back removes the unused preview file and returns cleanly to S08 without external effects.
 * - Share opens the Android system chooser with a single-URI temporary read grant.
 * - Never claims a recipient received the image; handles missing receivers and render errors gracefully.
 */
@Composable
fun SharePreviewScreen(
    state: SharePreviewUiState,
    onRetry: () -> Unit,
    onBuildShareIntent: (android.net.Uri) -> Intent?,
    onShareLaunched: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var chooserError by remember { mutableStateOf<String?>(null) }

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
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("‹ Back", style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    text = "Share preview",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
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
                if (chooserError != null) {
                    SportCard(
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Could not open share chooser",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = chooserError ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                when (state) {
                    SharePreviewUiState.Idle,
                    SharePreviewUiState.Loading,
                    -> {
                        SportCard {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Rendering redacted card…",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    is SharePreviewUiState.Error -> {
                        SportCard(
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Preview unavailable",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (state.canRetry) {
                                    OutlinedButton(
                                        onClick = onRetry,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(24.dp),
                                    ) {
                                        Text("Try again", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }

                    is SharePreviewUiState.Ready -> {
                        val imageBitmap = remember(state.bitmap) { state.bitmap.asImageBitmap() }
                        SportCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SportPillBadge(
                                    text = "EXACT IMAGE TO SHARE",
                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    dotColor = MaterialTheme.colorScheme.primary,
                                )
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = "Share card preview for ${state.payload.modeLabel}, ${state.payload.activeDurationLabel}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(
                                            CardRenderer.CARD_WIDTH_PX.toFloat() /
                                                CardRenderer.CARD_HEIGHT_PX.toFloat(),
                                        )
                                        .clip(RoundedCornerShape(16.dp)),
                                )
                            }
                        }

                        SportCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "WHAT IS SHARED",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Includes mode, active duration, and eligible counts with denominators. Omits your name, date and time, device details, routes, and internal IDs.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "TempoBreath opens your phone's share menu and does not know whether another app sends this image.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (state is SharePreviewUiState.Ready) {
                Button(
                    onClick = {
                        chooserError = null
                        val intent = onBuildShareIntent(state.contentUri)
                        if (intent == null) {
                            chooserError = "Share service is unavailable. Your saved summary is unchanged."
                        } else {
                            try {
                                val resolved = intent.resolveActivity(context.packageManager)
                                if (resolved == null) {
                                    chooserError = "No app on this device can receive shared images."
                                } else {
                                    onShareLaunched()
                                    context.startActivity(intent)
                                }
                            } catch (_: ActivityNotFoundException) {
                                chooserError = "No app on this device can receive shared images."
                            } catch (_: SecurityException) {
                                chooserError = "Could not grant temporary image access. Please try again."
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp),
                    shape = RoundedCornerShape(28.dp),
                ) {
                    Text(
                        text = "Share",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }

            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
            ) {
                Text(
                    text = "Cancel",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

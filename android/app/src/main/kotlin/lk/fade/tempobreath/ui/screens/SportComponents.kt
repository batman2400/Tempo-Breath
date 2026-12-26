package lk.fade.tempobreath.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lk.fade.tempobreath.ui.theme.TempoColors

/**
 * Signature TempoBreath sports gauge: a discrete segmented circular arc (never a breathing waveform).
 *
 * Each segment maps 1-to-1 to a step in Run/Walk, a second in Recovery, or a tempo second in Gym.
 * Respects [reducedMotion] by disabling outer halo strokes and keeping crisp discrete segments.
 */
@Composable
fun SegmentedBreathArc(
    firstPhaseSegments: Int,
    secondPhaseSegments: Int,
    isFirstPhaseActive: Boolean,
    activeStepInPhase: Int, // 1-based; 0 = idle preview / finding
    firstPhaseColor: Color,
    secondPhaseColor: Color,
    trackColor: Color = Color(0xFF213C4E),
    size: Dp = 236.dp,
    strokeWidth: Dp = 14.dp,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
    centerContent: @Composable () -> Unit,
) {
    val totalSegments = (firstPhaseSegments + secondPhaseSegments).coerceAtLeast(1)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx + 6.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            // 260-degree athletic dial opening cleanly at the bottom
            val startAngle = 140f
            val totalSweep = 260f
            val gapDeg = if (totalSegments <= 6) 8f else 5.5f
            val groupGapDeg = 6f
            val totalGapDeg = gapDeg * (totalSegments - 1) + groupGapDeg
            val segmentSweep = ((totalSweep - totalGapDeg) / totalSegments).coerceAtLeast(4f)

            var currentAngle = startAngle
            for (idx in 0 until totalSegments) {
                val isFirstGroup = idx < firstPhaseSegments
                val stepOneBased = if (isFirstGroup) idx + 1 else (idx - firstPhaseSegments) + 1
                val isCurrentGroup = (isFirstGroup == isFirstPhaseActive) && activeStepInPhase > 0
                val isLit = isCurrentGroup && stepOneBased <= activeStepInPhase
                val isCurrentHead = isCurrentGroup && stepOneBased == activeStepInPhase

                val baseColor = if (isFirstGroup) firstPhaseColor else secondPhaseColor
                val segmentColor = when {
                    activeStepInPhase == 0 -> baseColor.copy(alpha = 0.72f)
                    isLit -> baseColor
                    isCurrentGroup -> baseColor.copy(alpha = 0.28f)
                    else -> trackColor
                }

                // Subtle sports HUD glow behind the active leading segment (omitted when reducedMotion is on)
                if (isCurrentHead && !reducedMotion) {
                    drawArc(
                        color = baseColor.copy(alpha = 0.25f),
                        startAngle = currentAngle,
                        sweepAngle = segmentSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx * 1.85f, cap = StrokeCap.Round),
                    )
                }

                drawArc(
                    color = segmentColor,
                    startAngle = currentAngle,
                    sweepAngle = segmentSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )

                currentAngle += segmentSweep + gapDeg
                if (idx == firstPhaseSegments - 1) {
                    currentAngle += groupGapDeg
                }
            }
        }

        centerContent()
    }
}

/** Compact inline badge pill (e.g. "OFFLINE · READY", "QUIET CYCLE", "STAGE 1/4"). */
@Composable
fun SportPillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    dotColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                ),
            )
        }
    }
}

/** Precision athletic option pill (replaces plain default Material FilterChip). */
@Composable
fun SportOptionPill(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.background
    }
    val fgColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    }

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        contentColor = fgColor,
        border = BorderStroke(if (selected) 0.dp else 1.dp, borderColor),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Clean sports card with subtle hairline border and generous rounded corners. */
@Composable
fun SportCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    accentColor: Color? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = accentColor?.copy(alpha = 0.35f)
                ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f),
        ),
    ) {
        content()
    }
}

/** Clean athletic horizontal telemetry bar for S08 Summary metrics. */
@Composable
fun TelemetryProgressBar(
    fraction: Float,
    fillColor: Color,
    trackColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f),
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(fillColor),
        )
    }
}

/** Small geometric sports mode emblem drawn with Canvas (no external icon pack required). */
@Composable
fun ModeGlyphBadge(
    accentColor: Color,
    segments: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accentColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val stroke = 3.dp.toPx()
            val pad = stroke
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            val gap = 14f
            val sweep = (260f - gap * (segments - 1)) / segments.coerceAtLeast(1)
            var angle = 140f
            repeat(segments) {
                drawArc(
                    color = accentColor,
                    startAngle = angle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                angle += sweep + gap
            }
        }
    }
}

/** Tactile sports stepper row with circular/rounded increment controls for Gym setup. */
@Composable
fun SportStepperRow(
    label: String,
    valueText: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SportStepButton(
                symbol = "−",
                description = "Decrease $label",
                enabled = canDecrement,
                onClick = onDecrement,
            )
            Box(
                modifier = Modifier.width(56.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            SportStepButton(
                symbol = "+",
                description = "Increase $label",
                enabled = canIncrement,
                onClick = onIncrement,
            )
        }
    }
}

@Composable
private fun SportStepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifierForStepButton(description, enabled, onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.background.copy(alpha = 0.4f)
        },
        border = BorderStroke(
            1.dp,
            if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f)
            },
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = symbol,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
            )
        }
    }
}

private fun modifierForStepButton(
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
): Modifier = Modifier
    .size(48.dp)
    .clip(RoundedCornerShape(14.dp))
    .semantics { contentDescription = description }
    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)

/** Subtle vertical accent bar used on History rows and mode cards. */
@Composable
fun AccentRail(
    color: Color,
    height: Dp = 44.dp,
) {
    Box(
        modifier = Modifier
            .width(4.dp)
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(color),
    )
}

/** Dark cockpit hero gradient colors matching ui-ux.md. */
object SportSurfaces {
    val CockpitTop = TempoColors.DarkBackground
    val CockpitBottom = Color(0xFF102433)
    val HeroCardBg = TempoColors.DarkBackground
    val HeroCardInner = TempoColors.DarkSurface
}

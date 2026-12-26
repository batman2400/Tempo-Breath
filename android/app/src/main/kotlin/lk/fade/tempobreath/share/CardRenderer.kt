package lk.fade.tempobreath.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import lk.fade.tempobreath.engine.metrics.CadenceSummaryDisplay
import lk.fade.tempobreath.engine.metrics.CadenceWindows
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Single metric line rendered onto a redacted share card. */
data class ShareMetricRow(
    val label: String,
    val valueText: String,
    val denominatorText: String,
    val barFraction: Float? = null,
    val isAccentSecondary: Boolean = false,
    val isAttention: Boolean = false,
)

/**
 * Strictly allowlisted data rendered onto S10 Share Preview cards.
 *
 * Allowed: mode, active duration, eligible summary figures with denominators, and honest disclosure.
 * Strictly omitted: personal names, dates/timestamps, internal session IDs, device info, routes, and raw traces.
 */
data class ShareCardPayload(
    val modeLabel: String,
    val activeDurationLabel: String,
    val metrics: List<ShareMetricRow>,
    val footnote: String,
) {
    /** Concatenates all text rendered on the image so tests can assert strict allowlist / non-leakage. */
    fun allRenderedText(): String = buildString {
        appendLine("TempoBreath")
        appendLine(modeLabel)
        appendLine(activeDurationLabel)
        metrics.forEach { m ->
            appendLine(m.label)
            appendLine(m.valueText)
            appendLine(m.denominatorText)
        }
        appendLine(footnote)
    }

    companion object {
        /**
         * Builds an allowlisted payload strictly from a saved, FINISHED, non-demo, non-synthetic summary.
         * Returns null for Demo, Synthetic, Active, or Interrupted records so they can NEVER reach S10.
         */
        fun fromSummary(summary: SessionSummary): ShareCardPayload? {
            if (summary.status != SessionStatus.FINISHED) return null
            if (summary.mode == SessionMode.DEMO) return null
            if (summary.sourceType == StepSourceType.DEMO || summary.sourceType == StepSourceType.SYNTHETIC_TEST) {
                return null
            }

            val durationLabel = "${formatMmSs(summary.activeDurationMs)} active"
            return when (summary.mode) {
                SessionMode.RUN_WALK -> {
                    val counts = summary.counts
                    val metrics = if (counts != null) {
                        when (val display = CadenceWindows.formatDisplay(counts)) {
                            is CadenceSummaryDisplay.Normal -> listOf(
                                ShareMetricRow(
                                    label = "Cadence stability",
                                    valueText = "${display.stabilityPercent}%",
                                    denominatorText = "${counts.steady} of ${counts.measured} measured steady",
                                    barFraction = display.stabilityPercent / 100f,
                                    isAccentSecondary = false,
                                ),
                                ShareMetricRow(
                                    label = "Signal coverage",
                                    valueText = "${display.coveragePercent}%",
                                    denominatorText = "${counts.measured} of ${counts.complete} measured",
                                    barFraction = display.coveragePercent / 100f,
                                    isAccentSecondary = true,
                                ),
                            )

                            is CadenceSummaryDisplay.LimitedSignal -> listOf(
                                ShareMetricRow(
                                    label = "Limited signal",
                                    valueText = "${display.coveragePercent}% coverage",
                                    denominatorText = "${counts.measured} of ${counts.complete} measured · ${counts.steady} of ${counts.measured} steady",
                                    barFraction = display.coveragePercent / 100f,
                                    isAttention = true,
                                ),
                            )

                            is CadenceSummaryDisplay.InsufficientSignal -> listOf(
                                ShareMetricRow(
                                    label = "Insufficient signal",
                                    valueText = "0% coverage",
                                    denominatorText = "0 of ${counts.complete} measured",
                                    isAttention = true,
                                ),
                            )

                            is CadenceSummaryDisplay.TooShort -> listOf(
                                ShareMetricRow(
                                    label = "Too short to measure",
                                    valueText = "—",
                                    denominatorText = "0 of 0 ten-second windows completed",
                                ),
                            )
                        }
                    } else {
                        listOf(
                            ShareMetricRow(
                                label = "Too short to measure",
                                valueText = "—",
                                denominatorText = "0 of 0 ten-second windows completed",
                            ),
                        )
                    }

                    ShareCardPayload(
                        modeLabel = "Run/Walk",
                        activeDurationLabel = durationLabel,
                        metrics = metrics,
                        footnote = "Measures steps only. TempoBreath cannot sense breathing.",
                    )
                }

                SessionMode.GYM -> ShareCardPayload(
                    modeLabel = "Gym",
                    activeDurationLabel = durationLabel,
                    metrics = listOf(
                        ShareMetricRow(
                            label = "Completed intervals",
                            valueText = "${summary.completedTimerIntervals ?: 0}",
                            denominatorText = "Movement tempo timer",
                        ),
                    ),
                    footnote = "Reports active timer duration and completed intervals only.",
                )

                SessionMode.RECOVERY -> ShareCardPayload(
                    modeLabel = "Recovery",
                    activeDurationLabel = durationLabel,
                    metrics = listOf(
                        ShareMetricRow(
                            label = "Completed cycles",
                            valueText = "${summary.completedTimerIntervals ?: 0} of 6",
                            denominatorText = "4s inhale · 6s exhale timer",
                        ),
                    ),
                    footnote = "Reports active timer duration and completed cycles only.",
                )

                SessionMode.DEMO -> null
            }
        }

        private fun formatMmSs(durationMs: Long): String {
            val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}

sealed interface ShareRenderResult {
    data class Ready(
        val sessionId: SessionId,
        val payload: ShareCardPayload,
        val file: File,
        val contentUri: Uri,
        val bitmap: Bitmap,
    ) : ShareRenderResult

    data class Failed(val message: String) : ShareRenderResult
}

/**
 * Renders redacted PNG summary cards into internal cache `cacheDir/share_cards/` and exposes
 * them strictly through the narrowly scoped FileProvider with temporary single-URI read grants.
 */
class CardRenderer(
    private val context: Context,
    private val nowWallMs: () -> Long = { System.currentTimeMillis() },
) {
    private val simulatedFailures = AtomicInteger(0)

    val shareDirectory: File
        get() = File(context.cacheDir, SHARE_DIR_NAME).apply { mkdirs() }

    val authority: String
        get() = "${context.packageName}.share.fileprovider"

    /** Test hook to verify S10 renderer failure handling without losing saved summaries. */
    fun failNextRenderForTest(count: Int = 1) {
        simulatedFailures.set(count.coerceAtLeast(0))
    }

    /** Computes an opaque, non-reversible filename so internal session UUIDs never leak in shared URIs. */
    fun fileForSession(sessionId: SessionId): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("tempobreath-card:${sessionId.value}".toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return File(shareDirectory, "tempobreath-summary-$hex.png")
    }

    fun hasCachedPreview(sessionId: SessionId): Boolean = fileForSession(sessionId).exists()

    fun listCachedFiles(): List<File> =
        shareDirectory.listFiles()?.filter { it.isFile } ?: emptyList()

    fun deletePreviewForSession(sessionId: SessionId): Boolean {
        val target = fileForSession(sessionId)
        return if (target.exists()) target.delete() else false
    }

    fun clearAllPreviews(): Int {
        var deleted = 0
        listCachedFiles().forEach { file ->
            if (file.delete()) deleted++
        }
        return deleted
    }

    fun pruneExpired(maxAgeMs: Long = DEFAULT_PREVIEW_TTL_MS): Int {
        val cutoff = nowWallMs() - maxAgeMs
        var deleted = 0
        listCachedFiles().forEach { file ->
            if (file.lastModified() < cutoff) {
                if (file.delete()) deleted++
            }
        }
        return deleted
    }

    fun render(summary: SessionSummary): ShareRenderResult {
        val payload = ShareCardPayload.fromSummary(summary)
            ?: return ShareRenderResult.Failed("Only saved finished sessions can be shared.")

        if (simulatedFailures.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
            return ShareRenderResult.Failed("Could not render share card. Your saved summary is safe.")
        }

        pruneExpired()
        val outputFile = fileForSession(summary.sessionId)
        val tempFile = File(shareDirectory, "${outputFile.name}.tmp")

        return try {
            val bitmap = drawCardBitmap(payload)
            FileOutputStream(tempFile).use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "PNG compression failed"
                }
                stream.flush()
            }
            if (outputFile.exists()) {
                outputFile.delete()
            }
            check(tempFile.renameTo(outputFile)) { "Could not finalize preview file" }
            outputFile.setLastModified(nowWallMs())

            val uri = FileProvider.getUriForFile(context, authority, outputFile)
            ShareRenderResult.Ready(
                sessionId = summary.sessionId,
                payload = payload,
                file = outputFile,
                contentUri = uri,
                bitmap = bitmap,
            )
        } catch (t: Throwable) {
            tempFile.delete()
            ShareRenderResult.Failed(t.message ?: "Could not render share card. Your saved summary is safe.")
        }
    }

    /** Creates an ACTION_SEND intent scoped to a single PNG URI with a temporary read grant. */
    fun buildShareIntent(contentUri: Uri): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = android.content.ClipData.newRawUri("TempoBreath summary card", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share TempoBreath summary").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun drawCardBitmap(payload: ShareCardPayload): Bitmap {
        val width = CARD_WIDTH_PX
        val height = CARD_HEIGHT_PX
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Deep dark-teal athletic gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                Color.parseColor("#0B1924"),
                Color.parseColor("#142A38"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle outer border card frame
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#254558")
        }
        canvas.drawRoundRect(RectF(36f, 36f, width - 36f, height - 36f), 44f, 44f, framePaint)

        // 2. Top header: TempoBreath wordmark + miniature 3:2 discrete segmented arc emblem
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#61E6CF")
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.04f
        }
        canvas.drawText("TempoBreath", 88f, 138f, brandPaint)

        drawMiniSegmentedArc(canvas, cx = width - 142f, cy = 128f, radius = 44f)

        // 3. Mode badge + Hero duration
        val modePillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B394B")
        }
        val modeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#61E6CF")
            textSize = 34f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val modeUpper = payload.modeLabel.uppercase(Locale.US)
        val pillWidth = modeTextPaint.measureText(modeUpper) + 64f
        canvas.drawRoundRect(RectF(88f, 198f, 88f + pillWidth, 264f), 33f, 33f, modePillPaint)
        canvas.drawText(modeUpper, 120f, 243f, modeTextPaint)

        val durationPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F3FAFC")
            textSize = 102f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(payload.activeDurationLabel, 88f, 392f, durationPaint)

        // 4. Metric panels
        var cursorY = 468f
        val panelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#132836")
        }
        val panelStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.parseColor("#244356")
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B6CED8")
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 72f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val denomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B6CED8")
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#213C4E")
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        payload.metrics.forEach { metric ->
            val accentColor = when {
                metric.isAttention -> Color.parseColor("#FFD380")
                metric.isAccentSecondary -> Color.parseColor("#91BCFF")
                else -> Color.parseColor("#61E6CF")
            }
            val panelHeight = if (metric.barFraction != null) 256f else 224f
            val rect = RectF(88f, cursorY, width - 88f, cursorY + panelHeight)
            canvas.drawRoundRect(rect, 32f, 32f, panelBgPaint)
            canvas.drawRoundRect(rect, 32f, 32f, panelStrokePaint)

            canvas.drawText(metric.label, 128f, cursorY + 66f, labelPaint)

            valuePaint.color = accentColor
            canvas.drawText(metric.valueText, 128f, cursorY + 148f, valuePaint)

            if (metric.barFraction != null) {
                val barTop = cursorY + 172f
                val barLeft = 128f
                val barRight = width - 128f
                val barRect = RectF(barLeft, barTop, barRight, barTop + 18f)
                canvas.drawRoundRect(barRect, 9f, 9f, trackPaint)

                val clamped = metric.barFraction.coerceIn(0f, 1f)
                if (clamped > 0f) {
                    fillPaint.color = accentColor
                    val fillRight = barLeft + (barRight - barLeft) * clamped
                    canvas.drawRoundRect(
                        RectF(barLeft, barTop, fillRight.coerceAtLeast(barLeft + 18f), barTop + 18f),
                        9f,
                        9f,
                        fillPaint,
                    )
                }
                canvas.drawText(metric.denominatorText, 128f, cursorY + 230f, denomPaint)
            } else {
                canvas.drawText(metric.denominatorText, 128f, cursorY + 198f, denomPaint)
            }

            cursorY += panelHeight + 32f
        }

        // 5. Honest measurement disclosure footer (no name, timestamp, device, or internal ID)
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#244356")
            strokeWidth = 2f
        }
        canvas.drawLine(88f, height - 180f, width - 88f, height - 180f, dividerPaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8FA9B5")
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(payload.footnote, 88f, height - 122f, footerPaint)
        canvas.drawText("Offline summary · No personal or location data included", 88f, height - 82f, footerPaint)

        return bitmap
    }

    private fun drawMiniSegmentedArc(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
        }
        val segments = listOf(
            Triple(138f, 36f, Color.parseColor("#61E6CF")),
            Triple(193f, 36f, Color.parseColor("#61E6CF")),
            Triple(248f, 36f, Color.parseColor("#61E6CF")),
            Triple(310f, 36f, Color.parseColor("#91BCFF")),
            Triple(365f, 36f, Color.parseColor("#91BCFF")),
        )
        segments.forEach { (start, sweep, color) ->
            paint.color = color
            canvas.drawArc(oval, start, sweep, false, paint)
        }
    }

    companion object {
        const val SHARE_DIR_NAME = "share_cards"
        const val CARD_WIDTH_PX = 1080
        const val CARD_HEIGHT_PX = 1350
        const val DEFAULT_PREVIEW_TTL_MS = 15L * 60L * 1_000L // 15 minutes
    }
}

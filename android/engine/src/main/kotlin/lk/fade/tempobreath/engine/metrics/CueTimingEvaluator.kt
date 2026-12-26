package lk.fade.tempobreath.engine.metrics

import lk.fade.tempobreath.engine.model.Phase
import kotlin.math.abs
import kotlin.math.ceil

/** Intended cue ordinal paired to its designated footfall timestamp (never nearest-step after the fact). */
data class IntendedCueEvent(
    val ordinal: Int,
    val cycle: Long,
    val phase: Phase,
    val intendedStep: Long,
    val intendedFootfallNs: Long,
)

/** Independently observed physical cue onset carrying its ordinal match. */
data class ObservedCueEvent(
    val ordinal: Int,
    val observedOnsetNs: Long,
)

/** Timing error summary matching verification.md#device-trials formulas. */
data class TimingEvaluation(
    val intendedCount: Int,
    val matchedCount: Int,
    val missedCount: Int,
    val duplicateCount: Int,
    val signedErrorsMs: List<Double>,
    val medianAbsErrorMs: Double?,
    val p95AbsErrorMs: Double?,
) {
    val missRatePercent: Double
        get() = if (intendedCount > 0) (100.0 * missedCount) / intendedCount else 0.0
}

/**
 * Evaluates physical cue onset timing strictly by ordinal pairing (implementation.md & verification.md).
 * Also computes fixed-reference step cadence stability for Phase 3 T07 verification, proving
 * output timing shifts never alter step cadence stability.
 */
object CueTimingEvaluator {

    fun evaluate(
        intended: List<IntendedCueEvent>,
        observed: List<ObservedCueEvent>,
    ): TimingEvaluation {
        val observedByOrdinal = observed.groupBy { it.ordinal }
        val signedErrorsMs = mutableListOf<Double>()
        var missed = 0
        var duplicates = 0

        for (target in intended) {
            val matches = observedByOrdinal[target.ordinal].orEmpty()
            if (matches.isEmpty()) {
                missed += 1
            } else {
                if (matches.size > 1) {
                    duplicates += matches.size - 1
                }
                val firstObserved = matches.first()
                val signedErrorMs = (firstObserved.observedOnsetNs - target.intendedFootfallNs) / 1_000_000.0
                signedErrorsMs += signedErrorMs
            }
        }

        val absSorted = signedErrorsMs.map { abs(it) }.sorted()
        val medianAbs = if (absSorted.isEmpty()) {
            null
        } else {
            val n = absSorted.size
            if (n % 2 == 1) absSorted[n / 2] else (absSorted[n / 2 - 1] + absSorted[n / 2]) / 2.0
        }

        // Verification.md: 1-based position ceil(0.95 * matched)
        val p95Abs = if (absSorted.isEmpty()) {
            null
        } else {
            val oneBasedIdx = ceil(0.95 * absSorted.size).toInt().coerceIn(1, absSorted.size)
            absSorted[oneBasedIdx - 1]
        }

        return TimingEvaluation(
            intendedCount = intended.size,
            matchedCount = signedErrorsMs.size,
            missedCount = missed,
            duplicateCount = duplicates,
            signedErrorsMs = signedErrorsMs,
            medianAbsErrorMs = medianAbs,
            p95AbsErrorMs = p95Abs,
        )
    }

    /**
     * Phase 3 fixed-reference cadence stability check (used for T07 before Phase 4 rolling windows).
     * Depends strictly on step timestamps and never on cue playback timestamps.
     */
    fun fixedReferenceStabilityPercent(
        stepTimestampsNs: List<Long>,
        referenceCadenceSpm: Double,
        toleranceRatio: Double = 0.05,
        windowDurationNs: Long = 10_000_000_000L,
    ): Double {
        if (stepTimestampsNs.size < 6 || referenceCadenceSpm <= 0.0) return 0.0
        val startNs = stepTimestampsNs.first()
        val endNs = stepTimestampsNs.last()
        val completeWindows = ((endNs - startNs) / windowDurationNs).toInt()
        if (completeWindows <= 0) return 0.0

        var measured = 0
        var steady = 0
        for (w in 0 until completeWindows) {
            val wStart = startNs + w * windowDurationNs
            val wEnd = wStart + windowDurationNs
            val inWindow = stepTimestampsNs.filter { it >= wStart && it < wEnd }
            if (inWindow.size >= 6) {
                val spanNs = inWindow.last() - inWindow.first()
                if (spanNs > 0L) {
                    measured += 1
                    val observedSpm = (60_000_000_000.0 * (inWindow.size - 1)) / spanNs.toDouble()
                    if (abs(observedSpm - referenceCadenceSpm) <= toleranceRatio * referenceCadenceSpm) {
                        steady += 1
                    }
                }
            }
        }
        return if (measured > 0) (100.0 * steady) / measured else 0.0
    }
}

package lk.fade.tempobreath.engine.metrics

import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.Step
import kotlin.math.abs
import kotlin.math.roundToInt

/** Reason why a complete 10-second window was unmeasured. */
enum class WindowUnmeasuredReason {
    NO_TARGET,
    LOCK_LOST,
    TOO_FEW_STEPS,
}

/** One complete 10-second scoring window (Room-ready shape for Phase 5). */
data class WindowRecord(
    val ordinal: Int,
    val targetSpm: Double?,
    val observedSpm: Double?,
    val unmeasuredReason: WindowUnmeasuredReason?,
    val steady: Boolean?,
) {
    val isMeasured: Boolean
        get() = unmeasuredReason == null && targetSpm != null && observedSpm != null && steady != null
}

/** Honest display states for S08 Summary per architecture.md & ui-ux.md (T10). */
sealed interface CadenceSummaryDisplay {
    val counts: Counts

    data class TooShort(override val counts: Counts) : CadenceSummaryDisplay

    data class InsufficientSignal(
        override val counts: Counts,
        val coveragePercent: Int,
    ) : CadenceSummaryDisplay

    data class LimitedSignal(
        override val counts: Counts,
        val coveragePercent: Int,
    ) : CadenceSummaryDisplay

    data class Normal(
        override val counts: Counts,
        val coveragePercent: Int,
        val stabilityPercent: Int,
    ) : CadenceSummaryDisplay
}

/** Immutable state of the live Run/Walk 10-second cadence window tracker. */
data class CadenceWindowState(
    val enabled: Boolean = false,
    val completedWindows: List<WindowRecord> = emptyList(),
    // Active unpaused segment state (null while paused or idle)
    val segmentStartNs: Long? = null,
    val currentWindowStartNs: Long? = null,
    val currentWindowTargetSpm: Double? = null,
    val currentWindowLockIntact: Boolean = false,
    val currentWindowStepTimestampsNs: List<Long> = emptyList(),
    // Uninterrupted lock chain within the current segment (for freezing next opening target)
    val lockActive: Boolean = false,
    val lastStepTsNs: Long? = null,
    val consecutiveIntervalsNs: List<Long> = emptyList(),
) {
    fun counts(): Counts {
        val complete = completedWindows.size
        val measured = completedWindows.count { it.isMeasured }
        val steady = completedWindows.count { it.steady == true }
        return Counts(complete = complete, measured = measured, steady = steady)
    }
}

/**
 * Pure Cadence Stability v1 engine implementing architecture.md#cadence-stability-v1 and T09–T11.
 *
 * Rules:
 * 1. Partitions each unpaused live Run/Walk segment from Start or Resume into half-open 10 s intervals.
 *    Counts every complete interval (including acquisition and lost signal). Discards partial tails on pause/finish.
 * 2. At each opening boundary, freezes `target = 60e9 / median(6 latest consecutive valid intervals ending strictly before it)`
 *    from the current uninterrupted lock. Missing target => unmeasured (first window of every segment).
 * 3. Requires lock throughout the window and >= 6 steps inside it.
 *    `observed = 60e9 * (count - 1) / (lastNs - firstNs)`.
 *    Steady iff `abs(observed - target) <= 0.05 * target` (inclusive, compared before rounding).
 * 4. Suppression: C = 0 => TooShort; M = 0 with C > 0 => InsufficientSignal;
 *    stability shown ONLY when `M >= 3` and `5 * M >= 3 * C`. Percentages rounded to nearest int for display only.
 */
object CadenceWindows {

    /** Pure inclusive stability check matching T09 (exact comparison before rounding). */
    fun isObservedSteady(
        targetSpm: Double,
        observedSpm: Double,
        toleranceRatio: Double = 0.05,
    ): Boolean {
        if (targetSpm <= 0.0 || observedSpm <= 0.0) return false
        val diff = abs(observedSpm - targetSpm)
        return if (toleranceRatio == 0.05) {
            // Multiply by 20 to eliminate IEEE-754 representation drift on 0.05
            diff * 20.0 <= targetSpm
        } else {
            diff <= toleranceRatio * targetSpm
        }
    }

    /** Formats [Counts] into the exact S08 presentation state matching T10 and ui-ux.md. */
    fun formatDisplay(
        counts: Counts,
        config: EngineConfig = EngineConfig(),
    ): CadenceSummaryDisplay {
        val c = counts.complete
        val m = counts.measured
        val s = counts.steady

        if (c == 0) {
            return CadenceSummaryDisplay.TooShort(counts)
        }
        val coveragePercent = ((100.0 * m) / c.toDouble()).roundToInt()
        if (m == 0) {
            return CadenceSummaryDisplay.InsufficientSignal(counts, coveragePercent = coveragePercent)
        }

        val eligible = m >= config.minMeasuredWindowsForStability &&
            (config.minCoverageDenominator * m >= config.minCoverageNumerator * c)
        if (!eligible) {
            return CadenceSummaryDisplay.LimitedSignal(counts, coveragePercent = coveragePercent)
        }

        val stabilityPercent = ((100.0 * s) / m.toDouble()).roundToInt()
        return CadenceSummaryDisplay.Normal(
            counts = counts,
            coveragePercent = coveragePercent,
            stabilityPercent = stabilityPercent,
        )
    }

    fun startSegment(
        state: CadenceWindowState,
        segmentStartNs: Long,
    ): CadenceWindowState {
        if (!state.enabled) return state
        return state.copy(
            segmentStartNs = segmentStartNs,
            currentWindowStartNs = segmentStartNs,
            // Opening window of every segment has no intervals strictly before it => unmeasured target
            currentWindowTargetSpm = null,
            currentWindowLockIntact = false,
            currentWindowStepTimestampsNs = emptyList(),
            lockActive = false,
            lastStepTsNs = null,
            consecutiveIntervalsNs = emptyList(),
        )
    }

    /** Advances complete 10 s windows up to [nowNs] without ingesting any future sample. */
    fun advanceTo(
        state: CadenceWindowState,
        nowNs: Long,
        config: EngineConfig = EngineConfig(),
    ): CadenceWindowState {
        if (!state.enabled) return state
        val windowStart = state.currentWindowStartNs ?: return state
        val winDur = config.windowDurationNs

        var current = state
        var wStart = windowStart
        while (nowNs >= wStart + winDur) {
            val closed = closeWindow(current, config)
            val nextStart = wStart + winDur
            // Freeze target strictly from uninterrupted lock intervals ending before nextStart
            val nextTarget = if (current.lockActive &&
                current.consecutiveIntervalsNs.size >= config.lockIntervalsRequired
            ) {
                val lastSix = current.consecutiveIntervalsNs.takeLast(config.lockIntervalsRequired)
                val medNs = medianLong(lastSix)
                if (medNs > 0L) 60_000_000_000.0 / medNs.toDouble() else null
            } else {
                null
            }
            current = current.copy(
                completedWindows = current.completedWindows + closed,
                currentWindowStartNs = nextStart,
                currentWindowTargetSpm = nextTarget,
                currentWindowLockIntact = current.lockActive && nextTarget != null,
                currentWindowStepTimestampsNs = emptyList(),
            )
            wStart = nextStart
        }
        return current
    }

    /** Ingests a step event inside the active live segment, advancing any elapsed windows first. */
    fun onStep(
        state: CadenceWindowState,
        step: Step,
        config: EngineConfig = EngineConfig(),
    ): CadenceWindowState {
        if (!state.enabled || state.currentWindowStartNs == null) return state

        // Step 1: Close all complete windows ending <= step.tNs BEFORE this step enters history!
        var current = advanceTo(state, step.tNs, config)

        // Step 2: Update uninterrupted interval chain
        val prevTs = current.lastStepTsNs
        val updatedIntervals = if (prevTs != null && step.tNs > prevTs) {
            val dt = step.tNs - prevTs
            if (dt in config.minStepIntervalNs..config.maxStepIntervalNs) {
                (current.consecutiveIntervalsNs + dt).takeLast(config.lockIntervalsRequired)
            } else {
                emptyList()
            }
        } else if (prevTs == null) {
            emptyList()
        } else {
            emptyList()
        }

        // Step 3: Check lock status inside the current half-open window [wStart, wStart + 10s)
        val newLockActive = step.locked
        val lockIntactInWindow = current.currentWindowLockIntact && newLockActive
        val updatedWindowSteps = if (step.tNs >= current.currentWindowStartNs!!) {
            current.currentWindowStepTimestampsNs + step.tNs
        } else {
            current.currentWindowStepTimestampsNs
        }

        // If lock just broke (unlocked step after being locked), clear consecutive chain
        val finalIntervals = if (!newLockActive && current.lockActive) {
            emptyList()
        } else {
            updatedIntervals
        }

        return current.copy(
            lockActive = newLockActive,
            lastStepTsNs = step.tNs,
            consecutiveIntervalsNs = finalIntervals,
            currentWindowLockIntact = lockIntactInWindow,
            currentWindowStepTimestampsNs = updatedWindowSteps,
        )
    }

    /** Marks signal loss at [atNs], invalidating the current window and breaking lock chain. */
    fun onSignalLost(
        state: CadenceWindowState,
        atNs: Long,
        config: EngineConfig = EngineConfig(),
    ): CadenceWindowState {
        if (!state.enabled || state.currentWindowStartNs == null) return state
        val current = advanceTo(state, atNs, config)
        return current.copy(
            lockActive = false,
            lastStepTsNs = null,
            consecutiveIntervalsNs = emptyList(),
            currentWindowLockIntact = false,
        )
    }

    /** Closes all complete windows up to [atNs] and discards any partial tail (Pause / Finish). */
    fun endSegment(
        state: CadenceWindowState,
        atNs: Long,
        config: EngineConfig = EngineConfig(),
    ): CadenceWindowState {
        if (!state.enabled || state.currentWindowStartNs == null) return state
        val advanced = advanceTo(state, atNs, config)
        return advanced.copy(
            segmentStartNs = null,
            currentWindowStartNs = null,
            currentWindowTargetSpm = null,
            currentWindowLockIntact = false,
            currentWindowStepTimestampsNs = emptyList(),
            lockActive = false,
            lastStepTsNs = null,
            consecutiveIntervalsNs = emptyList(),
        )
    }

    private fun closeWindow(
        state: CadenceWindowState,
        config: EngineConfig,
    ): WindowRecord {
        val ordinal = state.completedWindows.size + 1
        val target = state.currentWindowTargetSpm
        if (target == null) {
            return WindowRecord(
                ordinal = ordinal,
                targetSpm = null,
                observedSpm = null,
                unmeasuredReason = WindowUnmeasuredReason.NO_TARGET,
                steady = null,
            )
        }
        if (!state.currentWindowLockIntact) {
            return WindowRecord(
                ordinal = ordinal,
                targetSpm = target,
                observedSpm = null,
                unmeasuredReason = WindowUnmeasuredReason.LOCK_LOST,
                steady = null,
            )
        }
        val steps = state.currentWindowStepTimestampsNs
        if (steps.size < config.minStepsPerWindow || steps.last() <= steps.first()) {
            return WindowRecord(
                ordinal = ordinal,
                targetSpm = target,
                observedSpm = null,
                unmeasuredReason = WindowUnmeasuredReason.TOO_FEW_STEPS,
                steady = null,
            )
        }
        val spanNs = steps.last() - steps.first()
        val observedSpm = (60_000_000_000.0 * (steps.size - 1)) / spanNs.toDouble()
        val steady = isObservedSteady(
            targetSpm = target,
            observedSpm = observedSpm,
            toleranceRatio = config.stabilityToleranceRatio,
        )
        return WindowRecord(
            ordinal = ordinal,
            targetSpm = target,
            observedSpm = observedSpm,
            unmeasuredReason = null,
            steady = steady,
        )
    }

    private fun medianLong(values: List<Long>): Long {
        val sorted = values.sorted()
        val n = sorted.size
        if (n == 0) return 0L
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2L
    }
}

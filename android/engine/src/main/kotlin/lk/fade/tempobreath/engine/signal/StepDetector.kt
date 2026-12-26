package lk.fade.tempobreath.engine.signal

import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.Sample
import lk.fade.tempobreath.engine.model.SignalLossReason
import lk.fade.tempobreath.engine.model.Step
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Raw accelerometer sample paired with its separate host arrival timestamp. */
data class TimestampedSample(
    val sample: Sample,
    val arrivalNs: Long,
)

/** Live diagnostic metrics surfaced in the debug-only sensor diagnostics view. */
data class DetectorDiagnostics(
    val measuredSampleRateHz: Double = 0.0,
    val totalSamplesReceived: Long = 0L,
    val detectedSteps: Long = 0L,
    val cadenceSpm: Int? = null,
    val isLocked: Boolean = false,
    val intervalsInChain: Int = 0,
    val dispersionRatio: Double? = null,
    val lastEventDelayMs: Double = 0.0,
    val maxEventDelayMs: Double = 0.0,
    val lastLossReason: SignalLossReason? = null,
    val queueOverflows: Int = 0,
    val inMemoryTraceSize: Int = 0,
)

/**
 * Pure Kotlin step detector implementing architecture.md#detect-lock-and-recover.
 *
 * Pipeline:
 * 1. Validate monotonic event timestamp, delivery gap (<= 250 ms), and arrival lag (<= 250 ms).
 * 2. Compute acceleration magnitude, remove gravity with a 0.7 Hz high-pass baseline,
 *    and smooth the residual with a 3.5 Hz low-pass filter.
 * 3. Detect local maxima with parabolic sub-sample refinement above an adaptive noise floor
 *    and suppress duplicates within 280 ms.
 * 4. Accept intervals in 300-1,200 ms, lock after 6 consecutive plausible intervals with
 *    MAD / median <= 0.12 (7th credible peak), and estimate period from their median.
 * 5. Lose lock via sample checks OR an independent [checkWatchdog] timer on delivery gap > 250 ms,
 *    arrival lag > 250 ms, invalid interval, dispersion > 0.12, queue overflow, or no step for
 *    1.6 estimated periods. Never expands stale samples into a burst.
 */
class StepDetector(
    private val config: EngineConfig = EngineConfig(),
    private val maxTraceBufferSize: Int = 3_000,
) {
    private val tauHighPassSec: Double = 1.0 / (2.0 * PI * config.passbandLowHz)
    private val tauLowPassSec: Double = 1.0 / (2.0 * PI * config.passbandHighHz)

    private var lastSampleTsNs: Long? = null
    private var lastArrivalNs: Long? = null
    private var gravityBaseline: Double? = null
    private var smoothedResidual: Double = 0.0
    private var noiseAbsEma: Double = 0.0

    // 3-point local peak buffer
    private var prev2Val: Double? = null
    private var prev1Val: Double? = null
    private var prev1TsNs: Long = 0L
    private var prev2TsNs: Long = 0L

    // Interval chain, bout confirmation & lock state
    private var lastPeakTsNs: Long? = null
    private val recentIntervalsNs = ArrayDeque<Long>()
    private val pendingBoutPeakTsNs = ArrayDeque<Long>()
    private var boutConfirmed: Boolean = false
    private var isLocked: Boolean = false
    private var estimatedPeriodNs: Long? = null
    private var lastDispersion: Double? = null

    // Monotonic step counter & diagnostics
    private var totalSamples: Long = 0L
    private var nextStepIndex: Long = 0L
    private var measuredRateHz: Double = 0.0
    private var emaSampleDtSec: Double? = null
    private var lastDelayMs: Double = 0.0
    private var maxDelayMs: Double = 0.0
    private var lastLossReason: SignalLossReason? = null
    private var overflowCount: Int = 0

    // Raw trace retained in memory only by default
    private val inMemoryTrace = ArrayDeque<TimestampedSample>(maxTraceBufferSize.coerceAtMost(256))

    val locked: Boolean
        get() = isLocked

    val currentPeriodNs: Long?
        get() = estimatedPeriodNs

    fun diagnostics(): DetectorDiagnostics {
        val cadence = estimatedPeriodNs?.takeIf { it > 0L && isLocked }?.let {
            (60_000_000_000.0 / it.toDouble()).roundToInt()
        }
        return DetectorDiagnostics(
            measuredSampleRateHz = measuredRateHz,
            totalSamplesReceived = totalSamples,
            detectedSteps = nextStepIndex,
            cadenceSpm = cadence,
            isLocked = isLocked,
            intervalsInChain = recentIntervalsNs.size,
            dispersionRatio = lastDispersion,
            lastEventDelayMs = lastDelayMs,
            maxEventDelayMs = maxDelayMs,
            lastLossReason = lastLossReason,
            queueOverflows = overflowCount,
            inMemoryTraceSize = inMemoryTrace.size,
        )
    }

    fun snapshotTrace(): List<TimestampedSample> = inMemoryTrace.toList()

    /** Clears all counts, traces, and detector state (used by diagnostics Reset). */
    fun resetAll() {
        resetSignalAndLockState()
        totalSamples = 0L
        nextStepIndex = 0L
        measuredRateHz = 0.0
        emaSampleDtSec = null
        lastDelayMs = 0.0
        maxDelayMs = 0.0
        lastLossReason = null
        overflowCount = 0
        inMemoryTrace.clear()
    }

    /** Called by the sensor adapter when its bounded sample queue overflows. */
    fun onQueueOverflow(atNs: Long): StepInputEvent.SignalLost? {
        overflowCount += 1
        val wasLocked = isLocked
        resetSignalAndLockState()
        lastLossReason = SignalLossReason.QUEUE_OVERFLOW
        return if (wasLocked) {
            StepInputEvent.SignalLost(tNs = atNs, reason = SignalLossReason.QUEUE_OVERFLOW)
        } else {
            null
        }
    }

    /**
     * Independent watchdog check that must be invoked periodically even when zero sensor
     * callbacks arrive. Detects sensor stalls (> 250 ms) and missing steps (> 1.6 periods).
     */
    fun checkWatchdog(nowNs: Long): StepInputEvent.SignalLost? {
        val prevArrival = lastArrivalNs
        if (prevArrival != null && (nowNs - prevArrival) > config.maxDeliveryGapNs) {
            val wasLocked = isLocked
            if (wasLocked || recentIntervalsNs.isNotEmpty() || lastPeakTsNs != null) {
                resetSignalAndLockState()
                if (wasLocked) {
                    lastLossReason = SignalLossReason.SENSOR_GAP
                    return StepInputEvent.SignalLost(tNs = nowNs, reason = SignalLossReason.SENSOR_GAP)
                }
            }
            return null
        }

        val period = estimatedPeriodNs
        val lastPeak = lastPeakTsNs
        if (isLocked && period != null && lastPeak != null) {
            val timeoutNs = (period.toDouble() * config.watchdogPeriodMultiplier).toLong()
            if ((nowNs - lastPeak) > timeoutNs) {
                resetSignalAndLockState()
                lastLossReason = SignalLossReason.WATCHDOG_TIMEOUT
                return StepInputEvent.SignalLost(tNs = nowNs, reason = SignalLossReason.WATCHDOG_TIMEOUT)
            }
        }
        return null
    }

    /** Processes one timestamped accelerometer sample and returns zero or more step/loss events. */
    fun process(input: TimestampedSample): List<StepInputEvent> {
        val sample = input.sample
        val arrivalNs = input.arrivalNs
        totalSamples += 1L
        recordInMemoryTrace(input)

        val rawLagNs = (arrivalNs - sample.tNs).coerceAtLeast(0L)
        lastDelayMs = rawLagNs / 1_000_000.0
        if (lastDelayMs > maxDelayMs) {
            maxDelayMs = lastDelayMs
        }

        val events = mutableListOf<StepInputEvent>()

        // 1. Check arrival staleness (> 250 ms late -> reject batch, never burst)
        if (rawLagNs > config.maxArrivalLagNs) {
            val wasLocked = isLocked
            resetSignalAndLockState()
            lastLossReason = SignalLossReason.LATE_ARRIVAL
            if (wasLocked) {
                events += StepInputEvent.SignalLost(tNs = arrivalNs, reason = SignalLossReason.LATE_ARRIVAL)
            }
            return events
        }

        // 2. Check out-of-order / non-monotonic sample timestamps
        val prevTs = lastSampleTsNs
        if (prevTs != null && sample.tNs <= prevTs) {
            val wasLocked = isLocked
            resetSignalAndLockState()
            lastLossReason = SignalLossReason.INVALID_INTERVAL
            if (wasLocked) {
                events += StepInputEvent.SignalLost(tNs = arrivalNs, reason = SignalLossReason.INVALID_INTERVAL)
            }
            return events
        }

        // 3. Check delivery gap (> 250 ms between samples or arrivals)
        val prevArrival = lastArrivalNs
        val sampleGapNs = if (prevTs != null) sample.tNs - prevTs else 0L
        val arrivalGapNs = if (prevArrival != null) arrivalNs - prevArrival else 0L
        if (prevTs != null && (sampleGapNs > config.maxDeliveryGapNs || arrivalGapNs > config.maxDeliveryGapNs)) {
            val wasLocked = isLocked
            resetSignalAndLockState()
            lastLossReason = SignalLossReason.SENSOR_GAP
            if (wasLocked) {
                events += StepInputEvent.SignalLost(tNs = arrivalNs, reason = SignalLossReason.SENSOR_GAP)
            }
            // Seed baseline cleanly on the new sample after a gap so return never bursts
            seedFirstSample(sample, arrivalNs)
            return events
        }

        // 4. Also check step-absence watchdog even while samples keep arriving (e.g. user stood still)
        if (isLocked && estimatedPeriodNs != null && lastPeakTsNs != null) {
            val timeoutNs = (estimatedPeriodNs!!.toDouble() * config.watchdogPeriodMultiplier).toLong()
            if ((sample.tNs - lastPeakTsNs!!) > timeoutNs) {
                resetSignalAndLockState()
                lastLossReason = SignalLossReason.WATCHDOG_TIMEOUT
                events += StepInputEvent.SignalLost(tNs = sample.tNs, reason = SignalLossReason.WATCHDOG_TIMEOUT)
                seedFirstSample(sample, arrivalNs)
                return events
            }
        }

        // First sample initialization (no startup spike)
        if (prevTs == null || gravityBaseline == null) {
            seedFirstSample(sample, arrivalNs)
            return events
        }

        val dtSec = (sampleGapNs / 1_000_000_000.0).coerceIn(0.002, 0.25)
        updateSampleRate(dtSec)
        lastSampleTsNs = sample.tNs
        lastArrivalNs = arrivalNs

        // 5. Magnitude -> gravity removal (0.7 Hz HP) -> smoothing (3.5 Hz LP)
        val mag = magnitude(sample)
        val alphaHp = dtSec / (tauHighPassSec + dtSec)
        val newBaseline = gravityBaseline!! + alphaHp * (mag - gravityBaseline!!)
        gravityBaseline = newBaseline
        val residual = mag - newBaseline

        val alphaLp = dtSec / (tauLowPassSec + dtSec)
        smoothedResidual += alphaLp * (residual - smoothedResidual)

        // Track recent signal/noise amplitude slowly (tau ~ 1.5 s)
        val alphaNoise = dtSec / (1.5 + dtSec)
        noiseAbsEma += alphaNoise * (abs(smoothedResidual) - noiseAbsEma)

        // 6. 3-point local peak detection with parabolic sub-sample refinement
        val p2 = prev2Val
        val p1 = prev1Val
        val curr = smoothedResidual

        if (p2 != null && p1 != null) {
            val adaptiveThreshold = maxOf(
                config.minPeakThresholdMps2,
                noiseAbsEma * config.adaptiveNoiseMultiplier,
            )
            if (p1 > p2 && p1 >= curr && p1 >= adaptiveThreshold) {
                val refinedPeakTsNs = refinePeakTimestampNs(
                    tPrev2 = prev2TsNs,
                    tPrev1 = prev1TsNs,
                    tCurr = sample.tNs,
                    yPrev2 = p2,
                    yPrev1 = p1,
                    yCurr = curr,
                )
                handleCandidatePeak(refinedPeakTsNs, events)
            }
        }

        prev2Val = prev1Val
        prev2TsNs = prev1TsNs
        prev1Val = curr
        prev1TsNs = sample.tNs

        return events
    }

    private fun handleCandidatePeak(
        peakTsNs: Long,
        outEvents: MutableList<StepInputEvent>,
    ) {
        val prevPeak = lastPeakTsNs
        if (prevPeak == null) {
            lastPeakTsNs = peakTsNs
            pendingBoutPeakTsNs.clear()
            pendingBoutPeakTsNs.addLast(peakTsNs)
            boutConfirmed = config.boutConfirmIntervals <= 0
            if (boutConfirmed) {
                outEvents += StepInputEvent.StepDetected(
                    Step(
                        index = nextStepIndex++,
                        tNs = peakTsNs,
                        periodNs = 0L,
                        locked = false,
                    ),
                )
            }
            return
        }

        val intervalNs = peakTsNs - prevPeak

        // Duplicate suppression within 280 ms
        if (intervalNs < config.duplicateSuppressionNs) {
            return
        }

        // Plausible step interval check: 300-1,200 ms
        if (intervalNs !in config.minStepIntervalNs..config.maxStepIntervalNs) {
            val wasLocked = isLocked
            recentIntervalsNs.clear()
            pendingBoutPeakTsNs.clear()
            pendingBoutPeakTsNs.addLast(peakTsNs)
            boutConfirmed = config.boutConfirmIntervals <= 0
            isLocked = false
            estimatedPeriodNs = null
            lastDispersion = null
            lastPeakTsNs = peakTsNs
            if (wasLocked) {
                lastLossReason = SignalLossReason.INVALID_INTERVAL
                outEvents += StepInputEvent.SignalLost(tNs = peakTsNs, reason = SignalLossReason.INVALID_INTERVAL)
            }
            if (boutConfirmed) {
                outEvents += StepInputEvent.StepDetected(
                    Step(
                        index = nextStepIndex++,
                        tNs = peakTsNs,
                        periodNs = 0L,
                        locked = false,
                    ),
                )
            }
            return
        }

        lastPeakTsNs = peakTsNs
        recentIntervalsNs.addLast(intervalNs)
        while (recentIntervalsNs.size > config.lockIntervalsRequired) {
            recentIntervalsNs.removeFirst()
        }

        val medNs = medianLong(recentIntervalsNs)

        // Require rhythmic bout confirmation (default 3 plausible intervals = 4 peaks) before counting
        // steps so isolated wrist-turns, screen checks, and setting the phone down count 0 steps.
        if (!boutConfirmed) {
            pendingBoutPeakTsNs.addLast(peakTsNs)
            if (recentIntervalsNs.size < config.boutConfirmIntervals) {
                return
            }
            boutConfirmed = true
            // Back-credit the opening steps of this confirmed walking bout
            while (pendingBoutPeakTsNs.size > 1) {
                val earlierTs = pendingBoutPeakTsNs.removeFirst()
                outEvents += StepInputEvent.StepDetected(
                    Step(
                        index = nextStepIndex++,
                        tNs = earlierTs,
                        periodNs = medNs,
                        locked = false,
                    ),
                )
            }
            pendingBoutPeakTsNs.clear()
        }

        if (recentIntervalsNs.size < config.lockIntervalsRequired) {
            lastDispersion = null
            outEvents += StepInputEvent.StepDetected(
                Step(
                    index = nextStepIndex++,
                    tNs = peakTsNs,
                    periodNs = medNs,
                    locked = false,
                ),
            )
            return
        }

        val madNs = medianLong(recentIntervalsNs.map { abs(it - medNs) })
        val dispersion = if (medNs > 0L) madNs.toDouble() / medNs.toDouble() else Double.POSITIVE_INFINITY
        lastDispersion = dispersion

        if (dispersion <= config.maxLockDispersion) {
            isLocked = true
            estimatedPeriodNs = medNs
            outEvents += StepInputEvent.StepDetected(
                Step(
                    index = nextStepIndex++,
                    tNs = peakTsNs,
                    periodNs = medNs,
                    locked = true,
                ),
            )
        } else {
            val wasLocked = isLocked
            isLocked = false
            estimatedPeriodNs = null
            if (wasLocked) {
                // Excessive dispersion breaks lock and requires 6 fresh intervals
                recentIntervalsNs.clear()
                lastLossReason = SignalLossReason.HIGH_DISPERSION
                outEvents += StepInputEvent.SignalLost(tNs = peakTsNs, reason = SignalLossReason.HIGH_DISPERSION)
            }
            outEvents += StepInputEvent.StepDetected(
                Step(
                    index = nextStepIndex++,
                    tNs = peakTsNs,
                    periodNs = medNs,
                    locked = false,
                ),
            )
        }
    }

    private fun seedFirstSample(sample: Sample, arrivalNs: Long) {
        lastSampleTsNs = sample.tNs
        lastArrivalNs = arrivalNs
        gravityBaseline = magnitude(sample)
        smoothedResidual = 0.0
        noiseAbsEma = 0.0
        prev2Val = null
        prev1Val = 0.0
        prev1TsNs = sample.tNs
        prev2TsNs = sample.tNs
    }

    private fun resetSignalAndLockState() {
        lastSampleTsNs = null
        lastArrivalNs = null
        gravityBaseline = null
        smoothedResidual = 0.0
        noiseAbsEma = 0.0
        prev2Val = null
        prev1Val = null
        prev1TsNs = 0L
        prev2TsNs = 0L
        lastPeakTsNs = null
        recentIntervalsNs.clear()
        pendingBoutPeakTsNs.clear()
        boutConfirmed = false
        isLocked = false
        estimatedPeriodNs = null
        lastDispersion = null
    }

    private fun updateSampleRate(dtSec: Double) {
        val current = emaSampleDtSec
        val updated = if (current == null) dtSec else (current * 0.9 + dtSec * 0.1)
        emaSampleDtSec = updated
        if (updated > 0.0) {
            measuredRateHz = 1.0 / updated
        }
    }

    private fun recordInMemoryTrace(input: TimestampedSample) {
        if (maxTraceBufferSize <= 0) return
        if (inMemoryTrace.size >= maxTraceBufferSize) {
            inMemoryTrace.removeFirst()
        }
        inMemoryTrace.addLast(input)
    }

    private fun magnitude(sample: Sample): Double {
        val x = sample.x.toDouble()
        val y = sample.y.toDouble()
        val z = sample.z.toDouble()
        return sqrt(x * x + y * y + z * z)
    }

    private fun refinePeakTimestampNs(
        tPrev2: Long,
        tPrev1: Long,
        tCurr: Long,
        yPrev2: Double,
        yPrev1: Double,
        yCurr: Double,
    ): Long {
        val denom = yPrev2 - 2.0 * yPrev1 + yCurr
        if (abs(denom) < 1e-9) return tPrev1
        val delta = (0.5 * (yPrev2 - yCurr) / denom).coerceIn(-0.5, 0.5)
        val stepNs = if (delta >= 0.0) (tCurr - tPrev1) else (tPrev1 - tPrev2)
        return tPrev1 + (delta * stepNs.toDouble()).toLong()
    }

    private fun medianLong(values: Collection<Long>): Long {
        val sorted = values.sorted()
        val n = sorted.size
        if (n == 0) return 0L
        return if (n % 2 == 1) {
            sorted[n / 2]
        } else {
            (sorted[n / 2 - 1] + sorted[n / 2]) / 2L
        }
    }
}

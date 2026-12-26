package lk.fade.tempobreath.engine.signal

import lk.fade.tempobreath.engine.model.Sample
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Deterministic 50 Hz synthetic accelerometer trace fixtures kept under source control.
 * Used to verify stationary rejection, 120/150 spm period accuracy, pauses, isolated spikes,
 * asymmetric pocket walks, and stale batches without storing any personal raw recordings.
 */
object SyntheticMotionFixtures {
    const val GRAVITY_MPS2: Double = 9.80665
    const val DEFAULT_SAMPLE_PERIOD_NS: Long = 20_000_000L // 50 Hz

    /** Stationary phone resting on a desk with small deterministic MEMS-like noise (~0.04 m/s^2). */
    fun stationary(
        durationSec: Double,
        startNs: Long = 0L,
        arrivalLagNs: Long = 4_000_000L,
        samplePeriodNs: Long = DEFAULT_SAMPLE_PERIOD_NS,
    ): List<TimestampedSample> {
        val count = ((durationSec * 1_000_000_000.0) / samplePeriodNs).toInt()
        return List(count) { i ->
            val tNs = startNs + i * samplePeriodNs
            val noiseX = 0.03 * sin(i * 1.7)
            val noiseY = 0.03 * sin(i * 2.3 + 0.5)
            val noiseZ = 0.04 * sin(i * 3.1 + 1.1)
            TimestampedSample(
                sample = Sample(
                    tNs = tNs,
                    x = noiseX.toFloat(),
                    y = noiseY.toFloat(),
                    z = (GRAVITY_MPS2 + noiseZ).toFloat(),
                ),
                arrivalNs = tNs + arrivalLagNs,
            )
        }
    }

    /**
     * Regular walking/running trace at [cadenceSpm] using cumulative rational step times
     * so 120 spm yields exact 500 ms periods and 150 spm yields exact 400 ms periods.
     * Supports [weakLegScale] (< 1.0) to simulate front-pocket left/right amplitude asymmetry.
     */
    fun regularSteps(
        cadenceSpm: Int,
        durationSec: Double,
        startNs: Long = 0L,
        peakAmplitudeMps2: Double = 3.0,
        weakLegScale: Double = 1.0,
        arrivalLagNs: Long = 5_000_000L,
        samplePeriodNs: Long = DEFAULT_SAMPLE_PERIOD_NS,
    ): List<TimestampedSample> {
        val periodSec = 60.0 / cadenceSpm.toDouble()
        val count = ((durationSec * 1_000_000_000.0) / samplePeriodNs).toInt()
        // First footfall offset cleanly past startup sample
        val firstStepOffsetSec = 0.30
        val pulseWidthSec = (periodSec * 0.14).coerceIn(0.045, 0.075)

        val stepTimes = mutableListOf<Pair<Double, Double>>()
        var k = 0
        while (true) {
            val tStep = firstStepOffsetSec + (k * 60.0) / cadenceSpm.toDouble()
            if (tStep > durationSec) break
            val amp = if (k % 2 == 0) peakAmplitudeMps2 else peakAmplitudeMps2 * weakLegScale
            stepTimes += tStep to amp
            k += 1
        }

        return List(count) { i ->
            val tSec = (i * samplePeriodNs) / 1_000_000_000.0
            var dynamicAccel = 0.0
            for ((tStep, amp) in stepTimes) {
                val dt = tSec - tStep
                if (dt > -0.35 && dt < 0.35) {
                    // Biphasic vertical impulse (heel strike peak + gentle recovery trough)
                    val mainPulse = amp * exp(-(dt * dt) / (2.0 * pulseWidthSec * pulseWidthSec))
                    val reboundDt = dt - (pulseWidthSec * 1.9)
                    val rebound = -0.35 * amp * exp(-(reboundDt * reboundDt) / (2.0 * pulseWidthSec * pulseWidthSec))
                    dynamicAccel += mainPulse + rebound
                }
            }
            val tNs = startNs + i * samplePeriodNs
            TimestampedSample(
                sample = Sample(
                    tNs = tNs,
                    x = (0.2 * sin(2.0 * PI * tSec)).toFloat(),
                    y = (0.15 * sin(2.0 * PI * tSec + 0.7)).toFloat(),
                    z = (GRAVITY_MPS2 + dynamicAccel).toFloat(),
                ),
                arrivalNs = tNs + arrivalLagNs,
            )
        }
    }

    /** Stationary trace containing a single isolated bump/knock (must never cause lock). */
    fun isolatedSpike(
        durationSec: Double = 8.0,
        spikeAtSec: Double = 3.0,
        spikeAmplitudeMps2: Double = 5.0,
        startNs: Long = 0L,
        samplePeriodNs: Long = DEFAULT_SAMPLE_PERIOD_NS,
    ): List<TimestampedSample> {
        val count = ((durationSec * 1_000_000_000.0) / samplePeriodNs).toInt()
        val widthSec = 0.05
        return List(count) { i ->
            val tSec = (i * samplePeriodNs) / 1_000_000_000.0
            val dt = tSec - spikeAtSec
            val bump = spikeAmplitudeMps2 * exp(-(dt * dt) / (2.0 * widthSec * widthSec))
            val tNs = startNs + i * samplePeriodNs
            TimestampedSample(
                sample = Sample(
                    tNs = tNs,
                    x = 0.02f,
                    y = -0.02f,
                    z = (GRAVITY_MPS2 + bump).toFloat(),
                ),
                arrivalNs = tNs + 4_000_000L,
            )
        }
    }
}

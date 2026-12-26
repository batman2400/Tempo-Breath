package lk.fade.tempobreath.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.EngineConfig
import lk.fade.tempobreath.engine.model.Sample
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.signal.DetectorDiagnostics
import lk.fade.tempobreath.engine.signal.StepDetector
import lk.fade.tempobreath.engine.signal.TimestampedSample
import lk.fade.tempobreath.engine.time.MonotonicClock
import java.util.concurrent.atomic.AtomicBoolean

/** Immutable snapshot surfaced to the debug-only Sensor Diagnostics view. */
data class SensorDiagnosticsSnapshot(
    val hasAccelerometer: Boolean = false,
    val isWakeUpSensor: Boolean? = null,
    val isRunning: Boolean = false,
    val registrationFailed: Boolean = false,
    val elapsedMs: Long = 0L,
    val detector: DetectorDiagnostics = DetectorDiagnostics(),
)

/**
 * Live Android accelerometer adapter implementing [StepInputSource].
 *
 * Contracts (implementation.md Phase 2 & architecture.md):
 * - Requests 20,000 us sampling with maxReportLatencyUs = 0 (no intentional batching).
 * - Copies x/y/z immediately on receipt and records sample timestamp and arrival timestamp separately.
 * - Uses a bounded queue (capacity 128); overflow triggers detector reset & confidence invalidation.
 * - Runs an independent monotonic watchdog every 50 ms even if zero callbacks arrive.
 * - Detaches the sensor listener and cancels background loops immediately on [stop].
 */
class AccelerometerSource(
    context: Context?,
    private val monotonicClock: MonotonicClock,
    private val config: EngineConfig = EngineConfig(),
    private val queueCapacity: Int = 128,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : StepInputSource {

    override val sourceType: StepSourceType = StepSourceType.LIVE_ACCELEROMETER

    private val sensorManager: SensorManager? =
        context?.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val hasAccelerometer: Boolean
        get() = accelerometer != null

    val isWakeUpSensor: Boolean?
        get() = accelerometer?.isWakeUpSensor

    private val detector = StepDetector(config = config)
    private val detectorLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val overflowFlag = AtomicBoolean(false)

    private var sampleChannel: Channel<TimestampedSample>? = null
    private var consumerJob: Job? = null
    private var watchdogJob: Job? = null
    private var startedAtNs: Long? = null
    private var activeListener: SensorEventListener? = null
    private var currentSink: ((StepInputEvent) -> Unit)? = null

    private val _diagnostics = MutableStateFlow(
        SensorDiagnosticsSnapshot(
            hasAccelerometer = hasAccelerometer,
            isWakeUpSensor = isWakeUpSensor,
        ),
    )
    val diagnostics: StateFlow<SensorDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    override fun start(onEvent: (StepInputEvent) -> Unit) {
        stop()
        val manager = sensorManager
        val sensor = accelerometer
        if (manager == null || sensor == null) {
            _diagnostics.value = _diagnostics.value.copy(
                hasAccelerometer = false,
                isRunning = false,
                registrationFailed = true,
            )
            return
        }

        currentSink = onEvent
        overflowFlag.set(false)
        startedAtNs = monotonicClock.nowNs()

        val channel = Channel<TimestampedSample>(
            capacity = queueCapacity,
            onBufferOverflow = BufferOverflow.DROP_LATEST,
        )
        sampleChannel = channel

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Keep callback ultra-short: copy x/y/z and capture arrival timestamp separately.
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val sampleTsNs = event.timestamp
                val arrivalNs = monotonicClock.nowNs()
                val offered = channel.trySend(
                    TimestampedSample(
                        sample = Sample(tNs = sampleTsNs, x = x, y = y, z = z),
                        arrivalNs = arrivalNs,
                    ),
                )
                if (!offered.isSuccess) {
                    overflowFlag.set(true)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        activeListener = listener

        val registered = manager.registerListener(
            listener,
            sensor,
            config.targetSamplePeriodUs,
            0, // maxReportLatencyUs = 0: no intentional hardware batching
        )
        if (!registered) {
            activeListener = null
            channel.close()
            sampleChannel = null
            currentSink = null
            _diagnostics.value = _diagnostics.value.copy(
                isRunning = false,
                registrationFailed = true,
            )
            return
        }

        publishDiagnostics(running = true, failed = false)

        consumerJob = scope.launch {
            var lastDiagPublishNs = monotonicClock.nowNs()
            for (timestamped in channel) {
                if (overflowFlag.getAndSet(false)) {
                    // Drain stale items and invalidate confidence cleanly
                    while (channel.tryReceive().isSuccess) {
                        // discard stale backlog
                    }
                    val loss = synchronized(detectorLock) {
                        detector.onQueueOverflow(monotonicClock.nowNs())
                    }
                    if (loss != null) {
                        currentSink?.invoke(loss)
                    }
                    publishDiagnostics(running = true, failed = false)
                    continue
                }

                val events = synchronized(detectorLock) {
                    detector.process(timestamped)
                }
                for (event in events) {
                    currentSink?.invoke(event)
                }

                val nowNs = monotonicClock.nowNs()
                if (events.isNotEmpty() || (nowNs - lastDiagPublishNs) >= 250_000_000L) {
                    lastDiagPublishNs = nowNs
                    publishDiagnostics(running = true, failed = false)
                }
            }
        }

        // Independent watchdog runs even when zero sensor callbacks arrive.
        watchdogJob = scope.launch {
            while (isActive) {
                delay(50L)
                val nowNs = monotonicClock.nowNs()
                val loss = synchronized(detectorLock) {
                    detector.checkWatchdog(nowNs)
                }
                if (loss != null) {
                    currentSink?.invoke(loss)
                }
                publishDiagnostics(running = true, failed = false)
            }
        }
    }

    override fun stop() {
        activeListener?.let { listener ->
            sensorManager?.unregisterListener(listener)
        }
        activeListener = null
        watchdogJob?.cancel()
        watchdogJob = null
        consumerJob?.cancel()
        consumerJob = null
        sampleChannel?.close()
        sampleChannel = null
        currentSink = null
        publishDiagnostics(running = false, failed = false)
    }

    /** Resets detected step counters, timing stats, and in-memory raw trace buffer. */
    fun resetDiagnostics() {
        synchronized(detectorLock) {
            detector.resetAll()
        }
        startedAtNs = if (activeListener != null) monotonicClock.nowNs() else null
        publishDiagnostics(running = activeListener != null, failed = false)
    }

    private fun publishDiagnostics(running: Boolean, failed: Boolean) {
        val elapsedMs = startedAtNs?.let { start ->
            ((monotonicClock.nowNs() - start).coerceAtLeast(0L)) / 1_000_000L
        } ?: 0L
        val detDiag = synchronized(detectorLock) { detector.diagnostics() }
        _diagnostics.value = SensorDiagnosticsSnapshot(
            hasAccelerometer = hasAccelerometer,
            isWakeUpSensor = isWakeUpSensor,
            isRunning = running,
            registrationFailed = failed,
            elapsedMs = elapsedMs,
            detector = detDiag,
        )
    }
}

package lk.fade.tempobreath.app

import android.os.SystemClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import lk.fade.tempobreath.engine.input.StepInputEvent
import lk.fade.tempobreath.engine.input.StepInputSource
import lk.fade.tempobreath.engine.model.Step
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.time.MonotonicClock
import lk.fade.tempobreath.engine.time.WallClock

/** Android monotonic clock backed by elapsedRealtimeNanos() per architecture.md. */
class AndroidMonotonicClock : MonotonicClock {
    override fun nowNs(): Long = SystemClock.elapsedRealtimeNanos()
}

/** Android wall clock used strictly for history metadata. */
class AndroidWallClock : WallClock {
    override fun nowEpochMs(): Long = System.currentTimeMillis()
}

/**
 * Explicitly labelled Phase 1 synthetic 150 spm step input source.
 * Used only until Phase 2 live accelerometer sensing is integrated; never writes to real Room history.
 */
class SyntheticPacedStepSource(
    private val monotonicClock: MonotonicClock,
    private val cadenceSpm: Int = 150,
    private val lockAfterIntervals: Int = 6,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : StepInputSource {

    override val sourceType: StepSourceType = StepSourceType.SYNTHETIC_TEST

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var job: Job? = null
    private var stepIndex: Long = 0L

    override fun start(onEvent: (StepInputEvent) -> Unit) {
        stop()
        val periodNs = 60_000_000_000L / cadenceSpm
        val periodMs = (periodNs / 1_000_000L).coerceAtLeast(1L)
        job = scope.launch {
            var segmentIndex = 0L
            while (isActive) {
                val nowNs = monotonicClock.nowNs()
                val locked = segmentIndex >= lockAfterIntervals
                onEvent(
                    StepInputEvent.StepDetected(
                        Step(
                            index = stepIndex,
                            tNs = nowNs,
                            periodNs = periodNs,
                            locked = locked,
                        ),
                    ),
                )
                stepIndex += 1L
                segmentIndex += 1L
                delay(periodMs)
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
    }
}

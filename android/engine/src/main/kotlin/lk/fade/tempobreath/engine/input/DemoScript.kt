package lk.fade.tempobreath.engine.input

import lk.fade.tempobreath.engine.model.SignalLossReason
import lk.fade.tempobreath.engine.model.Step

/**
 * Fixed 70-second stage simulator script from app-flow.md#other-journeys:
 * - 0..30 s: 120 spm (500 ms period, steady acquisition + Ghost Cue fading)
 * - 30..50 s: 150 spm (400 ms period, pace change restores full cues then settles)
 * - 50..55 s: No steps for 5 s (signal loss silences cues)
 * - 55..70 s: 120 spm (500 ms period, 6 fresh intervals relock then guide until 70 s)
 */
object DemoScript {

    const val TOTAL_DURATION_MS: Long = 70_000L
    const val TOTAL_DURATION_NS: Long = 70_000_000_000L

    data class DemoEvent(
        val offsetMs: Long,
        val stageLabel: String,
        val inputEvent: StepInputEvent,
    )

    fun stageLabelAt(elapsedMs: Long): String = when {
        elapsedMs < 30_000L -> "Stage 1 of 4 · Steady walk (120 spm)"
        elapsedMs < 50_000L -> "Stage 2 of 4 · Pace change (150 spm)"
        elapsedMs < 55_000L -> "Stage 3 of 4 · Signal lost (5 s gap)"
        elapsedMs < TOTAL_DURATION_MS -> "Stage 4 of 4 · Relocking (120 spm)"
        else -> "Demo complete (70 s)"
    }

    /** Generates the complete deterministic 70-second event timeline starting at [baseMonotonicNs]. */
    fun buildTimeline(baseMonotonicNs: Long = 0L): List<DemoEvent> {
        val out = mutableListOf<DemoEvent>()
        var stepIdx = 0L

        // Segment 1: 0..30 s at 120 spm (500 ms/step -> 60 steps at 0, 500, ..., 29,500 ms)
        val period120Ns = 500_000_000L
        for (k in 0 until 60) {
            val offsetMs = k * 500L
            val tNs = baseMonotonicNs + offsetMs * 1_000_000L
            out += DemoEvent(
                offsetMs = offsetMs,
                stageLabel = stageLabelAt(offsetMs),
                inputEvent = StepInputEvent.StepDetected(
                    Step(
                        index = stepIdx++,
                        tNs = tNs,
                        periodNs = period120Ns,
                        locked = k >= 6, // 7th credible peak (6 intervals) acquires lock
                    ),
                ),
            )
        }

        // Segment 2: 30..50 s at 150 spm (400 ms/step -> 50 steps at 30,000, 30,400, ..., 49,600 ms)
        val period150Ns = 400_000_000L
        for (k in 0 until 50) {
            val offsetMs = 30_000L + k * 400L
            val tNs = baseMonotonicNs + offsetMs * 1_000_000L
            out += DemoEvent(
                offsetMs = offsetMs,
                stageLabel = stageLabelAt(offsetMs),
                inputEvent = StepInputEvent.StepDetected(
                    Step(
                        index = stepIdx++,
                        tNs = tNs,
                        periodNs = period150Ns,
                        locked = true,
                    ),
                ),
            )
        }

        // Segment 3: 50..55 s -> no steps; watchdog drops lock ~720 ms after last step (~50,320 ms)
        val lossOffsetMs = 50_320L
        out += DemoEvent(
            offsetMs = lossOffsetMs,
            stageLabel = stageLabelAt(lossOffsetMs),
            inputEvent = StepInputEvent.SignalLost(
                tNs = baseMonotonicNs + lossOffsetMs * 1_000_000L,
                reason = SignalLossReason.WATCHDOG_TIMEOUT,
            ),
        )

        // Segment 4: 55..70 s at 120 spm (500 ms/step -> 30 steps at 55,000..69,500 ms; 6 fresh intervals to relock)
        for (k in 0 until 30) {
            val offsetMs = 55_000L + k * 500L
            val tNs = baseMonotonicNs + offsetMs * 1_000_000L
            out += DemoEvent(
                offsetMs = offsetMs,
                stageLabel = stageLabelAt(offsetMs),
                inputEvent = StepInputEvent.StepDetected(
                    Step(
                        index = stepIdx++,
                        tNs = tNs,
                        periodNs = period120Ns,
                        locked = k >= 6, // 6 fresh valid intervals precede relock
                    ),
                ),
            )
        }

        return out
    }
}

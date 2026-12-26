package lk.fade.tempobreath.engine.model

import lk.fade.tempobreath.engine.metrics.WindowRecord

/** Raw 3-axis accelerometer sample timestamped in monotonic nanoseconds since boot. */
data class Sample(
    val tNs: Long,
    val x: Float,
    val y: Float,
    val z: Float,
)

/** Detected foot-contact step event emitted by a live, replayed, or synthetic source. */
data class Step(
    val index: Long,
    val tNs: Long,
    val periodNs: Long,
    val locked: Boolean,
)

/** Cue phase identifier shared across Run/Walk, Recovery, and Gym. */
enum class Phase {
    INHALE,
    EXHALE,
    LOWER,
    LIFT,
}

/** Scheduled prompt identity and monotonic target deadline. */
data class Cue(
    val sessionId: String,
    val generation: Long,
    val cycle: Long,
    val phase: Phase,
    val intendedStep: Long?,
    val targetNs: Long,
)

/** Complete, measured, and steady 10-second cadence window counts (0 <= steady <= measured <= complete). */
data class Counts(
    val complete: Int,
    val measured: Int,
    val steady: Int,
) {
    init {
        require(complete >= 0) { "complete must be non-negative" }
        require(measured in 0..complete) { "measured ($measured) must be in 0..$complete" }
        require(steady in 0..measured) { "steady ($steady) must be in 0..$measured" }
    }
}

/** Versioned starting engine configuration from architecture.md. */
data class EngineConfig(
    val version: String = "v1.2",
    // Sensing & lock parameters (v1.2: 3-interval bout gate rejects wrist-turns/set-downs;
    // lower floor + 1.8x watchdog tolerates soft slow/turn steps in tight spaces while silencing <1s on stop)
    val targetSamplePeriodUs: Int = 20_000,
    val passbandLowHz: Double = 0.7,
    val passbandHighHz: Double = 4.2,
    val minPeakThresholdMps2: Double = 0.38,
    val adaptiveNoiseMultiplier: Double = 0.32,
    val boutConfirmIntervals: Int = 3,
    val duplicateSuppressionNs: Long = 280_000_000L,
    val minStepIntervalNs: Long = 300_000_000L,
    val maxStepIntervalNs: Long = 1_200_000_000L,
    val lockIntervalsRequired: Int = 6,
    val maxLockDispersion: Double = 0.12,
    val maxDeliveryGapNs: Long = 250_000_000L,
    val maxArrivalLagNs: Long = 250_000_000L,
    val watchdogPeriodMultiplier: Double = 1.8,
    // Scheduling & Ghost Cue parameters (used from Phases 3-4)
    val maxCueLatenessNs: Long = 80_000_000L,
    val ghostFullCycles: Int = 4,
    val ghostOneInTwoAfterStableCycles: Int = 4,
    val ghostOneInFourAfterStableCycles: Int = 8,
    val ghostMaxDriftRatio: Double = 0.05,
    // Cadence stability v1 parameters (used from Phase 4)
    val windowDurationNs: Long = 10_000_000_000L,
    val minStepsPerWindow: Int = 6,
    val stabilityToleranceRatio: Double = 0.05,
    val minMeasuredWindowsForStability: Int = 3,
    val minCoverageNumerator: Int = 3,
    val minCoverageDenominator: Int = 5,
    // Acquisition guidance threshold (app-flow.md)
    val searchingGuidanceDelayNs: Long = 10_000_000_000L,
)

/** Active controller mode. Demo is kept separate from persistent storage. */
enum class SessionMode {
    RUN_WALK,
    GYM,
    RECOVERY,
    DEMO,
}

/** Origin of step events for strict isolation between live, test, and demo runs. */
enum class StepSourceType {
    LIVE_ACCELEROMETER,
    SYNTHETIC_TEST,
    RECORDED_REPLAY,
    DEMO,
}

/** Supported cue delivery channels. */
enum class CueChannel(val displayName: String) {
    AUDIO("Audio"),
    HAPTIC("Haptic"),
    BOTH("Both"),
}

/** Supported Run/Walk step-coupled breathing ratios (inhale:exhale steps). */
enum class BreathingRatio(
    val inhaleSteps: Int,
    val exhaleSteps: Int,
    val label: String,
    val description: String,
) {
    THREE_FOUR(3, 4, "3:4", "3 steps in, 4 steps out"),
    TWO_THREE(2, 3, "2:3", "2 steps in, 3 steps out"),
    THREE_TWO(3, 2, "3:2", "3 steps in, 2 steps out"),
    TWO_TWO(2, 2, "2:2", "2 steps in, 2 steps out · Shortest cycle"),
    ;

    val cycleSteps: Int
        get() = inhaleSteps + exhaleSteps
}

/** Strongly typed unique session identifier. */
@JvmInline
value class SessionId(val value: String) {
    init {
        require(value.isNotBlank()) { "SessionId must not be blank" }
    }
}

/** Reason why step lock was lost. */
enum class SignalLossReason {
    INVALID_INTERVAL,
    HIGH_DISPERSION,
    SENSOR_GAP,
    LATE_ARRIVAL,
    WATCHDOG_TIMEOUT,
    QUEUE_OVERFLOW,
}

/** Reason why a session entered Paused (S07). */
enum class PauseReason(val userMessage: String) {
    USER_PAUSED("Session paused"),
    BACK_PRESSED("Session paused"),
    ROUTE_LOST("Headphones disconnected"),
    AUDIO_FOCUS_LOST("Audio interrupted"),
    APP_BACKGROUNDED("App moved to background"),
}

/** Reason for displaying S12 Attention. */
enum class AttentionReason(val title: String, val message: String) {
    NO_CUE_CHANNEL(
        title = "Choose an output channel",
        message = "Select Audio, Haptic, or Both before starting.",
    ),
    NO_ACCELEROMETER(
        title = "Motion sensor unavailable",
        message = "This device does not report an accelerometer for live Run/Walk.",
    ),
    PERMISSION_DENIED(
        title = "Activity recognition required",
        message = "Allow physical activity access to track live steps while the screen is locked.",
    ),
    NOTIFICATION_DENIED(
        title = "Notification actions may be hidden",
        message = "Notifications are disabled, so Pause and Finish drawer buttons may not appear. You can still control the workout inside the app.",
    ),
    AUDIO_NOT_READY(
        title = "Audio cues are still loading",
        message = "Wait a moment for cues to finish loading, or switch to Haptic.",
    ),
    SERVICE_START_FAILED(
        title = "Could not start live tracking",
        message = "The foreground workout service could not start. Your selections are still here.",
    ),
    SAVE_FAILED(
        title = "Session hasn’t been saved",
        message = "Your workout ended, but saving failed. Retry or discard this result.",
    ),
    MISSING_SESSION(
        title = "Session unavailable",
        message = "That session could not be found.",
    ),
}

/** Supported Gym exercises in v1 (architecture.md). */
enum class GymExercise(val displayName: String) {
    CURL("Curl"),
    SQUAT("Squat"),
}

/** Effort self-report for Gym setup; ALWAYS defaults to UNSURE and is NEVER persisted. */
enum class GymEffort(val displayName: String) {
    MODERATE("Moderate"),
    HEAVY("Heavy"),
    UNSURE("Unsure"),
}

/** Gym setup configuration (1-5 s per phase, 1-20 intervals; default 3 s lower, 2 s lift, 8 intervals, Unsure/tempo only). */
data class GymConfig(
    val exercise: GymExercise = GymExercise.CURL,
    val lowerSeconds: Int = 3,
    val liftSeconds: Int = 2,
    val totalIntervals: Int = 8,
    val effort: GymEffort = GymEffort.UNSURE,
    val breathingOptIn: Boolean = false,
) {
    init {
        require(lowerSeconds in 1..5) { "lowerSeconds must be 1..5" }
        require(liftSeconds in 1..5) { "liftSeconds must be 1..5" }
        require(totalIntervals in 1..20) { "totalIntervals must be 1..20" }
    }

    /** Breathing cues are strictly permitted ONLY on explicit Moderate opt-in. */
    val breathingEnabled: Boolean
        get() = effort == GymEffort.MODERATE && breathingOptIn
}

/** Editable setup configuration frozen at Start. */
data class SessionDraft(
    val mode: SessionMode = SessionMode.RUN_WALK,
    val ratio: BreathingRatio = BreathingRatio.THREE_TWO,
    val cueChannel: CueChannel = CueChannel.BOTH,
    val ghostCueEnabled: Boolean = true,
    val sourceType: StepSourceType = StepSourceType.SYNTHETIC_TEST,
    val gymConfig: GymConfig? = null,
)

/** Persisted lifecycle status of a real session record (architecture.md). */
enum class SessionStatus {
    ACTIVE,
    FINISHED,
    INTERRUPTED,
}

/** Active checkpoint record written when a real session starts. */
data class ActiveSessionRecord(
    val sessionId: SessionId,
    val mode: SessionMode,
    val sourceType: StepSourceType,
    val ratio: BreathingRatio,
    val cueChannel: CueChannel,
    val ghostCueEnabled: Boolean,
    val startedAtEpochMs: Long,
    val configVersion: String,
)

/** Saved summary record (Room-ready shape; cadence counts populated in Phase 4). */
data class SessionSummary(
    val sessionId: SessionId,
    val mode: SessionMode,
    val status: SessionStatus = SessionStatus.FINISHED,
    val sourceType: StepSourceType,
    val ratio: BreathingRatio,
    val cueChannel: CueChannel,
    val ghostCueEnabled: Boolean,
    val startedAtEpochMs: Long,
    val activeDurationMs: Long,
    val totalStepsDetected: Int,
    val configVersion: String,
    val counts: Counts? = null,
    val windows: List<WindowRecord> = emptyList(),
    val completedTimerIntervals: Int? = null,
) {
    val isSynthetic: Boolean
        get() = sourceType != StepSourceType.LIVE_ACCELEROMETER
}

/** Result of persisting a completed session summary. */
sealed interface SaveResult {
    data class Committed(val summary: SessionSummary) : SaveResult
    data class Failed(val reason: String) : SaveResult
}

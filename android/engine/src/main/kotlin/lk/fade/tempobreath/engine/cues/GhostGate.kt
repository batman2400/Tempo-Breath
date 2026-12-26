package lk.fade.tempobreath.engine.cues

import lk.fade.tempobreath.engine.model.EngineConfig
import kotlin.math.abs

/** Active Ghost Cue playback density. */
enum class GhostDensity(val periodCycles: Int, val label: String) {
    FULL(1, "Full cues"),
    ONE_IN_TWO(2, "1 in 2 cycles"),
    ONE_IN_FOUR(4, "1 in 4 cycles"),
}

/** Immutable Ghost Cue state embedded in [lk.fade.tempobreath.engine.session.SessionState]. */
data class GhostGateState(
    val fadingEnabled: Boolean = true,
    val stableStreak: Int = 0,
    val density: GhostDensity = GhostDensity.FULL,
    val cyclesInCurrentDensity: Int = 0,
    val cycleStartPeriodNs: Long? = null,
    val playCurrentCycle: Boolean = true,
    val lockedThroughoutCycle: Boolean = true,
) {
    val isQuietCycle: Boolean
        get() = fadingEnabled && !playCurrentCycle
}

/**
 * Pure Ghost Cue fading gate implementing architecture.md & T08.
 *
 * Rules:
 * - Starts at [GhostDensity.FULL] (cycles 1-4 play).
 * - Decided ONCE per cycle (at Inhale opening) for both Inhale and Exhale transitions.
 * - At each completed cycle boundary, compares `latestPeriodNs` against `cycleStartPeriodNs`:
 *   if locked throughout and `abs(latest - start) <= 0.05 * start`, increments `stableStreak`.
 * - After 4 stable cycles enters [GhostDensity.ONE_IN_TWO] starting with a played cycle (5 plays, 6 skips, 7 plays, 8 skips).
 * - After 8 stable cycles enters [GhostDensity.ONE_IN_FOUR] starting with a played cycle (9 plays, 10-12 skip, 13 plays).
 * - Larger drift or lock loss resets streak & density to [GhostDensity.FULL] at the next inhale.
 * - Manual "Full cues" disables fading for the rest of the session (restoring at the next inhale) unless re-enabled.
 */
object GhostGate {

    fun initial(fadingEnabled: Boolean): GhostGateState = GhostGateState(
        fadingEnabled = fadingEnabled,
        stableStreak = 0,
        density = GhostDensity.FULL,
        cyclesInCurrentDensity = 0,
        cycleStartPeriodNs = null,
        playCurrentCycle = true,
        lockedThroughoutCycle = true,
    )

    /**
     * Evaluates a new cycle opening (at an Inhale boundary) using [latestPeriodNs].
     * Returns updated [GhostGateState] whose [GhostGateState.playCurrentCycle] governs
     * both the Inhale and Exhale of this new cycle.
     */
    fun onNewCycleOpening(
        state: GhostGateState,
        latestPeriodNs: Long,
        config: EngineConfig = EngineConfig(),
    ): GhostGateState {
        // First cycle after lock/reacquisition/ratio-change always plays full.
        val prevStartPeriod = state.cycleStartPeriodNs
        if (prevStartPeriod == null || prevStartPeriod <= 0L || latestPeriodNs <= 0L) {
            return state.copy(
                stableStreak = 0,
                density = GhostDensity.FULL,
                cyclesInCurrentDensity = 0,
                cycleStartPeriodNs = latestPeriodNs.takeIf { it > 0L },
                playCurrentCycle = true,
                lockedThroughoutCycle = true,
            )
        }

        // If manual Full cues disabled fading, restore full playback at this inhale and stay full.
        if (!state.fadingEnabled) {
            return state.copy(
                stableStreak = 0,
                density = GhostDensity.FULL,
                cyclesInCurrentDensity = 0,
                cycleStartPeriodNs = latestPeriodNs,
                playCurrentCycle = true,
                lockedThroughoutCycle = true,
            )
        }

        // Compare latest period with period at cycle start using exact integer-safe 5% check when default (0.05)
        val withinDrift = isWithinDrift(latestPeriodNs, prevStartPeriod, config.ghostMaxDriftRatio)
        val cycleWasStable = state.lockedThroughoutCycle && withinDrift

        if (!cycleWasStable) {
            // Pace drift or lock break restores full prompts immediately at this inhale.
            return state.copy(
                stableStreak = 0,
                density = GhostDensity.FULL,
                cyclesInCurrentDensity = 0,
                cycleStartPeriodNs = latestPeriodNs,
                playCurrentCycle = true,
                lockedThroughoutCycle = true,
            )
        }

        val newStreak = state.stableStreak + 1
        val targetDensity = when {
            newStreak >= config.ghostOneInFourAfterStableCycles -> GhostDensity.ONE_IN_FOUR
            newStreak >= config.ghostOneInTwoAfterStableCycles -> GhostDensity.ONE_IN_TWO
            else -> GhostDensity.FULL
        }

        // Start each new density with a played cycle (cyclesInCurrentDensity = 0 -> play)
        val nextIndexInDensity = if (targetDensity != state.density) {
            0
        } else {
            state.cyclesInCurrentDensity + 1
        }
        val shouldPlay = (nextIndexInDensity % targetDensity.periodCycles) == 0

        return state.copy(
            stableStreak = newStreak,
            density = targetDensity,
            cyclesInCurrentDensity = nextIndexInDensity,
            cycleStartPeriodNs = latestPeriodNs,
            playCurrentCycle = shouldPlay,
            lockedThroughoutCycle = true,
        )
    }

    /** Resets fading streak on lock loss, pause, or ratio change (preserving user's fadingEnabled toggle). */
    fun resetOnBreak(state: GhostGateState): GhostGateState = GhostGateState(
        fadingEnabled = state.fadingEnabled,
        stableStreak = 0,
        density = GhostDensity.FULL,
        cyclesInCurrentDensity = 0,
        cycleStartPeriodNs = null,
        playCurrentCycle = true,
        lockedThroughoutCycle = false,
    )

    /** Manual "Full cues": disables fading for the rest of the session; restores at next inhale. */
    fun requestFullCues(state: GhostGateState): GhostGateState = state.copy(
        fadingEnabled = false,
        stableStreak = 0,
        density = GhostDensity.FULL,
        cyclesInCurrentDensity = 0,
    )

    /** Re-enables Ghost Cue fading mid-session starting fresh from full guidance. */
    fun enableGhostCue(state: GhostGateState): GhostGateState = state.copy(
        fadingEnabled = true,
        stableStreak = 0,
        density = GhostDensity.FULL,
        cyclesInCurrentDensity = 0,
        playCurrentCycle = true,
    )

    private fun isWithinDrift(latestNs: Long, startNs: Long, maxDriftRatio: Double): Boolean {
        val diff = abs(latestNs - startNs)
        return if (maxDriftRatio == 0.05) {
            // Exact rational comparison avoiding IEEE-754 0.05 representation error
            diff * 20L <= startNs
        } else {
            diff.toDouble() <= maxDriftRatio * startNs.toDouble()
        }
    }
}

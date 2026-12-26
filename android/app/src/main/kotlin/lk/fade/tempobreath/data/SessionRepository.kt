package lk.fade.tempobreath.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import lk.fade.tempobreath.engine.metrics.WindowRecord
import lk.fade.tempobreath.engine.metrics.WindowUnmeasuredReason
import lk.fade.tempobreath.engine.model.ActiveSessionRecord
import lk.fade.tempobreath.engine.model.BreathingRatio
import lk.fade.tempobreath.engine.model.Counts
import lk.fade.tempobreath.engine.model.CueChannel
import lk.fade.tempobreath.engine.model.SaveResult
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.storage.SessionStore
import java.util.concurrent.atomic.AtomicInteger

/**
 * Room-backed repository for real sessions only (architecture.md#storage-and-lifecycle).
 *
 * Guarantees:
 * - Strictly rejects DEMO and SYNTHETIC_TEST sessions at every persistent boundary.
 * - Commits final summary and child windows in one idempotent transaction by sessionId.
 * - Cascades deletion of SessionEntity to all dependent WindowEntity rows via FK.
 * - Marks orphaned ACTIVE records as INTERRUPTED on cold start with null scores.
 */
class SessionRepository(
    private val dao: SessionDao,
) : SessionStore {

    private val simulatedSaveFailures = AtomicInteger(0)

    /** Test hook for T12 write-failure + idempotent retry verification with real Room. */
    fun failNextSavesForTest(count: Int) {
        simulatedSaveFailures.set(count.coerceAtLeast(0))
    }

    fun observeHistory(): Flow<List<SessionSummary>> =
        dao.observeHistoryNewestFirst().map { rows -> rows.map { it.toDomain() } }

    override suspend fun createActive(record: ActiveSessionRecord) {
        val storedMode = toStoredModeOrNull(record.mode, record.sourceType) ?: return
        val entity = SessionEntity(
            sessionId = record.sessionId.value,
            mode = storedMode.name,
            status = SessionStatus.ACTIVE.name,
            startedAtEpochMs = record.startedAtEpochMs,
            activeDurationMs = 0L,
            totalStepsDetected = 0,
            ratioLabel = record.ratio.label,
            cueChannel = record.cueChannel.name,
            ghostCueEnabled = record.ghostCueEnabled,
            configVersion = record.configVersion,
            completeWindows = null,
            measuredWindows = null,
            steadyWindows = null,
            completedTimerIntervals = null,
        )
        dao.insertActiveIgnore(entity)
    }

    override suspend fun checkpoint(
        sessionId: SessionId,
        activeDurationMs: Long,
        totalStepsDetected: Int,
        completedWindows: List<WindowRecord>,
        completedTimerIntervals: Int?,
    ) {
        val windowEntities = completedWindows.map { it.toEntity(sessionId.value) }
        dao.checkpointWithWindows(
            sessionId = sessionId.value,
            activeDurationMs = activeDurationMs,
            totalStepsDetected = totalStepsDetected,
            windows = windowEntities,
            completedTimerIntervals = completedTimerIntervals,
        )
    }

    override suspend fun saveFinal(summary: SessionSummary): SaveResult {
        val storedMode = toStoredModeOrNull(summary.mode, summary.sourceType)
            ?: return SaveResult.Failed("Demo or synthetic sessions cannot be persisted to Room")

        val remainingFailures = simulatedSaveFailures.getAndUpdate { if (it > 0) it - 1 else 0 }
        if (remainingFailures > 0) {
            return SaveResult.Failed("Simulated Room write failure")
        }

        return try {
            val entity = SessionEntity(
                sessionId = summary.sessionId.value,
                mode = storedMode.name,
                status = SessionStatus.FINISHED.name,
                startedAtEpochMs = summary.startedAtEpochMs,
                activeDurationMs = summary.activeDurationMs,
                totalStepsDetected = summary.totalStepsDetected,
                ratioLabel = summary.ratio.label,
                cueChannel = summary.cueChannel.name,
                ghostCueEnabled = summary.ghostCueEnabled,
                configVersion = summary.configVersion,
                completeWindows = summary.counts?.complete,
                measuredWindows = summary.counts?.measured,
                steadyWindows = summary.counts?.steady,
                completedTimerIntervals = summary.completedTimerIntervals,
            )
            val windowEntities = summary.windows.map { it.toEntity(summary.sessionId.value) }
            dao.commitFinalTransaction(entity, windowEntities)
            val committed = dao.getSessionWithWindows(summary.sessionId.value)?.toDomain()
                ?: summary.copy(status = SessionStatus.FINISHED)
            SaveResult.Committed(committed)
        } catch (t: Throwable) {
            SaveResult.Failed(t.message ?: "Database write error")
        }
    }

    override suspend fun deleteActive(sessionId: SessionId) {
        dao.deleteActiveSession(sessionId.value)
    }

    override suspend fun markOrphanedActiveInterrupted(): Int =
        dao.markOrphanedActiveInterrupted()

    override suspend fun findById(sessionId: SessionId): SessionSummary? =
        dao.getSessionWithWindows(sessionId.value)?.toDomain()

    override suspend fun listAll(): List<SessionSummary> =
        dao.listHistoryNewestFirst().map { it.toDomain() }

    override suspend fun deleteById(sessionId: SessionId) {
        dao.deleteSessionById(sessionId.value)
    }

    override suspend fun clearAll() {
        dao.clearAllSessions()
    }

    suspend fun countAllSessions(): Int = dao.countAllSessions()

    suspend fun countWindowsForSession(sessionId: SessionId): Int =
        dao.countWindowsForSession(sessionId.value)

    suspend fun countAllWindows(): Int = dao.countAllWindows()

    private fun toStoredModeOrNull(
        mode: SessionMode,
        sourceType: StepSourceType,
    ): StoredSessionMode? {
        if (mode == SessionMode.DEMO || sourceType == StepSourceType.DEMO || sourceType == StepSourceType.SYNTHETIC_TEST) {
            return null
        }
        return when (mode) {
            SessionMode.RUN_WALK -> StoredSessionMode.RUN_WALK
            SessionMode.GYM -> StoredSessionMode.GYM
            SessionMode.RECOVERY -> StoredSessionMode.RECOVERY
            SessionMode.DEMO -> null
        }
    }

    private fun WindowRecord.toEntity(sessionId: String): WindowEntity = WindowEntity(
        sessionId = sessionId,
        ordinal = ordinal,
        targetSpm = targetSpm,
        observedSpm = observedSpm,
        unmeasuredReason = unmeasuredReason?.name,
        steady = steady,
    )

    private fun SessionWithWindows.toDomain(): SessionSummary {
        val status = runCatching { SessionStatus.valueOf(session.status) }
            .getOrDefault(SessionStatus.INTERRUPTED)
        val mode = when (runCatching { StoredSessionMode.valueOf(session.mode) }.getOrNull()) {
            StoredSessionMode.RUN_WALK -> SessionMode.RUN_WALK
            StoredSessionMode.GYM -> SessionMode.GYM
            StoredSessionMode.RECOVERY -> SessionMode.RECOVERY
            null -> SessionMode.RUN_WALK
        }
        val ratio = BreathingRatio.entries.firstOrNull { it.label == session.ratioLabel }
            ?: BreathingRatio.THREE_TWO
        val channel = runCatching { CueChannel.valueOf(session.cueChannel) }
            .getOrDefault(CueChannel.BOTH)

        // Interrupted sessions NEVER publish cadence counts (architecture.md & T11)
        val counts = if (status == SessionStatus.FINISHED &&
            session.completeWindows != null &&
            session.measuredWindows != null &&
            session.steadyWindows != null
        ) {
            Counts(
                complete = session.completeWindows,
                measured = session.measuredWindows,
                steady = session.steadyWindows,
            )
        } else {
            null
        }

        val domainWindows = windows
            .sortedBy { it.ordinal }
            .map { w ->
                WindowRecord(
                    ordinal = w.ordinal,
                    targetSpm = w.targetSpm,
                    observedSpm = w.observedSpm,
                    unmeasuredReason = w.unmeasuredReason?.let {
                        runCatching { WindowUnmeasuredReason.valueOf(it) }.getOrNull()
                    },
                    steady = w.steady,
                )
            }

        return SessionSummary(
            sessionId = SessionId(session.sessionId),
            mode = mode,
            status = status,
            sourceType = StepSourceType.LIVE_ACCELEROMETER,
            ratio = ratio,
            cueChannel = channel,
            ghostCueEnabled = session.ghostCueEnabled,
            startedAtEpochMs = session.startedAtEpochMs,
            activeDurationMs = session.activeDurationMs,
            totalStepsDetected = session.totalStepsDetected,
            configVersion = session.configVersion,
            counts = counts,
            windows = domainWindows,
            completedTimerIntervals = session.completedTimerIntervals,
        )
    }
}

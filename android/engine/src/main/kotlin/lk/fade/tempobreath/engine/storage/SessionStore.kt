package lk.fade.tempobreath.engine.storage

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import lk.fade.tempobreath.engine.metrics.WindowRecord
import lk.fade.tempobreath.engine.model.ActiveSessionRecord
import lk.fade.tempobreath.engine.model.SaveResult
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionStatus
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType

/** Storage boundary for persisting real session lifecycle, checkpoints, and completed summaries. */
interface SessionStore {
    suspend fun createActive(record: ActiveSessionRecord) {}

    suspend fun checkpoint(
        sessionId: SessionId,
        activeDurationMs: Long,
        totalStepsDetected: Int,
        completedWindows: List<WindowRecord>,
        completedTimerIntervals: Int? = null,
    ) {}

    suspend fun saveFinal(summary: SessionSummary): SaveResult

    suspend fun deleteActive(sessionId: SessionId) {}

    suspend fun markOrphanedActiveInterrupted(): Int = 0

    suspend fun findById(sessionId: SessionId): SessionSummary?

    suspend fun listAll(): List<SessionSummary>

    suspend fun deleteById(sessionId: SessionId) {}

    suspend fun clearAll() {}
}

/**
 * In-memory store for synthetic tests and unit tests.
 * Idempotent by [SessionId]: saving the same ID twice stores exactly one summary.
 * Never persists to disk or real Room history.
 */
class InMemorySessionStore(
    private val acceptDemo: Boolean = false,
) : SessionStore {

    private val mutex = Mutex()
    private val records = LinkedHashMap<SessionId, SessionSummary>()

    @Volatile
    var failNextSavesRemaining: Int = 0

    @Volatile
    var saveAttemptCount: Int = 0
        private set

    override suspend fun createActive(record: ActiveSessionRecord) = mutex.withLock {
        if (!acceptDemo && (record.mode == SessionMode.DEMO || record.sourceType == StepSourceType.DEMO)) {
            return@withLock
        }
        records.putIfAbsent(
            record.sessionId,
            SessionSummary(
                sessionId = record.sessionId,
                mode = record.mode,
                status = SessionStatus.ACTIVE,
                sourceType = record.sourceType,
                ratio = record.ratio,
                cueChannel = record.cueChannel,
                ghostCueEnabled = record.ghostCueEnabled,
                startedAtEpochMs = record.startedAtEpochMs,
                activeDurationMs = 0L,
                totalStepsDetected = 0,
                configVersion = record.configVersion,
                counts = null,
                windows = emptyList(),
            ),
        )
        Unit
    }

    override suspend fun checkpoint(
        sessionId: SessionId,
        activeDurationMs: Long,
        totalStepsDetected: Int,
        completedWindows: List<WindowRecord>,
        completedTimerIntervals: Int?,
    ) = mutex.withLock {
        val current = records[sessionId] ?: return@withLock
        if (current.status != SessionStatus.ACTIVE) return@withLock
        records[sessionId] = current.copy(
            activeDurationMs = activeDurationMs,
            totalStepsDetected = totalStepsDetected,
            windows = completedWindows,
            completedTimerIntervals = completedTimerIntervals,
        )
    }

    override suspend fun saveFinal(summary: SessionSummary): SaveResult = mutex.withLock {
        saveAttemptCount += 1
        if (!acceptDemo && (summary.mode == SessionMode.DEMO || summary.sourceType == StepSourceType.DEMO)) {
            return@withLock SaveResult.Failed("Demo sessions cannot be persisted")
        }
        if (failNextSavesRemaining > 0) {
            failNextSavesRemaining -= 1
            return@withLock SaveResult.Failed("Simulated storage write failure")
        }
        val existing = records[summary.sessionId]
        if (existing != null && existing.status == SessionStatus.FINISHED) {
            return@withLock SaveResult.Committed(existing)
        }
        val finished = summary.copy(status = SessionStatus.FINISHED)
        records[summary.sessionId] = finished
        SaveResult.Committed(finished)
    }

    override suspend fun deleteActive(sessionId: SessionId) = mutex.withLock {
        val existing = records[sessionId]
        if (existing != null && existing.status == SessionStatus.ACTIVE) {
            records.remove(sessionId)
        }
    }

    override suspend fun markOrphanedActiveInterrupted(): Int = mutex.withLock {
        var marked = 0
        for ((id, record) in records.entries.toList()) {
            if (record.status == SessionStatus.ACTIVE) {
                records[id] = record.copy(
                    status = SessionStatus.INTERRUPTED,
                    counts = null,
                )
                marked += 1
            }
        }
        marked
    }

    override suspend fun findById(sessionId: SessionId): SessionSummary? = mutex.withLock {
        records[sessionId]
    }

    override suspend fun listAll(): List<SessionSummary> = mutex.withLock {
        records.values
            .filter { it.status != SessionStatus.ACTIVE }
            .sortedByDescending { it.startedAtEpochMs }
    }

    override suspend fun deleteById(sessionId: SessionId) = mutex.withLock {
        records.remove(sessionId)
        Unit
    }

    override suspend fun clearAll() = mutex.withLock {
        records.clear()
    }

    suspend fun clear() = mutex.withLock {
        records.clear()
        saveAttemptCount = 0
        failNextSavesRemaining = 0
    }
}

/**
 * Discard-only store injected for demo sessions to guarantee zero persistent trace.
 */
class DiscardSessionStore : SessionStore {
    override suspend fun saveFinal(summary: SessionSummary): SaveResult =
        SaveResult.Failed("Discard store does not persist sessions")

    override suspend fun findById(sessionId: SessionId): SessionSummary? = null

    override suspend fun listAll(): List<SessionSummary> = emptyList()
}

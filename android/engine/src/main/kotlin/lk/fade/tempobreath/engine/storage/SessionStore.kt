package lk.fade.tempobreath.engine.storage

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import lk.fade.tempobreath.engine.model.SaveResult
import lk.fade.tempobreath.engine.model.SessionId
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.SessionSummary
import lk.fade.tempobreath.engine.model.StepSourceType

/** Storage boundary for persisting completed session summaries. */
interface SessionStore {
    suspend fun saveFinal(summary: SessionSummary): SaveResult
    suspend fun findById(sessionId: SessionId): SessionSummary?
    suspend fun listAll(): List<SessionSummary>
}

/**
 * In-memory store for Phase 1 fake/synthetic sessions and unit tests.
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
        if (existing != null) {
            return@withLock SaveResult.Committed(existing)
        }
        records[summary.sessionId] = summary
        SaveResult.Committed(summary)
    }

    override suspend fun findById(sessionId: SessionId): SessionSummary? = mutex.withLock {
        records[sessionId]
    }

    override suspend fun listAll(): List<SessionSummary> = mutex.withLock {
        records.values.sortedByDescending { it.startedAtEpochMs }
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

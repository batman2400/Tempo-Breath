package lk.fade.tempobreath.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertActiveIgnore(session: SessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWindows(windows: List<WindowEntity>)

    @Query("DELETE FROM windows WHERE sessionId = :sessionId")
    suspend fun deleteWindowsForSession(sessionId: String)

    @Query(
        """
        UPDATE sessions
        SET activeDurationMs = :activeDurationMs,
            totalStepsDetected = :totalStepsDetected,
            completedTimerIntervals = :completedTimerIntervals
        WHERE sessionId = :sessionId AND status = 'ACTIVE'
        """,
    )
    suspend fun updateActiveCheckpoint(
        sessionId: String,
        activeDurationMs: Long,
        totalStepsDetected: Int,
        completedTimerIntervals: Int?,
    )

    @Transaction
    suspend fun checkpointWithWindows(
        sessionId: String,
        activeDurationMs: Long,
        totalStepsDetected: Int,
        windows: List<WindowEntity>,
        completedTimerIntervals: Int?,
    ) {
        updateActiveCheckpoint(sessionId, activeDurationMs, totalStepsDetected, completedTimerIntervals)
        if (windows.isNotEmpty()) {
            upsertWindows(windows)
        }
    }

    /** Idempotent atomic final commit by sessionId. */
    @Transaction
    suspend fun commitFinalTransaction(
        session: SessionEntity,
        windows: List<WindowEntity>,
    ): SessionEntity {
        val existing = getSessionEntity(session.sessionId)
        if (existing != null && existing.status == "FINISHED") {
            return existing
        }
        upsertSession(session)
        deleteWindowsForSession(session.sessionId)
        if (windows.isNotEmpty()) {
            upsertWindows(windows)
        }
        return session
    }

    @Query("SELECT * FROM sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSessionEntity(sessionId: String): SessionEntity?

    @Transaction
    @Query("SELECT * FROM sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSessionWithWindows(sessionId: String): SessionWithWindows?

    @Transaction
    @Query("SELECT * FROM sessions WHERE status != 'ACTIVE' ORDER BY startedAtEpochMs DESC")
    fun observeHistoryNewestFirst(): Flow<List<SessionWithWindows>>

    @Transaction
    @Query("SELECT * FROM sessions WHERE status != 'ACTIVE' ORDER BY startedAtEpochMs DESC")
    suspend fun listHistoryNewestFirst(): List<SessionWithWindows>

    /** Marks orphaned ACTIVE sessions INTERRUPTED on process restart and strips any score. */
    @Query(
        """
        UPDATE sessions
        SET status = 'INTERRUPTED',
            completeWindows = NULL,
            measuredWindows = NULL,
            steadyWindows = NULL
        WHERE status = 'ACTIVE'
        """,
    )
    suspend fun markOrphanedActiveInterrupted(): Int

    @Query("DELETE FROM sessions WHERE sessionId = :sessionId AND status = 'ACTIVE'")
    suspend fun deleteActiveSession(sessionId: String)

    @Query("DELETE FROM sessions WHERE sessionId = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("DELETE FROM sessions")
    suspend fun clearAllSessions()

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun countAllSessions(): Int

    @Query("SELECT COUNT(*) FROM windows WHERE sessionId = :sessionId")
    suspend fun countWindowsForSession(sessionId: String): Int

    @Query("SELECT COUNT(*) FROM windows")
    suspend fun countAllWindows(): Int
}

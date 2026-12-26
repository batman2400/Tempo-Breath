package lk.fade.tempobreath.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Stored session modes in Room (architecture.md: strictly NO demo mode in the stored enum).
 */
enum class StoredSessionMode {
    RUN_WALK,
    GYM,
    RECOVERY,
}

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey
    val sessionId: String,
    val mode: String,
    val status: String,
    val startedAtEpochMs: Long,
    val activeDurationMs: Long,
    val totalStepsDetected: Int,
    val ratioLabel: String,
    val cueChannel: String,
    val ghostCueEnabled: Boolean,
    val configVersion: String,
    val completeWindows: Int?,
    val measuredWindows: Int?,
    val steadyWindows: Int?,
    val completedTimerIntervals: Int?,
)

@Entity(
    tableName = "windows",
    primaryKeys = ["sessionId", "ordinal"],
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId"])],
)
data class WindowEntity(
    val sessionId: String,
    val ordinal: Int,
    val targetSpm: Double?,
    val observedSpm: Double?,
    val unmeasuredReason: String?,
    val steady: Boolean?,
)

data class SessionWithWindows(
    @Embedded val session: SessionEntity,
    @Relation(
        parentColumn = "sessionId",
        entityColumn = "sessionId",
    )
    val windows: List<WindowEntity>,
)

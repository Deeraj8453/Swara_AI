package com.swara.ai.domain.audit

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.swara.ai.domain.tools.ToolRiskLevel
import kotlinx.coroutines.flow.Flow
import java.util.UUID

// ─────────────────────────────────────────────────────────────────────────────
// Phase 53 — Audit System
//
// Every AI action that involves a tool execution (MEDIUM risk or above) is
// recorded as an immutable AuditEvent. This gives the user full transparency
// into what Swara has done on their behalf.
//
// Data stored per event:
//   • Timestamp, user ID, device fingerprint
//   • Action description and tool name
//   • Risk level at time of execution
//   • Whether user explicitly confirmed the action
//   • Execution result (SUCCESS / FAILURE / DENIED)
//   • Failure reason if applicable
//
// Data NEVER stored:
//   • Raw voice recordings
//   • Full conversation transcripts
//   • API keys or tokens
// ─────────────────────────────────────────────────────────────────────────────

/** Immutable result of a tool execution from an audit perspective. */
enum class AuditOutcome {
    SUCCESS,    // Tool executed and completed normally
    FAILURE,    // Tool threw an exception
    DENIED,     // User declined confirmation
    BLOCKED,    // Blocked by ToolRiskEngine (e.g., biometric failed, policy block)
    INJECTED    // Input blocked by PromptInjectionDetector
}

/** Room entity for a single audit event. Immutable after insertion. */
@Entity(tableName = "audit_events")
data class AuditEventEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "timestamp") val timestamp: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "user_id") val userId: String = "local",
    @ColumnInfo(name = "device_id") val deviceId: String = "",
    @ColumnInfo(name = "action_description") val actionDescription: String,
    @ColumnInfo(name = "tool_name") val toolName: String,
    @ColumnInfo(name = "risk_level") val riskLevel: String,      // ToolRiskLevel.name
    @ColumnInfo(name = "confirmation_status") val confirmationStatus: String, // "CONFIRMED" | "NOT_REQUIRED" | "DENIED"
    @ColumnInfo(name = "outcome") val outcome: String,            // AuditOutcome.name
    @ColumnInfo(name = "failure_reason") val failureReason: String? = null,
    @ColumnInfo(name = "injection_score") val injectionScore: Int = 0
)

@Dao
interface AuditEventDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events ORDER BY timestamp DESC LIMIT :limit")
    fun getRecent(limit: Int = 100): Flow<List<AuditEventEntity>>

    @Query("SELECT * FROM audit_events WHERE timestamp >= :since ORDER BY timestamp DESC")
    suspend fun getSince(since: Long): List<AuditEventEntity>

    @Query("SELECT * FROM audit_events WHERE outcome = :outcome ORDER BY timestamp DESC LIMIT 50")
    fun getByOutcome(outcome: String): Flow<List<AuditEventEntity>>

    @Query("DELETE FROM audit_events WHERE timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("SELECT COUNT(*) FROM audit_events")
    suspend fun count(): Int
}

package com.swara.ai.domain.ai

import android.util.Log
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 30 — AI Telemetry: token usage + cost tracking + latency monitoring.
 *
 * Every AI call is logged to the [AiUsageEvent] Room table so the admin dashboard
 * can display per-user cost, total token spend, and provider breakdown.
 */

// ─────────────────────────────────────────────────────────────────────────────
// Room entity
// ─────────────────────────────────────────────────────────────────────────────

@Entity(tableName = "ai_usage_events")
data class AiUsageEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "ts") val timestampMs: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "user_id") val userId: String? = null,
    @ColumnInfo(name = "conversation_id") val conversationId: String? = null,
    @ColumnInfo(name = "provider") val provider: String,
    @ColumnInfo(name = "model") val model: String,
    @ColumnInfo(name = "task_type") val taskType: String,
    @ColumnInfo(name = "input_tokens") val inputTokens: Int,
    @ColumnInfo(name = "output_tokens") val outputTokens: Int,
    @ColumnInfo(name = "latency_ms") val latencyMs: Long,
    @ColumnInfo(name = "cost_usd") val costUsd: Float,
    @ColumnInfo(name = "success") val success: Boolean,
    @ColumnInfo(name = "error_msg") val errorMessage: String? = null
)

// ─────────────────────────────────────────────────────────────────────────────
// DAO
// ─────────────────────────────────────────────────────────────────────────────

@Dao
interface AiUsageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: AiUsageEvent)

    @Query("SELECT * FROM ai_usage_events ORDER BY ts DESC LIMIT :limit")
    fun recentEvents(limit: Int = 100): Flow<List<AiUsageEvent>>

    @Query("SELECT SUM(cost_usd) FROM ai_usage_events WHERE user_id = :userId")
    suspend fun totalCostForUser(userId: String): Float?

    @Query("SELECT SUM(output_tokens) FROM ai_usage_events WHERE ts > :sinceMs")
    suspend fun totalOutputTokensSince(sinceMs: Long): Int?

    @Query("SELECT COUNT(*) FROM ai_usage_events WHERE success = 0 AND ts > :sinceMs")
    suspend fun errorCountSince(sinceMs: Long): Int

    @Query("DELETE FROM ai_usage_events WHERE ts < :beforeMs")
    suspend fun pruneOlderThan(beforeMs: Long)
}

// ─────────────────────────────────────────────────────────────────────────────
// Telemetry recorder
// ─────────────────────────────────────────────────────────────────────────────

@Singleton
class AiTelemetry @Inject constructor(
    private val dao: AiUsageDao
) {
    companion object {
        private const val TAG = "AiTelemetry"
        private const val RETAIN_MS = 30L * 24 * 60 * 60 * 1000 // 30 days
    }

    suspend fun record(
        provider: AiProvider,
        model: String,
        taskType: TaskType,
        inputTokens: Int,
        outputTokens: Int,
        latencyMs: Long,
        success: Boolean,
        userId: String? = null,
        conversationId: String? = null,
        errorMessage: String? = null
    ) {
        val costUsd = (outputTokens / 1000f) * provider.costPer1kOutputTokens
        val event = AiUsageEvent(
            userId = userId,
            conversationId = conversationId,
            provider = provider.id,
            model = model,
            taskType = taskType.name,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            latencyMs = latencyMs,
            costUsd = costUsd,
            success = success,
            errorMessage = errorMessage
        )
        try {
            dao.insert(event)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist telemetry: ${e.message}")
        }
        Log.d(TAG, "AI call: ${provider.id} | ${inputTokens}in/${outputTokens}out | " +
                "${latencyMs}ms | \$${String.format("%.5f", costUsd)}")
    }

    suspend fun pruneOldEvents() {
        dao.pruneOlderThan(System.currentTimeMillis() - RETAIN_MS)
    }
}

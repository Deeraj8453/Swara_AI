package com.swara.ai.domain.audit

import android.util.Log
import com.swara.ai.domain.tools.ToolRiskLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 53 — Production Audit Logger.
 *
 * Records every significant AI action to the immutable [AuditEventEntity] store.
 * Logging is always fire-and-forget — it never blocks the main execution path.
 *
 * Automatic retention: audit events older than 90 days are purged on startup.
 *
 * Usage:
 * ```kotlin
 * auditLogger.log(
 *     action = "Send SMS to +91-98765-43210",
 *     toolName = "send_sms",
 *     riskLevel = ToolRiskLevel.HIGH,
 *     confirmed = true,
 *     outcome = AuditOutcome.SUCCESS
 * )
 * ```
 */
@Singleton
class AuditLogger @Inject constructor(
    private val auditEventDao: AuditEventDao
) {
    companion object {
        private const val TAG = "AuditLogger"
        private val RETENTION_MS = TimeUnit.DAYS.toMillis(90)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        purgeOldEvents()
    }

    /**
     * Records a tool execution event. Fire-and-forget — never blocks.
     *
     * @param action     Human-readable description of what was attempted.
     * @param toolName   Name of the tool that was invoked.
     * @param riskLevel  Risk level at time of execution.
     * @param confirmed  Whether user explicitly confirmed the action.
     * @param outcome    The result of the execution.
     * @param failureReason Optional failure message.
     * @param injectionScore Prompt injection score if applicable.
     */
    fun log(
        action: String,
        toolName: String,
        riskLevel: ToolRiskLevel,
        confirmed: Boolean,
        outcome: AuditOutcome,
        failureReason: String? = null,
        injectionScore: Int = 0
    ) {
        scope.launch {
            try {
                val event = AuditEventEntity(
                    actionDescription = action.take(500), // Guard against huge descriptions
                    toolName = toolName,
                    riskLevel = riskLevel.name,
                    confirmationStatus = when {
                        !riskLevel.requiresConfirmation -> "NOT_REQUIRED"
                        confirmed -> "CONFIRMED"
                        else -> "DENIED"
                    },
                    outcome = outcome.name,
                    failureReason = failureReason?.take(200),
                    injectionScore = injectionScore
                )
                auditEventDao.insert(event)
                Log.d(TAG, "Audit: $toolName → $outcome [risk=${riskLevel.name}]")
            } catch (e: Exception) {
                // Audit failures must never crash the app
                Log.e(TAG, "Failed to write audit event: ${e.message}")
            }
        }
    }

    /**
     * Records a blocked prompt injection attempt.
     */
    fun logInjectionAttempt(
        rawInput: String,
        injectionScore: Int,
        triggeredPatterns: List<String>
    ) {
        scope.launch {
            try {
                auditEventDao.insert(
                    AuditEventEntity(
                        actionDescription = "Prompt injection blocked [score=$injectionScore]",
                        toolName = "NONE",
                        riskLevel = ToolRiskLevel.CRITICAL.name,
                        confirmationStatus = "NOT_REQUIRED",
                        outcome = AuditOutcome.INJECTED.name,
                        failureReason = triggeredPatterns.take(5).joinToString("; ")
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to log injection attempt: ${e.message}")
            }
        }
    }

    /** Recent audit events as a Flow — suitable for an audit history UI. */
    fun recentEvents(limit: Int = 100): Flow<List<AuditEventEntity>> =
        auditEventDao.getRecent(limit)

    /** Returns all events since [sinceMs] epoch timestamp. */
    suspend fun eventsSince(sinceMs: Long): List<AuditEventEntity> =
        auditEventDao.getSince(sinceMs)

    private fun purgeOldEvents() {
        scope.launch {
            try {
                val cutoff = System.currentTimeMillis() - RETENTION_MS
                auditEventDao.deleteOlderThan(cutoff)
                Log.d(TAG, "Audit log purge complete (cutoff: $cutoff)")
            } catch (e: Exception) {
                Log.e(TAG, "Audit purge failed: ${e.message}")
            }
        }
    }
}

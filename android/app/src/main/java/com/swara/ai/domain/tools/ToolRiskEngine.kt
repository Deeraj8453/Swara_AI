package com.swara.ai.domain.tools

import android.util.Log
import com.swara.ai.domain.audit.AuditLogger
import com.swara.ai.domain.audit.AuditOutcome
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Phase 53 — Tool Risk Engine.
 *
 * Central enforcement point for tool execution safety. Sits between the
 * [AgentOrchestrator] and actual tool execution.
 *
 * Decision flow:
 *   LOW risk    → execute immediately
 *   MEDIUM risk → execute immediately but log (confirmation only on ambiguity)
 *   HIGH risk   → suspend until user confirms via [ConfirmationRequest]
 *   CRITICAL    → suspend until user confirms AND biometric auth succeeds
 *
 * The engine emits [ConfirmationRequest] events on its shared flow. The UI
 * must collect these, show a confirmation dialog, then call [submitConfirmation].
 *
 * IMPORTANT: Authorization is enforced HERE, not inside the LLM. The LLM
 * decides WHAT to do; the Risk Engine decides WHETHER it is allowed to.
 */
@Singleton
class ToolRiskEngine @Inject constructor(
    private val auditLogger: AuditLogger
) {
    companion object {
        private const val TAG = "ToolRiskEngine"
    }

    /**
     * A pending confirmation request emitted to the UI layer.
     *
     * [requiresBiometric] is true for CRITICAL risk actions. The UI must
     * trigger biometric authentication itself before calling [submitConfirmation].
     * This keeps the biometric API (which needs a FragmentActivity) in the UI layer.
     */
    data class ConfirmationRequest(
        val requestId: String,
        val toolName: String,
        val actionDescription: String,
        val riskLevel: ToolRiskLevel,
        val args: Map<String, String>,
        val requiresBiometric: Boolean = false
    )

    private val _confirmationRequests = MutableSharedFlow<ConfirmationRequest>(extraBufferCapacity = 16)
    val confirmationRequests: SharedFlow<ConfirmationRequest> = _confirmationRequests.asSharedFlow()

    /** Pending continuations waiting for user response: requestId → (confirmed: Boolean) -> Unit */
    private val pendingConfirmations = ConcurrentHashMap<String, (Boolean) -> Unit>()

    /**
     * Evaluates whether [tool] may be executed with [args].
     *
     * @return [ExecutionDecision.Allow] if execution should proceed,
     *         [ExecutionDecision.Deny] if execution was blocked/denied.
     */
    suspend fun evaluate(
        tool: SwaraTool,
        args: Map<String, String>,
        actionDescription: String
    ): ExecutionDecision {
        val risk = tool.riskLevel

        return when (risk) {
            ToolRiskLevel.LOW -> {
                // No confirmation needed, no audit entry for low-risk reads
                Log.v(TAG, "LOW risk — executing ${tool.name} directly")
                ExecutionDecision.Allow
            }

            ToolRiskLevel.MEDIUM -> {
                // Log to audit but execute without blocking confirmation
                auditLogger.log(
                    action = actionDescription,
                    toolName = tool.name,
                    riskLevel = risk,
                    confirmed = false,
                    outcome = AuditOutcome.SUCCESS // optimistic — will be updated by caller if it fails
                )
                Log.i(TAG, "MEDIUM risk — executing ${tool.name} with audit log")
                ExecutionDecision.Allow
            }

            ToolRiskLevel.HIGH -> {
                // Suspend until user explicitly confirms
                val confirmed = awaitUserConfirmation(tool, args, actionDescription, risk)
                if (confirmed) {
                    auditLogger.log(action = actionDescription, toolName = tool.name, riskLevel = risk, confirmed = true, outcome = AuditOutcome.SUCCESS)
                    ExecutionDecision.Allow
                } else {
                    auditLogger.log(action = actionDescription, toolName = tool.name, riskLevel = risk, confirmed = false, outcome = AuditOutcome.DENIED)
                    ExecutionDecision.Deny("User declined confirmation for HIGH risk action: ${tool.name}")
                }
            }

            ToolRiskLevel.CRITICAL -> {
                // Emit a confirmation request with requiresBiometric=true.
                // The UI layer is responsible for triggering BiometricPrompt
                // (which requires a FragmentActivity) before confirming.
                val confirmed = awaitUserConfirmation(
                    tool, args, actionDescription, risk, requiresBiometric = true
                )
                if (confirmed) {
                    auditLogger.log(action = actionDescription, toolName = tool.name, riskLevel = risk, confirmed = true, outcome = AuditOutcome.SUCCESS)
                    Log.i(TAG, "CRITICAL action ${tool.name} authorized by user + biometric")
                    ExecutionDecision.Allow
                } else {
                    auditLogger.log(action = actionDescription, toolName = tool.name, riskLevel = risk, confirmed = false, outcome = AuditOutcome.DENIED)
                    ExecutionDecision.Deny("User denied CRITICAL action: ${tool.name}")
                }
            }
        }
    }

    /**
     * Called by the UI when the user responds to a confirmation dialog.
     *
     * @param requestId The ID from the [ConfirmationRequest].
     * @param confirmed `true` if the user approved, `false` if they declined.
     */
    fun submitConfirmation(requestId: String, confirmed: Boolean) {
        pendingConfirmations.remove(requestId)?.invoke(confirmed)
            ?: Log.w(TAG, "No pending confirmation for requestId=$requestId")
    }

    private suspend fun awaitUserConfirmation(
        tool: SwaraTool,
        args: Map<String, String>,
        actionDescription: String,
        risk: ToolRiskLevel,
        requiresBiometric: Boolean = false
    ): Boolean = suspendCancellableCoroutine { cont ->
        val requestId = java.util.UUID.randomUUID().toString()

        // Register the continuation BEFORE emitting — avoids a race
        pendingConfirmations[requestId] = { confirmed -> if (cont.isActive) cont.resume(confirmed) }

        val request = ConfirmationRequest(
            requestId = requestId,
            toolName = tool.name,
            actionDescription = actionDescription,
            riskLevel = risk,
            args = args,
            requiresBiometric = requiresBiometric
        )

        // Emit to UI; non-blocking
        val emitted = _confirmationRequests.tryEmit(request)
        if (!emitted) {
            Log.e(TAG, "ConfirmationRequest buffer full — auto-denying ${tool.name}")
            pendingConfirmations.remove(requestId)
            if (cont.isActive) cont.resume(false)
        }

        cont.invokeOnCancellation {
            pendingConfirmations.remove(requestId)
        }
    }
}

/** Result of a risk engine evaluation. */
sealed class ExecutionDecision {
    object Allow : ExecutionDecision()
    data class Deny(val reason: String) : ExecutionDecision()
}

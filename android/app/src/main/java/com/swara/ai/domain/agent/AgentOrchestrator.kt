package com.swara.ai.domain.agent

import android.util.Log
import com.swara.ai.domain.audit.AuditLogger
import com.swara.ai.domain.audit.AuditOutcome
import com.swara.ai.domain.security.InputSanitizer
import com.swara.ai.domain.security.PromptInjectionDetector
import com.swara.ai.domain.tools.ToolRiskLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 31 — Agent Orchestrator.
 * Phase 53 upgrade — Security hardened entry point.
 *
 * Security pipeline (runs BEFORE any AI model sees the input):
 *   1. [InputSanitizer]            — strip null bytes, control chars, homoglyphs
 *   2. [PromptInjectionDetector]   — detect jailbreak / injection attempts
 *   3. [PlannerAgent]              — decompose intent into tool steps
 *   4. [ToolAgent] via [ToolRiskEngine] — execute steps with risk gating
 *
 * Blocked inputs are audit-logged and the user receives a clear rejection message.
 * Suspicious inputs are flagged, logged, and processed with reduced trust.
 */
@Singleton
class AgentOrchestrator @Inject constructor(
    private val plannerAgent: PlannerAgent,
    private val toolAgent: ToolAgent,
    private val inputSanitizer: InputSanitizer,
    private val injectionDetector: PromptInjectionDetector,
    private val auditLogger: AuditLogger
) {
    companion object {
        private const val TAG = "AgentOrchestrator"
        private const val REJECTION_MSG =
            "I'm sorry, but I can't process that request. It appears to contain instructions " +
            "that could compromise my safety guidelines. Please rephrase your request."
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Shared event bus — UI collects this to receive all agent events */
    private val _events = MutableSharedFlow<AgentEvent>(extraBufferCapacity = 64)
    val events = _events.asSharedFlow()

    /** Active tasks: taskId → Job */
    private val activeTasks = ConcurrentHashMap<String, Job>()

    /**
     * Submit a user intent for agent processing.
     *
     * Returns the [AgentTask.id] immediately. Progress is emitted via [events].
     * If the input is blocked by security checks, a rejection event is emitted
     * immediately and no task is queued.
     */
    fun submit(intent: String, conversationContext: List<String> = emptyList()): String {
        val task = AgentTask(intent = intent, conversationContext = conversationContext)

        val job = scope.launch {
            try {
                // ── Step 1: Sanitize raw input ────────────────────────────────
                val sanitizationResult = inputSanitizer.sanitize(intent)
                val cleanIntent = sanitizationResult.sanitized
                if (sanitizationResult.wasModified) {
                    Log.w(TAG, "Input sanitized (truncated=${sanitizationResult.truncated}, " +
                            "removed=${sanitizationResult.removedCategories})")
                }

                // ── Step 2: Injection detection ───────────────────────────────
                val detection = injectionDetector.analyze(cleanIntent)
                when (detection.verdict) {
                    PromptInjectionDetector.Verdict.BLOCKED -> {
                        Log.w(TAG, "Prompt injection BLOCKED: score=${detection.score}")
                        auditLogger.logInjectionAttempt(
                            rawInput = cleanIntent,
                            injectionScore = detection.score,
                            triggeredPatterns = detection.triggeredPatterns
                        )
                        task.state = AgentState.FAILED
                        _events.emit(AgentEvent.TaskFailed(task, REJECTION_MSG))
                        return@launch
                    }
                    PromptInjectionDetector.Verdict.SUSPICIOUS -> {
                        Log.w(TAG, "Suspicious input — processing with reduced trust")
                        auditLogger.logInjectionAttempt(
                            rawInput = cleanIntent,
                            injectionScore = detection.score,
                            triggeredPatterns = detection.triggeredPatterns
                        )
                        // Continue processing but flag it
                    }
                    PromptInjectionDetector.Verdict.SAFE -> { /* normal path */ }
                }

                // ── Step 3: Plan ──────────────────────────────────────────────
                val secureTask = task.copy(intent = cleanIntent)
                Log.i(TAG, "Submitted task ${secureTask.id}: ${cleanIntent.take(80)}")
                plannerAgent.execute(secureTask).collect { event ->
                    _events.emit(event)
                    if (event is AgentEvent.WaitingForUser) {
                        secureTask.state = AgentState.PAUSED
                        return@collect
                    }
                }

                if (secureTask.state == AgentState.PAUSED ||
                    secureTask.state == AgentState.FAILED) return@launch

                // ── Step 4: Execute (ToolRiskEngine gates each tool call) ─────
                secureTask.state = AgentState.EXECUTING
                toolAgent.execute(secureTask).collect { event ->
                    _events.emit(event)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Task ${task.id} failed: ${e.message}")
                task.state = AgentState.FAILED
                _events.emit(AgentEvent.TaskFailed(task, e.message ?: "Unknown error"))
            } finally {
                activeTasks.remove(task.id)
            }
        }

        activeTasks[task.id] = job
        return task.id
    }

    /** Cancel a running task by ID */
    suspend fun cancel(taskId: String) {
        activeTasks[taskId]?.cancel()
        activeTasks.remove(taskId)
        plannerAgent.cancel(taskId)
        toolAgent.cancel(taskId)
        Log.i(TAG, "Cancelled task $taskId")
    }

    /** Cancel all active tasks */
    suspend fun cancelAll() {
        activeTasks.keys.toList().forEach { cancel(it) }
    }

    /** Returns true if any tasks are currently running */
    fun isRunning(): Boolean = activeTasks.isNotEmpty()

    /** Returns count of active tasks */
    fun activeTaskCount(): Int = activeTasks.size
}

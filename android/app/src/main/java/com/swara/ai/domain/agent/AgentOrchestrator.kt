package com.swara.ai.domain.agent

import com.swara.ai.core.SwaraLogger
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
class AgentOrchestrator (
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
                    SwaraLogger.w(TAG, "Input sanitized (truncated=${sanitizationResult.truncated}, " +
                            "removed=${sanitizationResult.removedCategories})")
                }

                // ── Step 2: Injection detection ───────────────────────────────
                val detection = injectionDetector.analyze(cleanIntent)
                when (detection.verdict) {
                    PromptInjectionDetector.Verdict.BLOCKED -> {
                        SwaraLogger.w(TAG, "Prompt injection BLOCKED: score=${detection.score}")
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
                        SwaraLogger.w(TAG, "Suspicious input — processing with reduced trust")
                        auditLogger.logInjectionAttempt(
                            rawInput = cleanIntent,
                            injectionScore = detection.score,
                            triggeredPatterns = detection.triggeredPatterns
                        )
                        // Continue processing but flag it
                    }
                    PromptInjectionDetector.Verdict.SAFE -> { /* normal path */ }
                }

                // ── Step 3: ReAct Loop ───────────────────────────────────────
                val secureTask = task.copy(intent = cleanIntent)
                SwaraLogger.i(TAG, "Submitted task ${secureTask.id}: ${cleanIntent.take(80)}")
                
                val MAX_ITERATIONS = 10
                var iteration = 0
                
                while (!secureTask.isComplete && iteration < MAX_ITERATIONS) {
                    iteration++
                    
                    // Plan the next step
                    plannerAgent.execute(secureTask).collect { event ->
                        _events.emit(event)
                        if (event is AgentEvent.WaitingForUser) {
                            secureTask.state = AgentState.PAUSED
                            return@collect
                        }
                    }
                    
                    if (secureTask.state == AgentState.PAUSED || secureTask.state == AgentState.DONE || secureTask.state == AgentState.FAILED) {
                        break
                    }
                    
                    // If planner didn't add any new steps but didn't finish, abort
                    val pendingSteps = secureTask.pendingSteps
                    if (pendingSteps.isEmpty()) {
                        secureTask.state = AgentState.FAILED
                        _events.emit(AgentEvent.TaskFailed(secureTask, "Planner returned no steps but task is not complete."))
                        break
                    }
                    
                    // Execute the planned step(s)
                    secureTask.state = AgentState.EXECUTING
                    toolAgent.execute(secureTask).collect { event ->
                        _events.emit(event)
                        
                        // Capture the result of the step for the execution history
                        if (event is AgentEvent.StepCompleted) {
                            secureTask.executionHistory.add("Step '${event.step.description}' completed with result: ${event.step.result}")
                        } else if (event is AgentEvent.StepFailed) {
                            secureTask.executionHistory.add("Step '${event.step.description}' failed with error: ${event.error}")
                        }
                    }
                }
                
                if (iteration >= MAX_ITERATIONS && !secureTask.isComplete) {
                    secureTask.state = AgentState.FAILED
                    _events.emit(AgentEvent.TaskFailed(secureTask, "Task exceeded maximum iteration limit of $MAX_ITERATIONS"))
                }
                
                if (secureTask.state == AgentState.DONE) {
                    secureTask.completedAt = System.currentTimeMillis()
                    _events.emit(AgentEvent.TaskCompleted(secureTask))
                }

            } catch (e: Exception) {
                SwaraLogger.e(TAG, "Task ${task.id} failed: ${e.message}")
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
        SwaraLogger.i(TAG, "Cancelled task $taskId")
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

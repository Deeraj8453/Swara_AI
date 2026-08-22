package com.swara.ai.domain.agent

import com.swara.ai.domain.ai.AiResponse
import kotlinx.coroutines.flow.Flow

/**
 * Phase 31 — Agent Framework Core Types
 *
 * An [Agent] is an autonomous unit that can plan and execute multi-step tasks.
 * Agents are orchestrated by [AgentOrchestrator] which routes user intents
 * to the most capable agent.
 *
 * Architecture:
 *   User Intent → AgentOrchestrator → PlannerAgent (decompose)
 *                                   → SpecialistAgent(s) (execute steps)
 *                                   → MemoryAgent (store result)
 */

// ── State ─────────────────────────────────────────────────────────────────────

enum class AgentState {
    IDLE,        // not started
    PLANNING,    // decomposing intent into steps
    EXECUTING,   // running steps
    PAUSED,      // waiting for user input
    DONE,        // completed successfully
    FAILED,      // unrecoverable error
    CANCELLED    // user cancelled
}

// ── Task model ────────────────────────────────────────────────────────────────

data class AgentStep(
    val id: String,
    val description: String,
    val toolName: String? = null,          // null = AI reasoning step
    val toolInput: Map<String, String> = emptyMap(),
    var state: AgentState = AgentState.IDLE,
    var result: String? = null,
    var errorMessage: String? = null
)

data class AgentTask(
    val id: String = java.util.UUID.randomUUID().toString(),
    val intent: String,                    // original user intent
    val conversationContext: List<String> = emptyList(), // previous messages
    val steps: MutableList<AgentStep> = mutableListOf(),
    val executionHistory: MutableList<String> = mutableListOf(), // ReAct observation trace
    var state: AgentState = AgentState.IDLE,
    var finalResult: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    var completedAt: Long? = null
) {
    val isComplete: Boolean get() = state == AgentState.DONE || state == AgentState.FAILED
    val pendingSteps: List<AgentStep> get() = steps.filter { it.state == AgentState.IDLE }
    val completedSteps: List<AgentStep> get() = steps.filter { it.state == AgentState.DONE }
}

// ── Progress events ───────────────────────────────────────────────────────────

sealed class AgentEvent {
    data class PlanCreated(val task: AgentTask) : AgentEvent()
    data class Reasoning(val taskId: String, val thought: String) : AgentEvent() // Emitted for verbalization
    data class StepStarted(val taskId: String, val step: AgentStep) : AgentEvent()
    data class StepCompleted(val taskId: String, val step: AgentStep) : AgentEvent()
    data class StepFailed(val taskId: String, val step: AgentStep, val error: String) : AgentEvent()
    data class TaskCompleted(val task: AgentTask) : AgentEvent()
    data class TaskFailed(val task: AgentTask, val reason: String) : AgentEvent()
    data class AiToken(val taskId: String, val token: String) : AgentEvent()
    data class WaitingForUser(val taskId: String, val prompt: String) : AgentEvent()
}

// ── Agent interface ───────────────────────────────────────────────────────────

interface Agent {
    /** Human-readable name for logging and UI display */
    val name: String

    /** Returns true if this agent can handle the given intent */
    suspend fun canHandle(intent: String): Boolean

    /**
     * Execute the given [task]. Emits [AgentEvent]s as work progresses.
     * The flow completes when the task is done or failed.
     * Callers should call [cancel] to stop execution early.
     */
    fun execute(task: AgentTask): Flow<AgentEvent>

    /** Cancel any in-progress execution for [taskId] */
    suspend fun cancel(taskId: String)
}

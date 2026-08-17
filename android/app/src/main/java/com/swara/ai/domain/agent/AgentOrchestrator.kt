package com.swara.ai.domain.agent

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 31 — Agent Orchestrator.
 *
 * Routes user intents to the appropriate agent(s):
 *   1. [PlannerAgent] always runs first to decompose the intent.
 *   2. [ToolAgent] executes the resulting steps.
 *   3. Results are streamed back to the caller via [AgentEvent] flow.
 *
 * Supports:
 *   • Parallel step execution (where steps are independent)
 *   • Task cancellation
 *   • Active task tracking (UI can query current tasks)
 */
@Singleton
class AgentOrchestrator @Inject constructor(
    private val plannerAgent: PlannerAgent,
    private val toolAgent: ToolAgent
) {
    companion object {
        private const val TAG = "AgentOrchestrator"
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
     */
    fun submit(intent: String, conversationContext: List<String> = emptyList()): String {
        val task = AgentTask(intent = intent, conversationContext = conversationContext)
        Log.i(TAG, "Submitted task ${task.id}: $intent")

        val job = scope.launch {
            try {
                // Step 1: Plan
                plannerAgent.execute(task).collect { event ->
                    _events.emit(event)
                    if (event is AgentEvent.WaitingForUser) {
                        task.state = AgentState.PAUSED
                        return@collect
                    }
                }

                if (task.state == AgentState.PAUSED || task.state == AgentState.FAILED) return@launch

                // Step 2: Execute
                task.state = AgentState.EXECUTING
                toolAgent.execute(task).collect { event ->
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

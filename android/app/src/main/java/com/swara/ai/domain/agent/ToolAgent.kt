package com.swara.ai.domain.agent

import android.util.Log
import com.swara.ai.domain.ai.*
import com.swara.ai.domain.tools.ToolDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Phase 31 — Tool Agent.
 *
 * Executes [AgentStep]s that have a [AgentStep.toolName] by routing them
 * through the existing [ToolDispatcher]. Steps without a tool name are
 * executed as AI reasoning (chain-of-thought) using [AiRouter].
 *
 * Supports retry with exponential backoff for transient tool failures.
 */
class ToolAgent @Inject constructor(
    private val toolDispatcher: ToolDispatcher,
    private val aiRouter: AiRouter
) : Agent {

    companion object {
        private const val TAG = "ToolAgent"
        private const val MAX_RETRIES = 2
    }

    override val name = "ToolAgent"
    private val cancelFlags = ConcurrentHashMap<String, Boolean>()

    override suspend fun canHandle(intent: String): Boolean = true

    override fun execute(task: AgentTask): Flow<AgentEvent> = flow {
        cancelFlags[task.id] = false

        for (step in task.steps) {
            if (cancelFlags[task.id] == true) break
            if (step.state == AgentState.DONE) continue

            step.state = AgentState.EXECUTING
            emit(AgentEvent.StepStarted(task.id, step))

            var success = false
            var lastError = ""

            repeat(MAX_RETRIES + 1) { attempt ->
                if (success || cancelFlags[task.id] == true) return@repeat
                try {
                    val result = if (step.toolName != null) {
                        executeToolStep(task.id, step)
                    } else {
                        executeAiStep(task, step) { token ->
                            // Emit tokens as they stream
                        }
                    }
                    step.result = result
                    step.state = AgentState.DONE
                    success = true
                } catch (e: Exception) {
                    lastError = e.message ?: "Unknown error"
                    Log.w(TAG, "Step ${step.id} attempt $attempt failed: $lastError")
                    if (attempt < MAX_RETRIES) kotlinx.coroutines.delay(500L * (attempt + 1))
                }
            }

            if (success) {
                emit(AgentEvent.StepCompleted(task.id, step))
            } else {
                step.state = AgentState.FAILED
                step.errorMessage = lastError
                emit(AgentEvent.StepFailed(task.id, step, lastError))
                // Non-fatal: continue with remaining steps
            }
        }

        val failed = task.steps.filter { it.state == AgentState.FAILED }
        val results = task.steps.filter { it.state == AgentState.DONE }
            .mapNotNull { it.result }
            .joinToString("\n")

        task.finalResult = results
        task.state = if (failed.isEmpty()) AgentState.DONE else AgentState.FAILED
        task.completedAt = System.currentTimeMillis()

        if (task.state == AgentState.DONE) {
            emit(AgentEvent.TaskCompleted(task))
        } else {
            emit(AgentEvent.TaskFailed(task, "${failed.size} steps failed"))
        }

        cancelFlags.remove(task.id)
    }

    override suspend fun cancel(taskId: String) {
        cancelFlags[taskId] = true
    }

    private suspend fun executeToolStep(taskId: String, step: AgentStep): String {
        val toolName = step.toolName ?: return ""
        // ToolDispatcher.execute(name, params) → String result
        return toolDispatcher.execute(toolName, step.toolInput)
    }

    private suspend fun executeAiStep(
        task: AgentTask,
        step: AgentStep,
        onToken: (String) -> Unit
    ): String {
        val messages = mutableListOf<ChatMessage>()
        task.conversationContext.forEach { contextLine ->
            val role = if (contextLine.startsWith("assistant:")) MessageRole.ASSISTANT else MessageRole.USER
            val content = contextLine.substringAfter(": ").trim()
            if (content.isNotBlank()) {
                messages.add(ChatMessage(role, content))
            }
        }
        messages.add(ChatMessage(MessageRole.USER, step.description))

        val request = AiRequest(
            messages = messages,
            stream = true,
            taskType = TaskType.GENERAL,
            maxTokens = 1024
        )
        val sb = StringBuilder()
        aiRouter.chat(request).collect { response ->
            when (response) {
                is AiResponse.Token    -> { sb.append(response.text); onToken(response.text) }
                is AiResponse.FatalError -> throw Exception(response.message)
                else -> {}
            }
        }
        return sb.toString()
    }
}

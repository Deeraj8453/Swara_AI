package com.swara.ai.domain.agent

import com.swara.ai.core.SwaraLogger
import com.swara.ai.domain.ai.*
import com.swara.ai.domain.vision.ScreenContextManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.cancelAndJoin

import kotlinx.coroutines.flow.first
import com.swara.ai.domain.repository.SettingsRepository

/**
 * PlannerAgent.kt
 */
class PlannerAgent (
    private val aiRouter: AiRouter,
    private val screenContextManager: ScreenContextManager,
    private val settingsRepository: SettingsRepository,
    private val personaEngine: PersonaEngine
) : Agent {

    companion object {
        private const val TAG = "PlannerAgent"
        
        fun buildSystemPrompt(persona: Persona): String {
            return """
You are the central planner for an AI assistant. You operate in a loop: OBSERVE -> REASON -> ACT.
Given the user's intent and the execution history of what has been done so far, determine the SINGLE NEXT STEP to take.

[PERSONA INSTRUCTION]
${persona.planningInstruction}

Output ONLY a JSON object with this structure:
{
  "thought": "your reasoning about what needs to be done next based on the history",
  "step": {
    "description": "human-readable description of this next step",
    "tool": "tool_name_or_null",
    "input": {"key": "value"}
  },
  "is_complete": false,
  "final_answer": "if is_complete is true, provide the final response to the user here",
  "requires_clarification": false,
  "clarification_question": null
}

Available tools: ${persona.allowedTools.joinToString(", ")}.

Rules:
1. If the intent is fully satisfied by the execution history, set "is_complete": true and provide the "final_answer".
2. If you need more information from the user to proceed, set "requires_clarification": true.
3. Otherwise, provide the SINGLE next logical step.
"""
        }
    }

    override val name = "PlannerAgent"
    private val activeJobsMutex = Mutex()
    private val activeJobs = mutableMapOf<String, Job>()

    override suspend fun canHandle(intent: String): Boolean = true // planner handles everything

    override fun execute(task: AgentTask): Flow<AgentEvent> = flow {
        val personaId = settingsRepository.getActivePersonaId().first()
        val persona = personaEngine.getPersona(personaId)
        
        emit(AgentEvent.StepStarted(task.id, AgentStep("plan-0", "Analyzing intent (${persona.name} mode)...")))

        val messages = mutableListOf<ChatMessage>()
        task.conversationContext.forEach { contextLine ->
            val role = if (contextLine.startsWith("assistant:")) MessageRole.ASSISTANT else MessageRole.USER
            val content = contextLine.substringAfter(": ").trim()
            if (content.isNotBlank()) {
                messages.add(ChatMessage(role, content))
            }
        }
        messages.add(ChatMessage(MessageRole.USER, "Intent: ${task.intent}"))
        
        if (task.executionHistory.isNotEmpty()) {
            val historyBlock = task.executionHistory.joinToString("\n") { "- $it" }
            messages.add(ChatMessage(MessageRole.USER, "Execution History so far:\n$historyBlock"))
        }

        val currentScreen = screenContextManager.latestContext.value
        if (currentScreen != null) {
            val screenRep = currentScreen.toLlmRepresentation()
            if (screenRep.isNotBlank()) {
                messages.add(ChatMessage(MessageRole.USER, "Current Screen Context (UI Elements):\n$screenRep"))
            }
        }

        val request = AiRequest(
            messages = messages,
            systemPrompt = buildSystemPrompt(persona),
            stream = false,
            taskType = TaskType.PLANNING,
            maxTokens = 1024,
            temperature = 0.2f  // low temp for deterministic planning
        )

        var planJson: String? = null
        aiRouter.chat(request).collect { response ->
            when (response) {
                is AiResponse.Complete -> planJson = response.fullText
                is AiResponse.FatalError -> {
                    emit(AgentEvent.TaskFailed(task, response.message))
                    return@collect
                }
                else -> {}
            }
        }

        val json = planJson ?: run {
            emit(AgentEvent.TaskFailed(task, "Planner returned no response"))
            return@flow
        }

        // FIX: Added missing try { } block — this was a compile error in the original
        try {
            val parsed = parseplan(json)

            if (parsed.thought != null) {
                SwaraLogger.d(TAG, "Planner thought: ${parsed.thought}")
                emit(AgentEvent.Reasoning(task.id, parsed.thought))
            }

            if (parsed.requiresClarification) {
                emit(AgentEvent.WaitingForUser(task.id, parsed.clarificationQuestion ?: "Can you clarify?"))
                return@flow
            }

            if (parsed.isComplete) {
                task.finalResult = parsed.finalAnswer ?: "Task completed."
                task.state = AgentState.DONE
                emit(AgentEvent.PlanCreated(task))
                return@flow
            }

            if (parsed.step != null) {
                val stepIdx = task.steps.size
                val agentStep = AgentStep(
                    id = "${task.id}-step-$stepIdx",
                    description = parsed.step.description,
                    toolName = parsed.step.toolName,
                    toolInput = parsed.step.input
                )
                task.steps.add(agentStep)
                emit(AgentEvent.PlanCreated(task))
            } else {
                emit(AgentEvent.TaskFailed(task, "Planner returned no step and is not complete"))
            }
        } catch (e: Exception) {
            SwaraLogger.w(TAG, "Plan parse failed: ${e.message}\nRaw: $json")
            emit(AgentEvent.TaskFailed(task, "Failed to parse planner output: ${e.message}"))
        }
    }

    override suspend fun cancel(taskId: String) {
        activeJobsMutex.withLock { activeJobs.remove(taskId) }?.cancelAndJoin()
    }

    data class ParsedPlan(
        val thought: String?,
        val step: ParsedStep?,
        val isComplete: Boolean,
        val finalAnswer: String?,
        val requiresClarification: Boolean,
        val clarificationQuestion: String?
    )

    data class ParsedStep(
        val description: String,
        val toolName: String?,
        val input: Map<String, String>
    )

    fun parseplan(json: String): ParsedPlan {
        // Extract JSON from potentially markdown-fenced response
        val raw = json.trim()
        val jsonStart = raw.indexOfFirst { it == '{' }
        val jsonEnd = raw.lastIndexOf('}')
        val jsonStr = if (jsonStart >= 0 && jsonEnd > jsonStart) {
            raw.substring(jsonStart, jsonEnd + 1)
        } else raw

        val obj = try {
            Json { ignoreUnknownKeys = true }.parseToJsonElement(jsonStr).jsonObject
        } catch (e: Exception) {
            SwaraLogger.e(TAG, "Failed to parse json: $jsonStr", e)
            JsonObject(emptyMap())
        }
        
        var step: ParsedStep? = null
        if (obj.containsKey("step") && obj["step"] !is kotlinx.serialization.json.JsonNull) {
            val stepObj = obj["step"]?.jsonObject
            val inputObj = stepObj?.get("input")?.jsonObject
            val inputMap = mutableMapOf<String, String>()
            inputObj?.keys?.forEach { k -> 
                inputMap[k] = inputObj[k]?.jsonPrimitive?.content ?: "" 
            }
            if (stepObj != null) {
                step = ParsedStep(
                    description = stepObj["description"]?.jsonPrimitive?.content ?: "",
                    toolName = stepObj["tool"]?.jsonPrimitive?.contentOrNull.takeIf { it?.isNotBlank() == true && it != "null" },
                    input = inputMap
                )
            }
        }

        return ParsedPlan(
            thought = obj["thought"]?.jsonPrimitive?.contentOrNull.takeIf { it?.isNotBlank() == true },
            step = step,
            isComplete = obj["is_complete"]?.jsonPrimitive?.booleanOrNull ?: false,
            finalAnswer = obj["final_answer"]?.jsonPrimitive?.contentOrNull.takeIf { it?.isNotBlank() == true && it != "null" },
            requiresClarification = obj["requires_clarification"]?.jsonPrimitive?.booleanOrNull ?: false,
            clarificationQuestion = obj["clarification_question"]?.jsonPrimitive?.contentOrNull.takeIf { it?.isNotBlank() == true && it != "null" }
        )
    }
}

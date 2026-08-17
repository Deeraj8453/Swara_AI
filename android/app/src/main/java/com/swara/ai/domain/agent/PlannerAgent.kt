package com.swara.ai.domain.agent

import android.util.Log
import com.swara.ai.domain.ai.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Phase 31 — Planner Agent.
 *
 * Decomposes a user intent into an ordered list of [AgentStep]s by prompting the
 * AI router with a structured planning prompt. The response is parsed as a JSON plan.
 *
 * Example plan for "Book a flight to Delhi and save the itinerary":
 * ```json
 * {
 *   "steps": [
 *     {"description": "Search for flights to Delhi", "tool": "flight_search", "input": {"destination": "Delhi"}},
 *     {"description": "Present flight options to user"},
 *     {"description": "Save itinerary to notes", "tool": "notes_create", "input": {"title": "Delhi Trip"}}
 *   ]
 * }
 * ```
 */
class PlannerAgent @Inject constructor(
    private val aiRouter: AiRouter
) : Agent {

    companion object {
        private const val TAG = "PlannerAgent"
        private const val PLANNING_SYSTEM_PROMPT = """
You are a task planner for an AI assistant. Given a user's intent, decompose it into clear, 
executable steps. Output ONLY a JSON object with this structure:
{
  "steps": [
    {
      "description": "human-readable step description",
      "tool": "tool_name_or_null",
      "input": {"key": "value"}
    }
  ],
  "requires_clarification": false,
  "clarification_question": null
}

Available tools: web_search, weather, calculator, notes_create, notes_read, 
alarm_set, calendar_event, contacts_search, app_launch, flashlight, camera_capture.

If the intent is simple (single step, no tool needed), output one step with tool=null.
If you need more information, set requires_clarification=true.
"""
    }

    override val name = "PlannerAgent"
    private val activeJobs = ConcurrentHashMap<String, Job>()

    override suspend fun canHandle(intent: String): Boolean = true // planner handles everything

    override fun execute(task: AgentTask): Flow<AgentEvent> = flow {
        emit(AgentEvent.StepStarted(task.id, AgentStep("plan-0", "Analyzing intent...")))

        val messages = mutableListOf<ChatMessage>()
        task.conversationContext.forEach { contextLine ->
            val role = if (contextLine.startsWith("assistant:")) MessageRole.ASSISTANT else MessageRole.USER
            val content = contextLine.substringAfter(": ").trim()
            if (content.isNotBlank()) {
                messages.add(ChatMessage(role, content))
            }
        }
        messages.add(ChatMessage(MessageRole.USER, task.intent))

        val request = AiRequest(
            messages = messages,
            systemPrompt = PLANNING_SYSTEM_PROMPT,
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

        try {
            val parsed = parseplan(json)
            if (parsed.requiresClarification) {
                emit(AgentEvent.WaitingForUser(task.id, parsed.clarificationQuestion ?: "Can you clarify?"))
                return@flow
            }

            parsed.steps.forEachIndexed { idx, step ->
                val agentStep = AgentStep(
                    id = "${task.id}-step-$idx",
                    description = step.description,
                    toolName = step.toolName,
                    toolInput = step.input
                )
                task.steps.add(agentStep)
            }

            emit(AgentEvent.PlanCreated(task))
        } catch (e: Exception) {
            Log.w(TAG, "Plan parse failed: ${e.message}\nRaw: $json")
            // Fallback: treat entire intent as single AI reasoning step
            task.steps.add(AgentStep(
                id = "${task.id}-step-0",
                description = task.intent,
                toolName = null
            ))
            emit(AgentEvent.PlanCreated(task))
        }
    }

    override suspend fun cancel(taskId: String) {
        activeJobs[taskId]?.cancelAndJoin()
        activeJobs.remove(taskId)
    }

    private data class ParsedPlan(
        val steps: List<ParsedStep>,
        val requiresClarification: Boolean,
        val clarificationQuestion: String?
    )

    private data class ParsedStep(
        val description: String,
        val toolName: String?,
        val input: Map<String, String>
    )

    private fun parseplan(json: String): ParsedPlan {
        // Extract JSON from potentially markdown-fenced response
        val raw = json.trim()
        val jsonStart = raw.indexOfFirst { it == '{' }
        val jsonEnd = raw.lastIndexOf('}')
        val jsonStr = if (jsonStart >= 0 && jsonEnd > jsonStart) {
            raw.substring(jsonStart, jsonEnd + 1)
        } else raw

        val obj = JSONObject(jsonStr)
        val steps = obj.getJSONArray("steps")
        val parsed = mutableListOf<ParsedStep>()
        for (i in 0 until steps.length()) {
            val step = steps.getJSONObject(i)
            val inputObj = step.optJSONObject("input") ?: JSONObject()
            val inputMap = mutableMapOf<String, String>()
            inputObj.keys().forEach { k -> inputMap[k] = inputObj.getString(k) }
            parsed.add(ParsedStep(
                description = step.getString("description"),
                toolName = step.optString("tool").takeIf { it.isNotBlank() && it != "null" },
                input = inputMap
            ))
        }
        return ParsedPlan(
            steps = parsed,
            requiresClarification = obj.optBoolean("requires_clarification", false),
            clarificationQuestion = obj.optString("clarification_question").takeIf { it.isNotBlank() && it != "null" }
        )
    }
}

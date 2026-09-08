package com.swara.ai.domain.agent

import com.google.gson.Gson
import com.swara.ai.domain.ai.AiRequest
import com.swara.ai.domain.ai.AiResponse
import com.swara.ai.domain.ai.AiRouter
import com.swara.ai.domain.ai.ChatMessage
import com.swara.ai.domain.ai.MessageRole
import com.swara.ai.domain.ai.TaskType
import com.swara.ai.domain.proactive.ProactiveContext
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.flow.firstOrNull

data class ProactiveDecision(
    val shouldNotify: Boolean,
    val suggestionTitle: String = "",
    val suggestionMessage: String = "",
    val intentAction: String = "",
    val reason: String = ""
)

class ProactiveAgent (
    private val aiRouter: AiRouter,
    private val memoryRepository: MemoryRepository,
    private val gson: Gson
) {
    companion object {
        private const val SYSTEM_PROMPT = """
            You are the Proactive Engine for Swara AI.
            Your job is to silently evaluate the user's current context and their past memories (habits/preferences).
            You must decide if you should send a proactive push notification to help the user.
            
            Rules:
            1. DO NOT SPAM. Only suggest something if it is highly relevant (e.g. low battery, imminent meeting with traffic, established daily routine).
            2. If no action is needed, output: {"shouldNotify": false, "reason": "Context is normal."}
            3. If an action is needed, output:
               {
                 "shouldNotify": true,
                 "suggestionTitle": "Short title",
                 "suggestionMessage": "Friendly suggestion text",
                 "intentAction": "BATTERY_SAVER | START_NAVIGATION | STUDY_MODE",
                 "reason": "Why you made this suggestion"
               }
            4. Respond ONLY with valid JSON.
        """
    }

    suspend fun evaluateContext(context: ProactiveContext): ProactiveDecision {
        // Fetch memories that might be relevant to routine
        val habitsList = memoryRepository.searchMemories("routine habit schedule daily").getOrNull() ?: emptyList()
        val habitText = if (habitsList.isNotEmpty()) {
            "User Habits/Preferences:\n" + habitsList.joinToString("\n") { "- ${it.content}" }
        } else {
            "No known habits."
        }

        val contextStr = """
            CURRENT CONTEXT:
            - Time: ${context.currentTime} (${context.dayOfWeek})
            - Battery: ${context.batteryLevel}% (Charging: ${context.isCharging})
            - Upcoming Events: ${if (context.upcomingEvents.isEmpty()) "None" else context.upcomingEvents.joinToString(", ")}
            
            $habitText
        """.trimIndent()

        val request = AiRequest(
            messages = listOf(ChatMessage(role = MessageRole.USER, content = contextStr)),
            systemPrompt = SYSTEM_PROMPT.trimIndent(),
            taskType = TaskType.ANALYSIS,
            temperature = 0.1f // low variance for logical decisions
        )

        // Using firstOrNull instead of flow processing to just grab the final text
        var fullResponseText = ""
        try {
            aiRouter.chat(request).collect { response ->
                if (response is AiResponse.Complete) {
                    fullResponseText = response.fullText
                } else if (response is AiResponse.ProviderError && !response.retryable) {
                    throw IllegalStateException("AI Provider Error")
                }
            }
        } catch (e: Exception) {
            return ProactiveDecision(false, reason = "Exception: ${e.message}")
        }

        return try {
            val cleanJson = fullResponseText.replace("```json", "").replace("```", "").trim()
            gson.fromJson(cleanJson, ProactiveDecision::class.java)
        } catch (e: Exception) {
            ProactiveDecision(false, reason = "Failed to parse JSON decision")
        }
    }
}

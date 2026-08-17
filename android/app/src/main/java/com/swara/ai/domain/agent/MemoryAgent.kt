package com.swara.ai.domain.agent

import android.util.Log
import com.swara.ai.data.local.MemoryType
import com.swara.ai.domain.ai.*
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 34 — Memory Agent.
 *
 * Runs asynchronously after conversations to extract and store long-term 
 * semantic memories (preferences, facts, events) using the [AiRouter].
 */
@Singleton
class MemoryAgent @Inject constructor(
    private val aiRouter: AiRouter,
    private val memoryRepository: MemoryRepository
) : Agent {

    companion object {
        private const val TAG = "MemoryAgent"
        private const val MEMORY_EXTRACTION_PROMPT = """
You are a memory extraction agent. Analyze the conversation history and extract any 
new, permanent facts about the user (preferences, personal details, long-term goals, important events).

Do NOT extract transient information (e.g., "user wants to set an alarm for 5pm today").

Output ONLY a JSON array of strings containing the facts. If no new facts are found, output an empty array [].
Example:
[
  "User prefers dark mode.",
  "User's daughter is named Emma.",
  "User is allergic to peanuts."
]
"""
    }

    override val name = "MemoryAgent"

    override suspend fun canHandle(intent: String): Boolean = false // Run passively, not via intent

    override fun execute(task: AgentTask): Flow<AgentEvent> = flow {
        // Not used as an active task agent in the orchestrator directly
    }

    override suspend fun cancel(taskId: String) {
        // No-op
    }

    /**
     * Run the memory extraction process in the background.
     */
    fun extractMemoriesAsync(conversationContext: List<String>) {
        if (conversationContext.isEmpty()) return

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val transcript = conversationContext.joinToString("\n")
                
                val request = AiRequest(
                    messages = listOf(ChatMessage(MessageRole.USER, transcript)),
                    systemPrompt = MEMORY_EXTRACTION_PROMPT,
                    stream = false,
                    taskType = TaskType.ANALYSIS,
                    maxTokens = 512,
                    temperature = 0.1f // low temperature for consistent extraction
                )

                var responseJson: String? = null
                aiRouter.chat(request).collect { response ->
                    if (response is AiResponse.Complete) {
                        responseJson = response.fullText
                    }
                }

                responseJson?.let { json ->
                    val raw = json.trim()
                    val start = raw.indexOf('[')
                    val end = raw.lastIndexOf(']')
                    
                    if (start >= 0 && end > start) {
                        val arrayStr = raw.substring(start, end + 1)
                        val array = JSONArray(arrayStr)
                        
                        for (i in 0 until array.length()) {
                            val fact = array.getString(i)
                            if (fact.isNotBlank()) {
                                Log.i(TAG, "Extracted memory: $fact")
                                memoryRepository.saveMemory(fact, MemoryType.PREFERENCE)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to extract memories: ${e.message}")
            }
        }
    }
}

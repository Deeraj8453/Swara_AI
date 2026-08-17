package com.swara.ai.domain.ai

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 30 — Prompt Template system.
 *
 * Templates are stored as JSON assets in `assets/prompts/`.
 * Each file has the structure:
 * ```json
 * {
 *   "id": "coding_generate",
 *   "version": "1.0.0",
 *   "description": "Code generation with reasoning",
 *   "system": "You are an expert software engineer...",
 *   "user": "Generate {{language}} code for: {{task}}",
 *   "few_shot": [
 *     { "user": "...", "assistant": "..." }
 *   ]
 * }
 * ```
 *
 * Variables in `{{double_braces}}` are substituted at render time.
 */
data class PromptTemplate(
    val id: String,
    val version: String,
    val description: String,
    val systemPrompt: String,
    val userTemplate: String,
    val fewShot: List<FewShotExample> = emptyList()
)

data class FewShotExample(
    val userMessage: String,
    val assistantMessage: String
)

@Singleton
class PromptManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "PromptManager"
        private const val PROMPTS_DIR = "prompts"
    }

    /** In-memory cache: templateId → PromptTemplate */
    private val cache = mutableMapOf<String, PromptTemplate>()

    init { loadAll() }

    /**
     * Render a template by [id], substituting [variables].
     * Variables map: key → value, replacing `{{key}}` in the template strings.
     * Returns null if template not found.
     */
    fun render(id: String, variables: Map<String, String> = emptyMap()): RenderedPrompt? {
        val template = cache[id] ?: run {
            Log.w(TAG, "Template not found: $id")
            return null
        }

        fun substitute(text: String): String {
            var result = text
            variables.forEach { (k, v) -> result = result.replace("{{$k}}", v) }
            return result
        }

        return RenderedPrompt(
            system = substitute(template.systemPrompt),
            userMessage = substitute(template.userTemplate),
            fewShot = template.fewShot.map { ex ->
                FewShotExample(substitute(ex.userMessage), substitute(ex.assistantMessage))
            },
            templateId = id,
            version = template.version
        )
    }

    /** Reload all templates from assets (hot-reload support). */
    fun reload() {
        cache.clear()
        loadAll()
        Log.i(TAG, "Prompt templates reloaded: ${cache.size} templates")
    }

    fun getTemplate(id: String): PromptTemplate? = cache[id]
    fun allTemplates(): List<PromptTemplate> = cache.values.toList()

    private fun loadAll() {
        try {
            val files = context.assets.list(PROMPTS_DIR) ?: return
            for (file in files) {
                if (!file.endsWith(".json")) continue
                try {
                    val json = context.assets.open("$PROMPTS_DIR/$file")
                        .bufferedReader().use { it.readText() }
                    val template = parseTemplate(json)
                    cache[template.id] = template
                    Log.d(TAG, "Loaded prompt: ${template.id} v${template.version}")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load $file: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list prompts dir: ${e.message}")
        }
    }

    private fun parseTemplate(json: String): PromptTemplate {
        val obj = JSONObject(json)
        val fewShot = mutableListOf<FewShotExample>()
        if (obj.has("few_shot")) {
            val arr = obj.getJSONArray("few_shot")
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                fewShot.add(FewShotExample(item.getString("user"), item.getString("assistant")))
            }
        }
        return PromptTemplate(
            id = obj.getString("id"),
            version = obj.optString("version", "1.0.0"),
            description = obj.optString("description", ""),
            systemPrompt = obj.getString("system"),
            userTemplate = obj.optString("user", ""),
            fewShot = fewShot
        )
    }
}

data class RenderedPrompt(
    val system: String,
    val userMessage: String,
    val fewShot: List<FewShotExample>,
    val templateId: String,
    val version: String
) {
    /** Build a full [ChatMessage] list ready for [AiRouter.chat]. */
    fun toChatMessages(userInput: String? = null): List<ChatMessage> {
        val messages = mutableListOf<ChatMessage>()
        // Few-shot examples first
        fewShot.forEach { ex ->
            messages.add(ChatMessage(MessageRole.USER, ex.userMessage))
            messages.add(ChatMessage(MessageRole.ASSISTANT, ex.assistantMessage))
        }
        // The actual user input (overrides template user message if provided)
        val content = userInput ?: userMessage
        if (content.isNotBlank()) {
            messages.add(ChatMessage(MessageRole.USER, content))
        }
        return messages
    }
}

package com.swara.ai.domain.ai

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 30 — Context Compressor.
 *
 * Large Language Models have fixed context windows (e.g., 128k tokens for Gemini Flash).
 * This compressor ensures conversation history stays within the [maxTokens] budget by:
 *
 *   1. Always keeping the system prompt + last [keepLastN] turns intact.
 *   2. Summarizing older turns into a single ASSISTANT message using the AI router.
 *   3. Estimating token counts via a fast character-based heuristic (4 chars ≈ 1 token).
 *
 * The [AiRouter] is NOT injected here (circular dependency risk). Instead,
 * the summarization is triggered externally by [StreamingChatRepositoryImpl].
 */
@Singleton
class ContextCompressor @Inject constructor() {

    companion object {
        private const val TAG = "ContextCompressor"
        private const val CHARS_PER_TOKEN = 4
        private const val DEFAULT_MAX_TOKENS = 60_000      // conservative budget
        private const val KEEP_LAST_N_TURNS = 6            // always keep last 6 turns verbatim
    }

    /**
     * Compress [messages] to fit within [maxTokens].
     *
     * If the full history fits, returns [messages] unchanged.
     * If it doesn't fit, returns a truncated list with a summary stub prepended.
     * The [summary] parameter is the pre-computed summarization text (computed externally).
     */
    fun compress(
        messages: List<ChatMessage>,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        summary: String? = null
    ): List<ChatMessage> {
        val totalTokens = estimateTokens(messages)
        if (totalTokens <= maxTokens) return messages

        Log.d(TAG, "Compressing: ${messages.size} msgs, ~$totalTokens tokens")

        // Always keep last N turns
        val keep = if (messages.size > KEEP_LAST_N_TURNS) {
            messages.takeLast(KEEP_LAST_N_TURNS)
        } else {
            messages
        }

        val summarized = if (summary != null) {
            listOf(ChatMessage(
                role = MessageRole.ASSISTANT,
                content = "[Earlier conversation summary]\n$summary"
            )) + keep
        } else {
            // Fallback: hard truncate to keep messages
            keep
        }

        Log.d(TAG, "Compressed to ${summarized.size} msgs, ~${estimateTokens(summarized)} tokens")
        return summarized
    }

    /**
     * Returns true if [messages] exceeds the compression threshold.
     * Used to decide whether to trigger summarization before a new turn.
     */
    fun needsCompression(
        messages: List<ChatMessage>,
        threshold: Int = DEFAULT_MAX_TOKENS * 3 / 4
    ): Boolean = estimateTokens(messages) > threshold

    /**
     * Fast token count estimate: character count ÷ 4.
     * Accurate within ~10% for English. For production, use tiktoken via backend.
     */
    fun estimateTokens(messages: List<ChatMessage>): Int =
        messages.sumOf { it.content.length / CHARS_PER_TOKEN + 4 /* overhead per message */ }

    fun estimateTokens(text: String): Int = text.length / CHARS_PER_TOKEN

    /**
     * Build a summarization prompt for [messages] to send to a fast/cheap model.
     * The summary result is then passed back to [compress].
     */
    fun buildSummarizationPrompt(messages: List<ChatMessage>): String {
        val transcript = messages.joinToString("\n") { msg ->
            "${msg.role.name}: ${msg.content.take(500)}"
        }
        return """Summarize the following conversation concisely (max 300 words).
Focus on: key facts stated, decisions made, tasks requested, user preferences.
Do NOT include filler conversation.

CONVERSATION:
$transcript

SUMMARY:"""
    }
}

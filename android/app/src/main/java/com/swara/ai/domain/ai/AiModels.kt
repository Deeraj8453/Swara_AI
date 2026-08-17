package com.swara.ai.domain.ai

import android.graphics.Bitmap

/**
 * Phase 30 — Domain models for AI request/response.
 *
 * These are provider-agnostic. Each client adapter translates to the
 * provider's specific wire format before sending.
 */

// ─────────────────────────────────────────────────────────────────────────────
// Message types
// ─────────────────────────────────────────────────────────────────────────────

enum class MessageRole { SYSTEM, USER, ASSISTANT, TOOL }

data class ChatMessage(
    val role: MessageRole,
    val content: String,
    val imageData: Bitmap? = null,       // multimodal: attach image to user turn
    val toolCallId: String? = null,      // for TOOL role responses
    val toolName: String? = null
)

// ─────────────────────────────────────────────────────────────────────────────
// Request
// ─────────────────────────────────────────────────────────────────────────────

data class AiRequest(
    val messages: List<ChatMessage>,
    val systemPrompt: String? = null,
    val provider: AiProvider? = null,   // null = let router decide
    val model: String? = null,          // null = use provider default
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val stream: Boolean = true,
    val tools: List<ToolDefinition> = emptyList(),
    val requiresVision: Boolean = false,
    val taskType: TaskType = TaskType.GENERAL,
    val userId: String? = null,         // for telemetry + per-user cost tracking
    val conversationId: String? = null
)

enum class TaskType {
    GENERAL,       // everyday conversation
    CODING,        // code generation / review
    VISION,        // image understanding
    MATH,          // mathematical reasoning
    CREATIVE,      // writing / storytelling
    ANALYSIS,      // data / document analysis
    PLANNING,      // multi-step task planning
    EMBEDDING      // vector embedding generation
}

data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, Any>    // JSON Schema compatible
)

// ─────────────────────────────────────────────────────────────────────────────
// Response (sealed — emitted as Flow items for streaming)
// ─────────────────────────────────────────────────────────────────────────────

sealed class AiResponse {
    /** A single streamed token (partial text) */
    data class Token(val text: String) : AiResponse()

    /** Complete response — emitted after stream ends or for non-streaming providers */
    data class Complete(
        val fullText: String,
        val provider: AiProvider,
        val model: String,
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val latencyMs: Long = 0
    ) : AiResponse()

    /** Provider wants to call a tool */
    data class FunctionCall(
        val id: String,
        val name: String,
        val arguments: Map<String, String>
    ) : AiResponse()

    /** Recoverable error — router will try next provider */
    data class ProviderError(
        val provider: AiProvider,
        val message: String,
        val retryable: Boolean = true
    ) : AiResponse()

    /** Non-recoverable error — all providers failed */
    data class FatalError(val message: String) : AiResponse()
}

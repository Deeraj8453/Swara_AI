package com.swara.ai.presentation.chat

/**
 * ChatMessage.kt
 *
 * Shared domain model for a single message in the conversation.
 */
data class ChatMessage(
    val id: String,
    val role: String,           // "user" | "assistant"
    val content: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val agentSteps: List<String> = emptyList()
)

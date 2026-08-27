package com.swara.ai.domain.repository

/**
 * ConversationRepository.kt
 *
 * Domain contract for loading and managing conversation history.
 * Abstracts over remote backend (and future local Room cache).
 */

data class ConversationSummary(
    val id: String,
    val title: String?,
    val messageCount: Int,
    /** Epoch millis. Null if never updated after creation. */
    val updatedAtMs: Long?
)

data class MessageRecord(
    val id: String,
    val role: String,        // "user" | "assistant"
    val content: String,
    /** Epoch millis. */
    val createdAtMs: Long
)

interface ConversationRepository {
    /** List all conversations for the current user. */
    suspend fun listConversations(page: Int = 1, pageSize: Int = 20): Result<List<ConversationSummary>>

    /** Load messages for a specific conversation (newest-first cursor pagination). */
    suspend fun getMessages(
        conversationId: String,
        limit: Int = 50,
        beforeId: String? = null
    ): Result<List<MessageRecord>>

    /** Create a new conversation explicitly. */
    suspend fun createConversation(title: String = "New Conversation"): Result<ConversationSummary>

    /** Delete a conversation and all its messages. */
    suspend fun deleteConversation(conversationId: String): Result<Unit>
}

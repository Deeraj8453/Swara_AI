package com.swara.ai.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * StreamingChatRepository.kt
 */
interface StreamingChatRepository {
    /** Open the persistent WebSocket connection. */
    fun connect()

    /** Close the connection gracefully. */
    fun disconnect()

    /**
     * Send a user message and receive AI response chunks as a [Flow].
     *
     * Emits [StreamChunk.Action] for structured side-effects (e.g., created reminders),
     * [StreamChunk.Token] for text chunks, and [StreamChunk.Done] when the turn completes.
     */
    fun streamMessage(
        text: String,
        preferredLanguage: String = "en-US",
        autoDetect: Boolean = true,
        includePersonalContext: Boolean = true
    ): Flow<StreamChunk>

    /** True when the WebSocket is connected and ready. */
    val isConnected: Flow<Boolean>
}

sealed class StreamChunk {
    data class Token(val text: String) : StreamChunk()
    data class Action(val intent: String, val actionJson: String) : StreamChunk()
    object Done : StreamChunk()
    data class Error(val message: String) : StreamChunk()
}

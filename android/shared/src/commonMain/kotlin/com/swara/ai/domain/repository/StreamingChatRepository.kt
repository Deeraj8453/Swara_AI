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
     * Send a user message and receive AI response tokens as a [Flow].
     *
     * The flow emits [StreamChunk.Token] for each text fragment, followed by
     * exactly one [StreamChunk.Done] when the AI turn is complete.
     *
     * The flow does NOT complete on error — it emits [StreamChunk.Error] and
     * continues (the WebSocket reconnects automatically).
     *
     * @param includePersonalContext Whether to include personal memories and context in the response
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
    object Done : StreamChunk()
    data class Error(val message: String) : StreamChunk()
}

package com.swara.ai.presentation.chat

/**
 * ConversationState.kt
 *
 * All possible states of the Swara AI conversation lifecycle.
 * Shared across Android and iOS.
 */
enum class ConversationState {
    /** Idle — waiting for user input. */
    IDLE,

    /** Microphone is open, VAD is running. */
    LISTENING,

    /** Speech captured, awaiting server-side transcription (future). */
    TRANSCRIBING,

    /** Request sent to AI; waiting for first token. */
    THINKING,

    /** AI response is streaming in (tokens arriving). */
    STREAMING,

    /** TTS is playing back the AI response. */
    SPEAKING,

    /** User interrupted; barge-in or stop was triggered. */
    INTERRUPTED,

    /** AI turn fully complete, TTS done. */
    COMPLETED,

    /** An error occurred. */
    ERROR,

    /** Device is offline — no network. */
    OFFLINE,

    /** WebSocket disconnected; actively trying to reconnect. */
    RECONNECTING
}

/**
 * ConnectionState.kt
 *
 * WebSocket / backend connection lifecycle states.
 * Exposed from ChatPresenter so the UI can display connectivity indicators.
 */
enum class ConnectionState {
    /** No connection attempt has been made, or explicitly disconnected. */
    DISCONNECTED,

    /** Currently establishing a connection. */
    CONNECTING,

    /** Connected and ready to send/receive. */
    CONNECTED,

    /** Was connected; lost connection; actively retrying. */
    RECONNECTING,

    /** Maximum retries exhausted or unrecoverable error. */
    FAILED
}

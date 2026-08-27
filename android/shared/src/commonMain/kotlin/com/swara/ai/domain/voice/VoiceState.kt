package com.swara.ai.domain.voice

/**
 * Formal state machine for Voice interaction.
 */
enum class VoiceState {
    IDLE,
    REQUESTING_PERMISSION,
    LISTENING,
    PROCESSING,
    SENDING,
    AI_STREAMING,
    SPEAKING,
    STOPPING,
    ERROR,
    CANCELLED
}

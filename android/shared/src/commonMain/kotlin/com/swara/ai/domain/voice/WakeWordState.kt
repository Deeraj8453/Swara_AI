package com.swara.ai.domain.voice

/**
 * Represents the state of the passive Wake Word detection engine.
 * Distinct from [VoiceState] which represents active conversation.
 */
enum class WakeWordState {
    /** Hands-free mode is disabled or completely stopped. */
    DISABLED,

    /** Starting up resources (e.g. loading TFLite model, spinning up AudioRecord). */
    STARTING,

    /** Actively listening for "Hey Swara" in the background. */
    LISTENING_FOR_WAKE_WORD,

    /** Wake word was just detected! (Transient state) */
    WAKE_WORD_DETECTED,

    /** Temporarily paused (e.g., when STT is active, or Swara is speaking). */
    PAUSED,

    /** Suppressing detection immediately after a trigger to prevent double-fires. */
    COOLDOWN,

    /** Shutting down the engine. */
    STOPPING,

    /** An error occurred (e.g., mic access denied, model failed to load). */
    ERROR
}

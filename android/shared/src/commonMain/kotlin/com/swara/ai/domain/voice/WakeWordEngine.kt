package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * WakeWordEngine.kt
 *
 * Interface defining the cross-platform capabilities of the Wake Word detection system.
 * The implementation (e.g., AndroidWakeWordEngine) will interact with platform-specific
 * audio components and background services.
 */
interface WakeWordEngine {
    
    /** The current state of the wake word engine. */
    val state: StateFlow<WakeWordState>

    /**
     * Start the wake word engine. This generally assumes Hands-Free mode is enabled.
     * On Android, this might start a Foreground Service.
     */
    fun start()

    /**
     * Completely stop the wake word engine and release all passive listening resources.
     */
    fun stop()

    /**
     * Temporarily pause listening (e.g., when the assistant is speaking or STT is active).
     * This releases the microphone without tearing down the background service.
     */
    fun pause()

    /**
     * Resume listening after a pause.
     */
    fun resume()
}

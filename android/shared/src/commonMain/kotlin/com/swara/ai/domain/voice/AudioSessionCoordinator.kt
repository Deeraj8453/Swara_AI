package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * AudioSessionCoordinator.kt
 *
 * Coordinates microphone access between active conversation (VoiceEngine)
 * and passive listening (WakeWordEngine) to prevent simultaneous access errors.
 */
interface AudioSessionCoordinator {
    
    /** Request to take ownership of the microphone. Returns true if successful. */
    fun requestMicrophone(requester: Any): Boolean

    /** Release microphone ownership. */
    fun releaseMicrophone(requester: Any)
    
    /** Returns true if the given requester owns the microphone. */
    fun ownsMicrophone(requester: Any): Boolean
}

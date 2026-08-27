package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * VoiceEnrollmentEngine.kt
 *
 * Interface for managing the voice enrollment flow.
 * Handles session management, sample collection, and enrollment completion.
 * Separates enrollment logic from the verification engine for clean separation of concerns.
 */
interface VoiceEnrollmentEngine {

    /** Current enrollment state for UI observation. */
    val enrollmentState: StateFlow<EnrollmentState>

    /**
     * Start a new enrollment session.
     * 
     * @param provider The verification provider to use (e.g., "android_default")
     * @return Session ID for subsequent sample submissions
     */
    suspend fun startEnrollment(provider: String): String

    /**
     * Submit a voice sample for the active enrollment session.
     * 
     * @param sessionId The active enrollment session ID
     * @param audioData Raw 16kHz 16-bit PCM mono audio bytes
     * @return SampleResult indicating acceptance and quality
     */
    suspend fun submitSample(sessionId: String, audioData: ByteArray): SampleResult

    /**
     * Complete enrollment and generate the speaker embedding.
     * 
     * @param sessionId The enrollment session ID
     * @return EnrollmentResult with the generated embedding and status
     */
    suspend fun completeEnrollment(sessionId: String): EnrollmentResult

    /**
     * Cancel the active enrollment session.
     * 
     * @param sessionId The enrollment session ID
     */
    suspend fun cancelEnrollment(sessionId: String)

    /** Check if there's an active enrollment session. */
    fun hasActiveSession(): Boolean

    /** Get the current session ID if active. */
    fun getActiveSessionId(): String?

    /** Release resources. */
    fun destroy()
}
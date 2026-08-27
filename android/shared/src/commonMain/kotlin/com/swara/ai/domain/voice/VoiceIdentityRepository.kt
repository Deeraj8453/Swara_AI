package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.Flow

/**
 * VoiceIdentityRepository.kt
 *
 * Repository interface for voice identity data persistence and remote sync.
 * Provides abstraction over local storage and backend API.
 */
interface VoiceIdentityRepository {

    /** Current voice identity status as a Flow for reactive UI. */
    val voiceIdentityStatus: Flow<VoiceIdentityStatus>

    /** Current verification state as a Flow for reactive UI. */
    val verificationState: Flow<VerificationState>

    /** Current enrollment state as a Flow for reactive UI. */
    val enrollmentState: Flow<EnrollmentState>

    /**
     * Fetch voice identity status from backend.
     * Updates local cache and emits new status.
     */
    suspend fun fetchVoiceIdentityStatus(): VoiceIdentityStatus

    /**
     * Start voice enrollment on backend.
     * 
     * @param provider The provider to use for enrollment
     * @return Session ID from backend
     */
    suspend fun startEnrollment(provider: String): String

    /**
     * Submit enrollment sample to backend.
     * 
     * @param sessionId Backend enrollment session ID
     * @param audioBase64 Base64-encoded audio sample
     * @return Sample result from backend
     */
    suspend fun submitEnrollmentSample(sessionId: String, audioBase64: String): SampleResult

    /**
     * Complete enrollment on backend.
     * 
     * @param sessionId Backend enrollment session ID
     * @return Enrollment result with updated status
     */
    suspend fun completeEnrollment(sessionId: String): EnrollmentResult

    /**
     * Cancel enrollment on backend.
     * 
     * @param sessionId Backend enrollment session ID
     */
    suspend fun cancelEnrollment(sessionId: String)

    /**
     * Verify speaker against enrolled profile on backend.
     * 
     * @param audioBase64 Base64-encoded audio for verification
     * @return Verification result
     */
    suspend fun verifySpeaker(audioBase64: String): VerificationResult

    /**
     * Delete voice identity on backend and locally.
     */
    suspend fun deleteVoiceIdentity(): Boolean

    /**
     * Re-enroll voice identity (delete existing, start fresh).
     * 
     * @param provider The provider to use
     * @return New session ID
     */
    suspend fun reEnroll(provider: String): String

    /**
     * Get the stored encrypted embedding for local verification.
     * Returns null if not enrolled or embedding not cached locally.
     */
    suspend fun getLocalEmbedding(): ByteArray?

    /**
     * Store encrypted embedding locally for offline verification.
     * 
     * @param embedding The encrypted embedding bytes
     */
    suspend fun storeLocalEmbedding(embedding: ByteArray)

    /**
     * Clear local embedding cache.
     */
    suspend fun clearLocalEmbedding()
}
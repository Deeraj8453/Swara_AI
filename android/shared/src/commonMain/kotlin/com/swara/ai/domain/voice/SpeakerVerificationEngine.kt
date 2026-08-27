package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * SpeakerVerificationEngine.kt
 *
 * Interface for speaker verification (voice biometrics).
 * Separates speaker identity verification from speech recognition (STT).
 * 
 * Implementations can use on-device models (ECAPA-TDNN, x-vector) or cloud APIs.
 * All implementations must be swappable without changing call sites.
 */
interface SpeakerVerificationEngine {

    /** Current verification state for UI observation. */
    val verificationState: StateFlow<VerificationState>

    /**
     * Verify a speaker against an enrolled voice profile.
     * 
     * @param audioData Raw 16kHz 16-bit PCM mono audio bytes
     * @param enrolledEmbedding The enrolled speaker embedding (encrypted/serialized)
     * @return VerificationResult with state, confidence, and step-up requirement
     */
    suspend fun verify(
        audioData: ByteArray,
        enrolledEmbedding: ByteArray
    ): VerificationResult

    /**
     * Generate a speaker embedding from enrollment samples.
     * 
     * @param samples List of raw 16kHz 16-bit PCM mono audio byte arrays
     * @return Serialized speaker embedding (to be stored encrypted)
     */
    suspend fun generateEmbedding(samples: List<ByteArray>): ByteArray

    /**
     * Validate audio quality for enrollment or verification.
     * 
     * @param audioData Raw audio bytes
     * @return AudioQualityMetrics with validation result
     */
    fun validateAudioQuality(audioData: ByteArray): AudioQualityMetrics

    /** Cancel any ongoing verification or embedding generation. */
    fun cancel()

    /** Release resources. */
    fun destroy()
}
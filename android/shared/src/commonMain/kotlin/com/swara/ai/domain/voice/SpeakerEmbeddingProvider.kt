package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * SpeakerEmbeddingProvider.kt
 *
 * Common interface for speaker embedding extraction and comparison.
 * Platform-independent - shared between Android and iOS.
 *
 * Implementations can use on-device models (ECAPA-TDNN, x-vector, etc.) or cloud APIs.
 * All implementations must be swappable without changing call sites.
 */
interface SpeakerEmbeddingProvider {

    /** Current provider state for UI observation. */
    val providerState: StateFlow<EmbeddingProviderState>

    /**
     * Generate a speaker embedding from enrollment/verification audio samples.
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

    /**
     * Compare two embeddings using cosine similarity.
     *
     * @param emb1 First embedding
     * @param emb2 Second embedding
     * @return Cosine similarity score (0.0 - 1.0)
     */
    fun compareEmbeddings(emb1: ByteArray, emb2: ByteArray): Float

    /**
     * Encrypt embedding for secure storage.
     *
     * @param embedding Raw embedding bytes
     * @param userId User identifier for key derivation
     * @return Encrypted embedding bytes
     */
    suspend fun encryptEmbedding(embedding: ByteArray, userId: String): ByteArray

    /**
     * Decrypt embedding from storage.
     *
     * @param encryptedData Encrypted embedding bytes
     * @param userId User identifier for key derivation
     * @return Decrypted embedding bytes
     */
    suspend fun decryptEmbedding(encryptedData: ByteArray, userId: String): ByteArray

    /** Cancel any ongoing processing. */
    fun cancel()

    /** Release resources. */
    fun destroy()

    /** Get the expected embedding dimension for this provider. */
    val embeddingDimension: Int

    /** Get the model version. */
    val modelVersion: String
}

// ─── Provider State ────────────────────────────────────────────────────────────

sealed interface EmbeddingProviderState {
    /** Provider ready for inference */
    data class Ready(val modelVersion: String, val embeddingDimension: Int) : EmbeddingProviderState

    /** Provider loading model */
    object Loading : EmbeddingProviderState

    /** Provider error */
    data class Error(val message: String) : EmbeddingProviderState

    /** Provider not available (model missing, unsupported platform, etc.) */
    data class Unavailable(val reason: String) : EmbeddingProviderState
}

// ─── Audio Quality Metrics ─────────────────────────────────────────────────────

data class AudioQualityMetrics(
    val durationMs: Long,
    val rms: Float,
    val snr: Float? = null,           // Signal-to-noise ratio if available
    val isClipping: Boolean = false,
    val isValid: Boolean,
    val errorMessage: String? = null,
    val warnings: List<String> = emptyList()
) {
    companion object {
        fun valid(
            durationMs: Long,
            rms: Float,
            snr: Float? = null,
            isClipping: Boolean = false
        ): AudioQualityMetrics = AudioQualityMetrics(
            durationMs = durationMs,
            rms = rms,
            snr = snr,
            isClipping = isClipping,
            isValid = true
        )

        fun invalid(errorMessage: String): AudioQualityMetrics = AudioQualityMetrics(
            durationMs = 0,
            rms = 0f,
            isValid = false,
            errorMessage = errorMessage
        )
    }
}

// ─── Verification Thresholds Configuration ─────────────────────────────────────

/**
 * Configuration for verification thresholds.
 * Supports different security levels: STRICT, BALANCED, CONVENIENT.
 */
enum class VerificationSecurityLevel {
    /** High security - requires strong match, low false accept rate */
    STRICT,
    /** Balanced security - good trade-off between security and usability */
    BALANCED,
    /** Lower security - more permissive, higher false accept rate */
    CONVENIENT
}

data class VerificationThresholds(
    val highConfidenceThreshold: Float,   // >= this = VerifiedOwner (no step-up for SENSITIVE)
    val lowConfidenceThreshold: Float,    // >= this = LowConfidence (step-up for PERSONAL/SENSITIVE)
    // Below lowConfidenceThreshold = UnknownSpeaker
    val securityLevel: VerificationSecurityLevel
) {
    companion object {
        /** Strict thresholds - recommended for high-security environments */
        val STRICT = VerificationThresholds(
            highConfidenceThreshold = 0.80f,
            lowConfidenceThreshold = 0.60f,
            securityLevel = VerificationSecurityLevel.STRICT
        )

        /** Balanced thresholds - default for most users */
        val BALANCED = VerificationThresholds(
            highConfidenceThreshold = 0.75f,
            lowConfidenceThreshold = 0.50f,
            securityLevel = VerificationSecurityLevel.BALANCED
        )

        /** Convenient thresholds - more permissive, easier verification */
        val CONVENIENT = VerificationThresholds(
            highConfidenceThreshold = 0.70f,
            lowConfidenceThreshold = 0.40f,
            securityLevel = VerificationSecurityLevel.CONVENIENT
        )

        /** Get thresholds for a security level */
        fun forLevel(level: VerificationSecurityLevel): VerificationThresholds = when (level) {
            VerificationSecurityLevel.STRICT -> STRICT
            VerificationSecurityLevel.BALANCED -> BALANCED
            VerificationSecurityLevel.CONVENIENT -> CONVENIENT
        }
    }
}

// ─── Verification Configuration ────────────────────────────────────────────────

/**
 * Complete verification configuration including thresholds and session settings.
 */
data class VerificationConfig(
    val thresholds: VerificationThresholds,
    val verifiedSessionTtlMs: Long = 30 * 60 * 1000,      // 30 minutes
    val lowConfidenceSessionTtlMs: Long = 5 * 60 * 1000,   // 5 minutes
    val unknownSpeakerSessionTtlMs: Long = 2 * 60 * 1000,  // 2 minutes
    val stepUpSessionTtlMs: Long = 5 * 60 * 1000,          // 5 minutes
    val enrollmentMinSamples: Int = 3,
    val enrollmentMaxSamples: Int = 5,
    val enrollmentMinDurationMs: Long = 2000,              // 2 seconds
    val enrollmentMaxDurationMs: Long = 10000,             // 10 seconds
    val minAudioRms: Float = 100f,
    val maxAudioRms: Float = 30000f,
    val requireAntiSpoofingForSensitive: Boolean = true,
    val requireStepUpForCritical: Boolean = true
) {
    companion object {
        /** Default balanced configuration */
        val DEFAULT = VerificationConfig(
            thresholds = VerificationThresholds.BALANCED
        )
    }
}
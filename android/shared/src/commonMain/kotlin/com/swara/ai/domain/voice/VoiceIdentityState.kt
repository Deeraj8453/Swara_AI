package com.swara.ai.domain.voice

/**
 * VoiceIdentityState.kt
 *
 * Sealed classes representing the state of voice identity enrollment and verification.
 * Platform-independent - shared between Android and iOS.
 */

// ─── Voice Identity Profile Status ───────────────────────────────────────────

sealed interface VoiceIdentityStatus {
    data class NotEnrolled(val reason: String? = null) : VoiceIdentityStatus
    object Enrolling : VoiceIdentityStatus
    data class Enrolled(
        val provider: String,
        val modelVersion: String,
        val enrollmentVersion: Int,
        val qualityScore: Float?,
        val sampleCount: Int,
        val lastVerifiedAt: Long?
    ) : VoiceIdentityStatus
    object Disabled : VoiceIdentityStatus
    data class Error(val message: String) : VoiceIdentityStatus
}

// ─── Speaker Verification State ──────────────────────────────────────────────

sealed interface VerificationState {
    data class Verified(val confidence: Float) : VerificationState
    data class LowConfidence(val confidence: Float, val requiresStepUp: Boolean) : VerificationState
    data class Unverified(val reason: String) : VerificationState
    data class UnknownSpeaker(val confidence: Float) : VerificationState
    data class EnrollmentRequired(val message: String) : VerificationState
    data class Error(val message: String) : VerificationState
}

// ─── Enrollment State ────────────────────────────────────────────────────────

sealed interface EnrollmentState {
    data class InProgress(
        val sessionId: String,
        val samplesCollected: Int,
        val samplesRequired: Int,
        val currentSampleQuality: Float?
    ) : EnrollmentState
    data class SampleAccepted(
        val sampleIndex: Int,
        val qualityScore: Float,
        val samplesRemaining: Int
    ) : EnrollmentState
    data class Completed(val voiceIdentityStatus: VoiceIdentityStatus.Enrolled) : EnrollmentState
    data class Failed(val message: String) : EnrollmentState
    data class Cancelled(val message: String) : EnrollmentState
}

// ─── Verification Result ─────────────────────────────────────────────────────

data class VerificationResult(
    val state: VerificationState,
    val confidence: Float,
    val requiresStepUp: Boolean,
    val message: String
)

// ─── Enrollment Result ───────────────────────────────────────────────────────

data class EnrollmentResult(
    val success: Boolean,
    val voiceIdentityStatus: VoiceIdentityStatus?,
    val message: String
)

// ─── Sample Result ───────────────────────────────────────────────────────────

data class SampleResult(
    val accepted: Boolean,
    val sampleIndex: Int,
    val qualityScore: Float?,
    val message: String
)

// ─── Audio Quality Metrics ───────────────────────────────────────────────────

data class AudioQualityMetrics(
    val durationMs: Long,
    val rms: Float,
    val isValid: Boolean,
    val errorMessage: String?
)
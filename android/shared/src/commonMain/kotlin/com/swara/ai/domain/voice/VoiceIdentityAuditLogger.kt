package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * VoiceIdentityAuditLogger.kt
 *
 * Audit event logging for voice identity operations.
 * Records security-relevant events without logging sensitive biometric data.
 *
 * Events recorded:
 * - Enrollment lifecycle (started, completed, cancelled, deleted)
 * - Verification attempts (success, low confidence, failed)
 * - Step-up authentication (required, success, failed)
 * - Session lifecycle (started, extended, expired, invalidated)
 * - Anti-spoofing results
 * - Configuration changes
 *
 * NEVER logs:
 * - Raw audio data
 * - Biometric embeddings
 * - Private speech content
 * - PII beyond user ID
 */
interface VoiceIdentityAuditLogger {

    /** Log an enrollment event. */
    suspend fun logEnrollmentEvent(event: EnrollmentAuditEvent)

    /** Log a verification event. */
    suspend fun logVerificationEvent(event: VerificationAuditEvent)

    /** Log a step-up authentication event. */
    suspend fun logStepUpAuthEvent(event: StepUpAuthAuditEvent)

    /** Log a session event. */
    suspend fun logSessionEvent(event: SessionAuditEvent)

    /** Log an anti-spoofing event. */
    suspend fun logAntiSpoofingEvent(event: AntiSpoofingAuditEvent)

    /** Log a configuration change. */
    suspend fun logConfigChangeEvent(event: ConfigChangeAuditEvent)

    /** Get recent audit events for review. */
    suspend fun getRecentEvents(limit: Int): List<AuditEvent>
}

// ─── Audit Event Base ─────────────────────────────────────────────────────────

interface AuditEvent {
    val timestamp: Long
    val userId: String
    val deviceId: String
    val eventTypeString: String
}

@Serializable
data class EnrollmentAuditEvent(
    override val timestamp: Long = System.currentTimeMillis(),
    override val userId: String,
    override val deviceId: String,
    val eventType: EnrollmentEventType,
    val provider: String,
    val sampleCount: Int? = null,
    val qualityScore: Float? = null,
    val modelVersion: String,
    val enrollmentVersion: Int? = null,
    val success: Boolean,
    val errorMessage: String? = null,
    override val eventTypeString: String = eventType.name
) : AuditEvent

enum class EnrollmentEventType {
    STARTED,
    SAMPLE_SUBMITTED,
    SAMPLE_REJECTED,
    COMPLETED,
    CANCELLED,
    DELETED,
    RE_ENROLLMENT_STARTED
}

@Serializable
data class VerificationAuditEvent(
    override val timestamp: Long = System.currentTimeMillis(),
    override val userId: String,
    override val deviceId: String,
    val eventType: VerificationEventType,
    val confidence: Float,
    val state: String,  // VERIFIED, LOW_CONFIDENCE, UNKNOWN_SPEAKER, ERROR
    val requiresStepUp: Boolean,
    val modelVersion: String,
    val audioDurationMs: Long,
    val audioQualityScore: Float? = null,
    val success: Boolean,
    val errorMessage: String? = null,
    override val eventTypeString: String = eventType.name
) : AuditEvent

enum class VerificationEventType {
    ATTEMPT,
    SUCCESS,
    LOW_CONFIDENCE,
    UNKNOWN_SPEAKER,
    FAILED,
    ENROLLMENT_REQUIRED
}

@Serializable
data class StepUpAuthAuditEvent(
    override val timestamp: Long = System.currentTimeMillis(),
    override val userId: String,
    override val deviceId: String,
    val eventType: StepUpAuthEventType,
    val action: String,
    val sessionId: String,
    val authMethod: String?, // BIOMETRIC, PIN, PATTERN, etc.
    val success: Boolean,
    val errorMessage: String? = null,
    override val eventTypeString: String = eventType.name
) : AuditEvent

enum class StepUpAuthEventType {
    REQUIRED,
    STARTED,
    SUCCESS,
    FAILED,
    CANCELLED,
    TIMEOUT
}

@Serializable
data class SessionAuditEvent(
    override val timestamp: Long = System.currentTimeMillis(),
    override val userId: String,
    override val deviceId: String,
    val eventType: SessionEventType,
    val source: String, // VerificationSource name
    val sessionDurationMs: Long? = null,
    val remainingTimeMs: Long? = null,
    val reason: String? = null,
    override val eventTypeString: String = eventType.name
) : AuditEvent

enum class SessionEventType {
    STARTED,
    EXTENDED,
    EXPIRED,
    INVALIDATED,
    REVERIFICATION_REQUIRED
}

@Serializable
data class AntiSpoofingAuditEvent(
    override val timestamp: Long = System.currentTimeMillis(),
    override val userId: String,
    override val deviceId: String,
    val eventType: AntiSpoofingEventType,
    val state: String, // PASSED, SUSPICIOUS, UNAVAILABLE, ERROR
    val confidence: Float,
    val reasons: List<String> = emptyList(),
    val checks: List<String> = emptyList(),
    val success: Boolean,
    val errorMessage: String? = null,
    override val eventTypeString: String = eventType.name
) : AuditEvent

enum class AntiSpoofingEventType {
    ANALYZED,
    PASSED,
    SUSPICIOUS,
    UNAVAILABLE,
    ERROR
}

@Serializable
data class ConfigChangeAuditEvent(
    override val timestamp: Long = System.currentTimeMillis(),
    override val userId: String,
    override val deviceId: String,
    val setting: String,
    val oldValue: String?,
    val newValue: String?,
    val success: Boolean,
    override val eventTypeString: String = "CONFIG_CHANGE"
) : AuditEvent

// ─── Android Implementation ───────────────────────────────────────────────────

/**
 * Android implementation using Room database for persistent audit log.
 * Events are stored locally and can be synced to backend if needed.
 */
expect class AndroidVoiceIdentityAuditLogger(
    context: android.content.Context
) : VoiceIdentityAuditLogger
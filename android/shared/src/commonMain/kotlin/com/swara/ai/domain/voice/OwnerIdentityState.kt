package com.swara.ai.domain.voice

import kotlinx.coroutines.flow.StateFlow

/**
 * OwnerIdentityState.kt
 *
 * Unified state machine for owner voice identity verification.
 * Combines enrollment status, verification state, and session management.
 * This is the single source of truth for "who is speaking" decisions.
 *
 * Platform-independent - shared between Android and iOS.
 */

// ─── Owner Identity State ──────────────────────────────────────────────────────

sealed interface OwnerIdentityState {
    /** Voice identity not enrolled - owner must enroll first */
    data class Unenrolled(val reason: String? = null) : OwnerIdentityState

    /** Enrollment is required before hands-free can work */
    object EnrollmentRequired : OwnerIdentityState

    /** Enrollment in progress */
    data class Enrolling(val sessionId: String, val samplesCollected: Int, val samplesRequired: Int) : OwnerIdentityState

    /** Actively capturing audio for speaker verification */
    object Verifying : OwnerIdentityState

    /** Owner verified with high confidence - full access granted */
    data class VerifiedOwner(
        val confidence: Float,
        val verifiedAt: Long,
        val sessionExpiresAt: Long
    ) : OwnerIdentityState

    /** Voice matches but confidence below high threshold - limited access */
    data class LowConfidence(
        val confidence: Float,
        val requiresStepUp: Boolean,
        val sessionExpiresAt: Long
    ) : OwnerIdentityState

    /** Speaker does not match enrolled voice - no personal access */
    data class UnknownSpeaker(
        val confidence: Float,
        val sessionExpiresAt: Long
    ) : OwnerIdentityState

    /** Step-up authentication required for sensitive action */
    data class StepUpRequired(
        val action: String,
        val sessionId: String,
        val expiresAt: Long
    ) : OwnerIdentityState

    /** Step-up authentication in progress (biometric/PIN) */
    object Authenticating : OwnerIdentityState

    /** Access denied - cannot proceed with current identity state */
    data class Denied(val reason: String) : OwnerIdentityState

    /** Error state */
    data class Error(val message: String) : OwnerIdentityState
}

// ─── Verification Session ──────────────────────────────────────────────────────

/**
 * Represents a verified owner session with expiration.
 * Sessions expire after inactivity, device lock, or identity changes.
 */
data class VerifiedOwnerSession(
    val userId: String,
    val confidence: Float,
    val verifiedAt: Long,
    val expiresAt: Long,
    val verificationSource: VerificationSource
) {
    fun isExpired(): Boolean = System.currentTimeMillis() > expiresAt

    fun isValid(): Boolean = !isExpired()

    fun remainingDurationMs(): Long = maxOf(0, expiresAt - System.currentTimeMillis())
}

enum class VerificationSource {
    VOICE_HIGH_CONFIDENCE,
    VOICE_LOW_CONFIDENCE,
    STEP_UP_BIOMETRIC,
    STEP_UP_PIN
}

// ─── Identity Policy Decision ──────────────────────────────────────────────────

/**
 * Result of an identity policy check for a specific action.
 */
sealed interface IdentityPolicyDecision {
    /** Action allowed - proceed normally */
    data class Allow(val reason: String = "Identity verified") : IdentityPolicyDecision

    /** Action allowed but with limited data (no personal info) */
    data class AllowLimited(val reason: String = "Limited access - unknown speaker") : IdentityPolicyDecision

    /** Step-up authentication required before proceeding */
    data class RequireStepUp(
        val action: String,
        val sessionId: String,
        val reason: String
    ) : IdentityPolicyDecision

    /** Action denied - cannot proceed */
    data class Deny(val reason: String) : IdentityPolicyDecision
}

// ─── Action Sensitivity ────────────────────────────────────────────────────────

/**
 * Classification of action sensitivity for identity policy.
 */
enum class ActionSensitivity {
    /** Public/generic - no identity required */
    PUBLIC,
    /** Personal data - requires verified owner or step-up */
    PERSONAL,
    /** Sensitive - requires high-confidence voice OR step-up */
    SENSITIVE,
    /** Critical - always requires step-up regardless of voice */
    CRITICAL
}

// ─── Identity Policy Engine ────────────────────────────────────────────────────

/**
 * Engine that makes authorization decisions based on identity state and action sensitivity.
 * This is the central security decision point - all personal/sensitive operations must check here.
 */
interface IdentityPolicyEngine {

    /**
     * Check if an action is allowed given current identity state.
     * 
     * @param identityState Current owner identity state
     * @param actionSensitivity Sensitivity level of the requested action
     * @param actionName Human-readable action name for logging
     * @return Policy decision
     */
    fun checkAccess(
        identityState: OwnerIdentityState,
        actionSensitivity: ActionSensitivity,
        actionName: String
    ): IdentityPolicyDecision

    /**
     * Get the minimum verification state required for an action sensitivity.
     */
    fun getMinimumVerificationFor(sensitivity: ActionSensitivity): VerificationRequirement
}

data class VerificationRequirement(
    val requiresVerifiedOwner: Boolean,
    val requiresStepUp: Boolean,
    val allowedStates: Set<kotlin.reflect.KClass<out OwnerIdentityState>>
)

// ─── Default Policy Implementation ─────────────────────────────────────────────

/**
 * Default implementation of IdentityPolicyEngine with standard Swara policies.
 * 
 * Policy Matrix:
 * 
 * | Action Sensitivity | Unenrolled | VerifiedOwner | LowConfidence | UnknownSpeaker |
 * |-------------------|------------|---------------|---------------|----------------|
 * | PUBLIC            | ALLOW      | ALLOW         | ALLOW         | ALLOW          |
 * | PERSONAL          | DENY       | ALLOW         | REQUIRE_STEP_UP | DENY        |
 * | SENSITIVE         | DENY       | ALLOW*        | REQUIRE_STEP_UP | DENY        |
 * | CRITICAL          | DENY       | REQUIRE_STEP_UP | REQUIRE_STEP_UP | DENY       |
 * 
 * *SENSITIVE with VerifiedOwner: ALLOW if confidence >= HIGH, else REQUIRE_STEP_UP
 */
class DefaultIdentityPolicyEngine(
    private val verifiedSessionTtlMs: Long = 30 * 60 * 1000, // 30 minutes
    private val lowConfidenceSessionTtlMs: Long = 5 * 60 * 1000, // 5 minutes
    private val unknownSpeakerSessionTtlMs: Long = 2 * 60 * 1000, // 2 minutes
    private val stepUpSessionTtlMs: Long = 5 * 60 * 1000 // 5 minutes
) : IdentityPolicyEngine {

    override fun checkAccess(
        identityState: OwnerIdentityState,
        actionSensitivity: ActionSensitivity,
        actionName: String
    ): IdentityPolicyDecision {
        return when (identityState) {
            is OwnerIdentityState.Unenrolled -> when (actionSensitivity) {
                ActionSensitivity.PUBLIC -> IdentityPolicyDecision.Allow("Public action allowed")
                else -> IdentityPolicyDecision.Deny("Voice identity not enrolled - $actionName requires enrollment")
            }

            is OwnerIdentityState.EnrollmentRequired -> when (actionSensitivity) {
                ActionSensitivity.PUBLIC -> IdentityPolicyDecision.Allow("Public action allowed")
                else -> IdentityPolicyDecision.Deny("Enrollment required - $actionName needs voice identity")
            }

            is OwnerIdentityState.Enrolling -> when (actionSensitivity) {
                ActionSensitivity.PUBLIC -> IdentityPolicyDecision.Allow("Public action allowed")
                else -> IdentityPolicyDecision.Deny("Enrollment in progress - $actionName requires completed enrollment")
            }

            is OwnerIdentityState.Verifying -> when (actionSensitivity) {
                ActionSensitivity.PUBLIC -> IdentityPolicyDecision.Allow("Public action allowed")
                else -> IdentityPolicyDecision.Deny("Verification in progress - $actionName requires completed verification")
            }

            is OwnerIdentityState.VerifiedOwner -> when {
                identityState.isExpired() -> IdentityPolicyDecision.Deny("Verified session expired - re-verification required")
                actionSensitivity == ActionSensitivity.PUBLIC -> IdentityPolicyDecision.Allow("Public action allowed")
                actionSensitivity == ActionSensitivity.PERSONAL -> IdentityPolicyDecision.Allow("Personal access granted")
                actionSensitivity == ActionSensitivity.SENSITIVE -> {
                    // High confidence verified owner - allow sensitive actions
                    if (identityState.confidence >= 0.75f) {
                        IdentityPolicyDecision.Allow("Sensitive action allowed - high confidence verified owner")
                    } else {
                        IdentityPolicyDecision.RequireStepUp(
                            action = actionName,
                            sessionId = "",
                            reason = "Sensitive action requires step-up even with verified owner"
                        )
                    }
                }
                actionSensitivity == ActionSensitivity.CRITICAL -> IdentityPolicyDecision.RequireStepUp(
                    action = actionName,
                    sessionId = "",
                    reason = "Critical action always requires step-up authentication"
                )
                else -> IdentityPolicyDecision.Deny("Unknown action sensitivity")
            }

            is OwnerIdentityState.LowConfidence -> when {
                identityState.isExpired() -> IdentityPolicyDecision.Deny("Low confidence session expired")
                actionSensitivity == ActionSensitivity.PUBLIC -> IdentityPolicyDecision.Allow("Public action allowed")
                actionSensitivity == ActionSensitivity.PERSONAL -> IdentityPolicyDecision.RequireStepUp(
                    action = actionName,
                    sessionId = "",
                    reason = "Personal action requires step-up with low confidence verification"
                )
                actionSensitivity == ActionSensitivity.SENSITIVE -> IdentityPolicyDecision.RequireStepUp(
                    action = actionName,
                    sessionId = "",
                    reason = "Sensitive action requires step-up with low confidence verification"
                )
                actionSensitivity == ActionSensitivity.CRITICAL -> IdentityPolicyDecision.Deny("Critical action denied for low confidence verification")
                else -> IdentityPolicyDecision.Deny("Unknown action sensitivity")
            }

            is OwnerIdentityState.UnknownSpeaker -> when {
                identityState.isExpired() -> IdentityPolicyDecision.Deny("Unknown speaker session expired")
                actionSensitivity == ActionSensitivity.PUBLIC -> IdentityPolicyDecision.AllowLimited("Unknown speaker - public access only")
                else -> IdentityPolicyDecision.Deny("Unknown speaker - $actionName requires verified owner")
            }

            is OwnerIdentityState.StepUpRequired -> when {
                identityState.isExpired() -> IdentityPolicyDecision.Deny("Step-up session expired")
                else -> IdentityPolicyDecision.RequireStepUp(
                    action = identityState.action,
                    sessionId = identityState.sessionId,
                    reason = "Step-up authentication required for $actionName"
                )
            }

            is OwnerIdentityState.Authenticating -> IdentityPolicyDecision.Deny("Authentication in progress")

            is OwnerIdentityState.Denied -> IdentityPolicyDecision.Deny(identityState.reason)

            is OwnerIdentityState.Error -> IdentityPolicyDecision.Deny("Identity error: ${identityState.message}")
            
            else -> IdentityPolicyDecision.Deny("Unknown identity state")
        }
    }

    override fun getMinimumVerificationFor(sensitivity: ActionSensitivity): VerificationRequirement {
        return when (sensitivity) {
            ActionSensitivity.PUBLIC -> VerificationRequirement(
                requiresVerifiedOwner = false,
                requiresStepUp = false,
                allowedStates = setOf(
                    OwnerIdentityState.Unenrolled::class,
                    OwnerIdentityState.EnrollmentRequired::class,
                    OwnerIdentityState.Enrolling::class,
                    OwnerIdentityState.Verifying::class,
                    OwnerIdentityState.VerifiedOwner::class,
                    OwnerIdentityState.LowConfidence::class,
                    OwnerIdentityState.UnknownSpeaker::class
                )
            )
            ActionSensitivity.PERSONAL -> VerificationRequirement(
                requiresVerifiedOwner = true,
                requiresStepUp = false,
                allowedStates = setOf(
                    OwnerIdentityState.VerifiedOwner::class,
                    OwnerIdentityState.LowConfidence::class
                )
            )
            ActionSensitivity.SENSITIVE -> VerificationRequirement(
                requiresVerifiedOwner = true,
                requiresStepUp = true,
                allowedStates = setOf(
                    OwnerIdentityState.VerifiedOwner::class
                )
            )
            ActionSensitivity.CRITICAL -> VerificationRequirement(
                requiresVerifiedOwner = true,
                requiresStepUp = true,
                allowedStates = setOf()
            )
        }
    }



    // Helper extension for expiration checks
    private fun OwnerIdentityState.VerifiedOwner.isExpired(): Boolean = System.currentTimeMillis() > sessionExpiresAt
    private fun OwnerIdentityState.LowConfidence.isExpired(): Boolean = System.currentTimeMillis() > sessionExpiresAt
    private fun OwnerIdentityState.UnknownSpeaker.isExpired(): Boolean = System.currentTimeMillis() > sessionExpiresAt
    private fun OwnerIdentityState.StepUpRequired.isExpired(): Boolean = System.currentTimeMillis() > expiresAt
}
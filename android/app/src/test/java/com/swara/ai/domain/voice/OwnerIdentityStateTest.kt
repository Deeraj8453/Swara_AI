package com.swara.ai.domain.voice

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/**
 * OwnerIdentityStateTest.kt
 *
 * Unit tests for the OwnerIdentityState machine and IdentityPolicyEngine.
 */
class OwnerIdentityStateTest {

    private val policyEngine = DefaultIdentityPolicyEngine()

    // ─── State Machine Tests ──────────────────────────────────────────────────

    @Test
    fun `Unenrolled state allows only public actions`() = runBlocking {
        val state = OwnerIdentityState.Unenrolled("Not enrolled")

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Allow }

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.Deny }

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.Deny }

        val criticalDecision = policyEngine.checkAccess(state, ActionSensitivity.CRITICAL, "delete_account")
        assertTrue { criticalDecision is IdentityPolicyDecision.Deny }
    }

    @Test
    fun `EnrollmentRequired state allows only public actions`() = runBlocking {
        val state = OwnerIdentityState.EnrollmentRequired

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Allow }

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.Deny }
    }

    @Test
    fun `VerifiedOwner state allows all actions`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.VerifiedOwner(
            confidence = 0.85f,
            verifiedAt = now,
            sessionExpiresAt = now + 30 * 60 * 1000
        )

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Allow }

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.Allow }

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.Allow }

        // Critical still requires step-up
        val criticalDecision = policyEngine.checkAccess(state, ActionSensitivity.CRITICAL, "delete_account")
        assertTrue { criticalDecision is IdentityPolicyDecision.RequireStepUp }
    }

    @Test
    fun `VerifiedOwner high confidence allows sensitive actions`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.VerifiedOwner(
            confidence = 0.85f, // High confidence
            verifiedAt = now,
            sessionExpiresAt = now + 30 * 60 * 1000
        )

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.Allow }
    }

    @Test
    fun `VerifiedOwner expired session denies access`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.VerifiedOwner(
            confidence = 0.85f,
            verifiedAt = now - 60 * 60 * 1000, // 1 hour ago
            sessionExpiresAt = now - 30 * 60 * 1000 // Expired 30 min ago
        )

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.Deny }
    }

    @Test
    fun `LowConfidence state requires step-up for personal and sensitive`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.LowConfidence(
            confidence = 0.60f,
            requiresStepUp = true,
            sessionExpiresAt = now + 5 * 60 * 1000
        )

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Allow }

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.RequireStepUp }

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.RequireStepUp }

        val criticalDecision = policyEngine.checkAccess(state, ActionSensitivity.CRITICAL, "delete_account")
        assertTrue { criticalDecision is IdentityPolicyDecision.RequireStepUp }
    }

    @Test
    fun `LowConfidence expired session denies access`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.LowConfidence(
            confidence = 0.60f,
            requiresStepUp = true,
            sessionExpiresAt = now - 10 * 60 * 1000 // Expired 10 min ago
        )

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.Deny }
    }

    @Test
    fun `UnknownSpeaker state allows only public actions`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.UnknownSpeaker(
            confidence = 0.30f,
            sessionExpiresAt = now + 2 * 60 * 1000
        )

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.AllowLimited }

        val personalDecision = policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories")
        assertTrue { personalDecision is IdentityPolicyDecision.Deny }

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.Deny }
    }

    @Test
    fun `StepUpRequired state requires step-up for sensitive actions`() = runBlocking {
        val now = System.currentTimeMillis()
        val sessionId = uuid.uuid4().toString()
        val state = OwnerIdentityState.StepUpRequired(
            action = "delete_conversation",
            sessionId = sessionId,
            expiresAt = now + 5 * 60 * 1000
        )

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Allow }

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "delete_conversation")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.RequireStepUp }
        if (sensitiveDecision is IdentityPolicyDecision.RequireStepUp) {
            assertEquals(sessionId, sensitiveDecision.sessionId)
        }
    }

    @Test
    fun `Denied state always denies`() = runBlocking {
        val state = OwnerIdentityState.Denied("Permanently blocked")

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Deny }

        val sensitiveDecision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message")
        assertTrue { sensitiveDecision is IdentityPolicyDecision.Deny }
    }

    @Test
    fun `Error state always denies`() = runBlocking {
        val state = OwnerIdentityState.Error("Verification failed")

        val publicDecision = policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather")
        assertTrue { publicDecision is IdentityPolicyDecision.Deny }
    }

    // ─── Policy Matrix Verification ───────────────────────────────────────────

    @Test
    fun `Policy matrix matches specification`() = runBlocking {
        val now = System.currentTimeMillis()
        val verifiedState = OwnerIdentityState.VerifiedOwner(
            confidence = 0.85f,
            verifiedAt = now,
            sessionExpiresAt = now + 30 * 60 * 1000
        )
        val lowConfState = OwnerIdentityState.LowConfidence(
            confidence = 0.60f,
            requiresStepUp = true,
            sessionExpiresAt = now + 5 * 60 * 1000
        )
        val unknownState = OwnerIdentityState.UnknownSpeaker(
            confidence = 0.30f,
            sessionExpiresAt = now + 2 * 60 * 1000
        )
        val unenrolledState = OwnerIdentityState.Unenrolled()

        // PUBLIC actions
        assertTrue { policyEngine.checkAccess(verifiedState, ActionSensitivity.PUBLIC, "test") is IdentityPolicyDecision.Allow }
        assertTrue { policyEngine.checkAccess(lowConfState, ActionSensitivity.PUBLIC, "test") is IdentityPolicyDecision.Allow }
        assertTrue { policyEngine.checkAccess(unknownState, ActionSensitivity.PUBLIC, "test") is IdentityPolicyDecision.AllowLimited }
        assertTrue { policyEngine.checkAccess(unenrolledState, ActionSensitivity.PUBLIC, "test") is IdentityPolicyDecision.Allow }

        // PERSONAL actions
        assertTrue { policyEngine.checkAccess(verifiedState, ActionSensitivity.PERSONAL, "test") is IdentityPolicyDecision.Allow }
        assertTrue { policyEngine.checkAccess(lowConfState, ActionSensitivity.PERSONAL, "test") is IdentityPolicyDecision.RequireStepUp }
        assertTrue { policyEngine.checkAccess(unknownState, ActionSensitivity.PERSONAL, "test") is IdentityPolicyDecision.Deny }
        assertTrue { policyEngine.checkAccess(unenrolledState, ActionSensitivity.PERSONAL, "test") is IdentityPolicyDecision.Deny }

        // SENSITIVE actions
        assertTrue { policyEngine.checkAccess(verifiedState, ActionSensitivity.SENSITIVE, "test") is IdentityPolicyDecision.Allow }
        assertTrue { policyEngine.checkAccess(lowConfState, ActionSensitivity.SENSITIVE, "test") is IdentityPolicyDecision.RequireStepUp }
        assertTrue { policyEngine.checkAccess(unknownState, ActionSensitivity.SENSITIVE, "test") is IdentityPolicyDecision.Deny }
        assertTrue { policyEngine.checkAccess(unenrolledState, ActionSensitivity.SENSITIVE, "test") is IdentityPolicyDecision.Deny }

        // CRITICAL actions
        assertTrue { policyEngine.checkAccess(verifiedState, ActionSensitivity.CRITICAL, "test") is IdentityPolicyDecision.RequireStepUp }
        assertTrue { policyEngine.checkAccess(lowConfState, ActionSensitivity.CRITICAL, "test") is IdentityPolicyDecision.RequireStepUp }
        assertTrue { policyEngine.checkAccess(unknownState, ActionSensitivity.CRITICAL, "test") is IdentityPolicyDecision.Deny }
        assertTrue { policyEngine.checkAccess(unenrolledState, ActionSensitivity.CRITICAL, "test") is IdentityPolicyDecision.Deny }
    }

    // ─── Verification Requirement Tests ───────────────────────────────────────

    @Test
    fun `getMinimumVerificationFor returns correct requirements`() {
        val publicReq = policyEngine.getMinimumVerificationFor(ActionSensitivity.PUBLIC)
        assertFalse(publicReq.requiresVerifiedOwner)
        assertFalse(publicReq.requiresStepUp)

        val personalReq = policyEngine.getMinimumVerificationFor(ActionSensitivity.PERSONAL)
        assertTrue(personalReq.requiresVerifiedOwner)
        assertFalse(personalReq.requiresStepUp)

        val sensitiveReq = policyEngine.getMinimumVerificationFor(ActionSensitivity.SENSITIVE)
        assertTrue(sensitiveReq.requiresVerifiedOwner)
        assertTrue(sensitiveReq.requiresStepUp)

        val criticalReq = policyEngine.getMinimumVerificationFor(ActionSensitivity.CRITICAL)
        assertTrue(criticalReq.requiresVerifiedOwner)
        assertTrue(criticalReq.requiresStepUp)
    }
}
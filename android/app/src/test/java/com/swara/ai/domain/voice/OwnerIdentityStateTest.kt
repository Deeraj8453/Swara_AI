package com.swara.ai.domain.voice

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/**
 * OwnerIdentityStateTest.kt
 * Unit tests for OwnerIdentityState machine and DefaultIdentityPolicyEngine.
 */
class OwnerIdentityStateTest {

    private val policyEngine = DefaultIdentityPolicyEngine()

    @Test
    fun `Unenrolled state allows only public actions`() = runBlocking {
        val state = OwnerIdentityState.Unenrolled("Not enrolled")

        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather") is IdentityPolicyDecision.Allow)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories") is IdentityPolicyDecision.Deny)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message") is IdentityPolicyDecision.Deny)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.CRITICAL, "delete_account") is IdentityPolicyDecision.Deny)
    }

    @Test
    fun `EnrollmentRequired state allows only public actions`() = runBlocking {
        val state = OwnerIdentityState.EnrollmentRequired

        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather") is IdentityPolicyDecision.Allow)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories") is IdentityPolicyDecision.Deny)
    }

    @Test
    fun `VerifiedOwner state allows personal and sensitive actions and requires step-up for critical`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.VerifiedOwner(
            confidence = 0.85f,
            verifiedAt = now,
            sessionExpiresAt = now + 30 * 60 * 1000
        )

        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather") is IdentityPolicyDecision.Allow)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories") is IdentityPolicyDecision.Allow)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message") is IdentityPolicyDecision.Allow)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.CRITICAL, "delete_account") is IdentityPolicyDecision.RequireStepUp)
    }

    @Test
    fun `VerifiedOwner expired session denies access`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.VerifiedOwner(
            confidence = 0.85f,
            verifiedAt = now - 60 * 60 * 1000,
            sessionExpiresAt = now - 30 * 60 * 1000
        )

        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories") is IdentityPolicyDecision.Deny)
    }

    @Test
    fun `LowConfidence state requires step-up for personal and sensitive`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.LowConfidence(
            confidence = 0.60f,
            requiresStepUp = true,
            sessionExpiresAt = now + 5 * 60 * 1000
        )

        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather") is IdentityPolicyDecision.Allow)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories") is IdentityPolicyDecision.RequireStepUp)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message") is IdentityPolicyDecision.RequireStepUp)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.CRITICAL, "delete_account") is IdentityPolicyDecision.Deny)
    }

    @Test
    fun `UnknownSpeaker state allows only limited public actions`() = runBlocking {
        val now = System.currentTimeMillis()
        val state = OwnerIdentityState.UnknownSpeaker(
            confidence = 0.30f,
            sessionExpiresAt = now + 2 * 60 * 1000
        )

        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PUBLIC, "get_weather") is IdentityPolicyDecision.AllowLimited)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.PERSONAL, "view_memories") is IdentityPolicyDecision.Deny)
        assertTrue(policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "send_message") is IdentityPolicyDecision.Deny)
    }

    @Test
    fun `StepUpRequired state returns sessionId`() = runBlocking {
        val now = System.currentTimeMillis()
        val sessionId = UUID.randomUUID().toString()
        val state = OwnerIdentityState.StepUpRequired(
            action = "delete_conversation",
            sessionId = sessionId,
            expiresAt = now + 5 * 60 * 1000
        )

        val decision = policyEngine.checkAccess(state, ActionSensitivity.SENSITIVE, "delete_conversation")
        assertTrue(decision is IdentityPolicyDecision.RequireStepUp)
        if (decision is IdentityPolicyDecision.RequireStepUp) {
            assertEquals(sessionId, decision.sessionId)
        }
    }

    @Test
    fun `getMinimumVerificationFor returns correct requirements`() {
        val publicReq = policyEngine.getMinimumVerificationFor(ActionSensitivity.PUBLIC)
        assertFalse(publicReq.requiresVerifiedOwner)
        assertFalse(publicReq.requiresStepUp)

        val criticalReq = policyEngine.getMinimumVerificationFor(ActionSensitivity.CRITICAL)
        assertTrue(criticalReq.requiresVerifiedOwner)
        assertTrue(criticalReq.requiresStepUp)
    }
}

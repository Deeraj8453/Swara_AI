package com.swara.ai.domain.tools

import com.swara.ai.domain.voice.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * ToolAuthorizationLayerTest.kt
 *
 * Unit tests for the ToolAuthorizationLayer and RiskClassifier.
 */
class ToolAuthorizationLayerTest {

    @Test
    fun `DefaultRiskClassifier classifies tools correctly`() {
        val classifier = DefaultRiskClassifier()

        assertEquals(ActionSensitivity.PUBLIC, classifier.classify("web_search", "Search the web"))
        assertEquals(ActionSensitivity.PUBLIC, classifier.classify("calculator", "Calculate math"))
        assertEquals(ActionSensitivity.PERSONAL, classifier.classify("calendar_read", "Read calendar"))
        assertEquals(ActionSensitivity.SENSITIVE, classifier.classify("email_send", "Send email"))
        assertEquals(ActionSensitivity.CRITICAL, classifier.classify("memory_delete", "Delete memory"))
        assertEquals(ActionSensitivity.CRITICAL, classifier.classify("delete_account", "Delete account"))
    }

    @Test
    fun `DefaultRiskClassifier classifies by description`() {
        val classifier = DefaultRiskClassifier()

        assertEquals(ActionSensitivity.CRITICAL, classifier.classify("unknown_tool", "Delete my account"))
        assertEquals(ActionSensitivity.CRITICAL, classifier.classify("unknown_tool", "Process payment"))
        assertEquals(ActionSensitivity.SENSITIVE, classifier.classify("unknown_tool", "Send message"))
        assertEquals(ActionSensitivity.SENSITIVE, classifier.classify("unknown_tool", "Update settings"))
        assertEquals(ActionSensitivity.PERSONAL, classifier.classify("unknown_tool", "Read my memories"))
        assertEquals(ActionSensitivity.PUBLIC, classifier.classify("unknown_tool", "Get weather"))
    }

    @Test
    fun `ToolAuthorizationLayer allows public tools for unknown speaker`() = runBlocking {
        val riskClassifier = DefaultRiskClassifier()
        val policyEngine = DefaultIdentityPolicyEngine()
        
        // Mock voice identity repository
        val mockRepo = object : VoiceIdentityRepository {
            override val voiceIdentityStatus: kotlinx.coroutines.flow.StateFlow<VoiceIdentityStatus> = 
                kotlinx.coroutines.flow.MutableStateFlow(VoiceIdentityStatus.NotEnrolled()).asStateFlow()
            override val verificationState: kotlinx.coroutines.flow.StateFlow<VerificationState> = 
                kotlinx.coroutines.flow.MutableStateFlow(VerificationState.Unverified("Idle")).asStateFlow()
            override val enrollmentState: kotlinx.coroutines.flow.StateFlow<EnrollmentState> = 
                kotlinx.coroutines.flow.MutableStateFlow(EnrollmentState.Cancelled("")).asStateFlow()
            override val ownerIdentityState: kotlinx.coroutines.flow.StateFlow<OwnerIdentityState> = 
                kotlinx.coroutines.flow.MutableStateFlow(OwnerIdentityState.UnknownSpeaker(0.3f, System.currentTimeMillis() + 2 * 60 * 1000)).asStateFlow()
            
            override suspend fun fetchVoiceIdentityStatus(): VoiceIdentityStatus = VoiceIdentityStatus.NotEnrolled()
            override suspend fun startEnrollment(provider: String): String = ""
            override suspend fun submitEnrollmentSample(sessionId: String, audioBase64: String): SampleResult = SampleResult(false, 0, null, "")
            override suspend fun completeEnrollment(sessionId: String): EnrollmentResult = EnrollmentResult(false, null, "")
            override suspend fun cancelEnrollment(sessionId: String) = Unit
            override suspend fun verifySpeaker(audioBase64: String): VerificationResult = VerificationResult(VerificationState.UnknownSpeaker(0.3f), 0.3f, true, "")
            override suspend fun captureAndVerifySpeaker(): OwnerIdentityState = OwnerIdentityState.UnknownSpeaker(0.3f, System.currentTimeMillis() + 2 * 60 * 1000)
            override suspend fun deleteVoiceIdentity(): Boolean = false
            override suspend fun reEnroll(provider: String): String = ""
            override suspend fun getLocalEmbedding(): ByteArray? = null
            override suspend fun storeLocalEmbedding(embedding: ByteArray) = Unit
            override suspend fun clearLocalEmbedding() = Unit
            override suspend fun checkActionAccess(actionSensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision = 
                policyEngine.checkAccess(ownerIdentityState.value, actionSensitivity, actionName)
            override suspend fun invalidateVerifiedSession() = Unit
            override fun getActiveSessionId(): String? = null
        }

        val authLayer = DefaultToolAuthorizationLayer(riskClassifier, policyEngine, mockRepo)

        // Public tool should be allowed
        val webSearchDecision = authLayer.authorizeTool("web_search", "Search the web")
        assertTrue { webSearchDecision is ToolAuthorizationDecision.Allow }

        // Personal tool should be denied for unknown speaker
        val memoryReadDecision = authLayer.authorizeTool("memory_read", "Read my memories")
        assertTrue { memoryReadDecision is ToolAuthorizationDecision.Deny }

        // Sensitive tool should be denied for unknown speaker
        val emailSendDecision = authLayer.authorizeTool("email_send", "Send email")
        assertTrue { emailSendDecision is ToolAuthorizationDecision.Deny }
    }

    @Test
    fun `ToolAuthorizationLayer allows all tools for verified owner`() = runBlocking {
        val riskClassifier = DefaultRiskClassifier()
        val policyEngine = DefaultIdentityPolicyEngine()
        val now = System.currentTimeMillis()
        
        val mockRepo = object : VoiceIdentityRepository {
            override val voiceIdentityStatus: kotlinx.coroutines.flow.StateFlow<VoiceIdentityStatus> = 
                kotlinx.coroutines.flow.MutableStateFlow(VoiceIdentityStatus.Enrolled("android_default", "1.0", 1, 0.8f, 3, null)).asStateFlow()
            override val verificationState: kotlinx.coroutines.flow.StateFlow<VerificationState> = 
                kotlinx.coroutines.flow.MutableStateFlow(VerificationState.Verified(0.85f)).asStateFlow()
            override val enrollmentState: kotlinx.coroutines.flow.StateFlow<EnrollmentState> = 
                kotlinx.coroutines.flow.MutableStateFlow(EnrollmentState.Cancelled("")).asStateFlow()
            override val ownerIdentityState: kotlinx.coroutines.flow.StateFlow<OwnerIdentityState> = 
                kotlinx.coroutines.flow.MutableStateFlow(OwnerIdentityState.VerifiedOwner(0.85f, now, now + 30 * 60 * 1000)).asStateFlow()
            
            override suspend fun fetchVoiceIdentityStatus(): VoiceIdentityStatus = VoiceIdentityStatus.Enrolled("android_default", "1.0", 1, 0.8f, 3, null)
            override suspend fun startEnrollment(provider: String): String = ""
            override suspend fun submitEnrollmentSample(sessionId: String, audioBase64: String): SampleResult = SampleResult(false, 0, null, "")
            override suspend fun completeEnrollment(sessionId: String): EnrollmentResult = EnrollmentResult(false, null, "")
            override suspend fun cancelEnrollment(sessionId: String) = Unit
            override suspend fun verifySpeaker(audioBase64: String): VerificationResult = VerificationResult(VerificationState.Verified(0.85f), 0.85f, false, "")
            override suspend fun captureAndVerifySpeaker(): OwnerIdentityState = OwnerIdentityState.VerifiedOwner(0.85f, now, now + 30 * 60 * 1000)
            override suspend fun deleteVoiceIdentity(): Boolean = false
            override suspend fun reEnroll(provider: String): String = ""
            override suspend fun getLocalEmbedding(): ByteArray? = null
            override suspend fun storeLocalEmbedding(embedding: ByteArray) = Unit
            override suspend fun clearLocalEmbedding() = Unit
            override suspend fun checkActionAccess(actionSensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision = 
                policyEngine.checkAccess(ownerIdentityState.value, actionSensitivity, actionName)
            override suspend fun invalidateVerifiedSession() = Unit
            override fun getActiveSessionId(): String? = null
        }

        val authLayer = DefaultToolAuthorizationLayer(riskClassifier, policyEngine, mockRepo)

        // Public tool
        val webSearchDecision = authLayer.authorizeTool("web_search", "Search the web")
        assertTrue { webSearchDecision is ToolAuthorizationDecision.Allow }

        // Personal tool
        val memoryReadDecision = authLayer.authorizeTool("memory_read", "Read my memories")
        assertTrue { memoryReadDecision is ToolAuthorizationDecision.Allow }

        // Sensitive tool
        val emailSendDecision = authLayer.authorizeTool("email_send", "Send email")
        assertTrue { emailSendDecision is ToolAuthorizationDecision.Allow }

        // Critical tool requires step-up even for verified owner
        val deleteAccountDecision = authLayer.authorizeTool("delete_account", "Delete account")
        assertTrue { deleteAccountDecision is ToolAuthorizationDecision.RequireStepUp }
    }

    @Test
    fun `ToolAuthorizationLayer requires step-up for low confidence`() = runBlocking {
        val riskClassifier = DefaultRiskClassifier()
        val policyEngine = DefaultIdentityPolicyEngine()
        val now = System.currentTimeMillis()
        
        val mockRepo = object : VoiceIdentityRepository {
            override val voiceIdentityStatus: kotlinx.coroutines.flow.StateFlow<VoiceIdentityStatus> = 
                kotlinx.coroutines.flow.MutableStateFlow(VoiceIdentityStatus.Enrolled("android_default", "1.0", 1, 0.6f, 3, null)).asStateFlow()
            override val verificationState: kotlinx.coroutines.flow.StateFlow<VerificationState> = 
                kotlinx.coroutines.flow.MutableStateFlow(VerificationState.LowConfidence(0.6f, true)).asStateFlow()
            override val enrollmentState: kotlinx.coroutines.flow.StateFlow<EnrollmentState> = 
                kotlinx.coroutines.flow.MutableStateFlow(EnrollmentState.Cancelled("")).asStateFlow()
            override val ownerIdentityState: kotlinx.coroutines.flow.StateFlow<OwnerIdentityState> = 
                kotlinx.coroutines.flow.MutableStateFlow(OwnerIdentityState.LowConfidence(0.6f, true, now + 5 * 60 * 1000)).asStateFlow()
            
            override suspend fun fetchVoiceIdentityStatus(): VoiceIdentityStatus = VoiceIdentityStatus.Enrolled("android_default", "1.0", 1, 0.6f, 3, null)
            override suspend fun startEnrollment(provider: String): String = ""
            override suspend fun submitEnrollmentSample(sessionId: String, audioBase64: String): SampleResult = SampleResult(false, 0, null, "")
            override suspend fun completeEnrollment(sessionId: String): EnrollmentResult = EnrollmentResult(false, null, "")
            override suspend fun cancelEnrollment(sessionId: String) = Unit
            override suspend fun verifySpeaker(audioBase64: String): VerificationResult = VerificationResult(VerificationState.LowConfidence(0.6f, true), 0.6f, true, "")
            override suspend fun captureAndVerifySpeaker(): OwnerIdentityState = OwnerIdentityState.LowConfidence(0.6f, true, now + 5 * 60 * 1000)
            override suspend fun deleteVoiceIdentity(): Boolean = false
            override suspend fun reEnroll(provider: String): String = ""
            override suspend fun getLocalEmbedding(): ByteArray? = null
            override suspend fun storeLocalEmbedding(embedding: ByteArray) = Unit
            override suspend fun clearLocalEmbedding() = Unit
            override suspend fun checkActionAccess(actionSensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision = 
                policyEngine.checkAccess(ownerIdentityState.value, actionSensitivity, actionName)
            override suspend fun invalidateVerifiedSession() = Unit
            override fun getActiveSessionId(): String? = null
        }

        val authLayer = DefaultToolAuthorizationLayer(riskClassifier, policyEngine, mockRepo)

        // Public tool allowed
        val webSearchDecision = authLayer.authorizeTool("web_search", "Search the web")
        assertTrue { webSearchDecision is ToolAuthorizationDecision.Allow }

        // Personal tool requires step-up
        val memoryReadDecision = authLayer.authorizeTool("memory_read", "Read my memories")
        assertTrue { memoryReadDecision is ToolAuthorizationDecision.RequireStepUp }

        // Sensitive tool requires step-up
        val emailSendDecision = authLayer.authorizeTool("email_send", "Send email")
        assertTrue { emailSendDecision is ToolAuthorizationDecision.RequireStepUp }

        // Critical tool requires step-up
        val deleteAccountDecision = authLayer.authorizeTool("delete_account", "Delete account")
        assertTrue { deleteAccountDecision is ToolAuthorizationDecision.RequireStepUp }
    }
}
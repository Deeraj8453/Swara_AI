package com.swara.ai.presentation.voiceidentity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.voice.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * VoiceIdentityViewModel.kt
 *
 * ViewModel for voice identity enrollment and management UI.
 * Handles the enrollment flow, verification state, and settings management.
 */
class VoiceIdentityViewModel(
    private val voiceIdentityRepository: VoiceIdentityRepository,
    private val stepUpAuthManager: com.swara.ai.domain.auth.StepUpAuthManager
) : ViewModel() {

    // ─── Exposed UI State ────────────────────────────────────────────────────

    /** Current voice identity status (NOT_ENROLLED, ENROLLED, etc.) */
    val voiceIdentityStatus: StateFlow<VoiceIdentityStatus> = voiceIdentityRepository.voiceIdentityStatus

    /** Current speaker verification state (VERIFIED, LOW_CONFIDENCE, UNKNOWN_SPEAKER, etc.) */
    val verificationState: StateFlow<VerificationState> = voiceIdentityRepository.verificationState

    /** Current enrollment state (IN_PROGRESS, SAMPLE_ACCEPTED, COMPLETED, etc.) */
    val enrollmentState: StateFlow<EnrollmentState> = voiceIdentityRepository.enrollmentState

    /** Combined state for enrollment progress UI */
    val enrollmentProgress: StateFlow<EnrollmentProgress> = combine(
        enrollmentState,
        voiceIdentityStatus
    ) { enrollment, status ->
        EnrollmentProgress.from(enrollment, status)
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), EnrollmentProgress.Idle)

    /** Whether voice identity is currently enrolled and active */
    val isEnrolled: StateFlow<Boolean> = voiceIdentityStatus.map { status ->
        status is VoiceIdentityStatus.Enrolled
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), false)

    /** Whether an enrollment session is active */
    val isEnrolling: StateFlow<Boolean> = enrollmentState.map { state ->
        state is EnrollmentState.InProgress || state is EnrollmentState.SampleAccepted
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), false)

    /** Whether verification is in progress */
    val isVerifying: StateFlow<Boolean> = verificationState.map { state ->
        state is VerificationState.Unverified && state.reason == "Verifying..."
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), false)

    /** Unified owner identity state machine - single source of truth for "who is speaking" */
    val ownerIdentityState: StateFlow<OwnerIdentityState> = voiceIdentityRepository.ownerIdentityState

    /** Whether the owner is currently verified (high confidence) */
    val isOwnerVerified: StateFlow<Boolean> = ownerIdentityState.map { state ->
        state is OwnerIdentityState.VerifiedOwner
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), false)

    /** Current verification confidence if verified */
    val verificationConfidence: StateFlow<Float?> = ownerIdentityState.map { state ->
        when (state) {
            is OwnerIdentityState.VerifiedOwner -> state.confidence
            is OwnerIdentityState.LowConfidence -> state.confidence
            is OwnerIdentityState.UnknownSpeaker -> state.confidence
            else -> null
        }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), null)

    // ─── Public API ──────────────────────────────────────────────────────────

    /**
     * Fetch current voice identity status from backend.
     */
    fun fetchStatus() {
        viewModelScope.launch {
            voiceIdentityRepository.fetchVoiceIdentityStatus()
        }
    }

    /**
     * Start voice enrollment flow.
     * 
     * @param provider The verification provider to use (default: "android_default")
     * @return Session ID for the enrollment
     */
    suspend fun startEnrollment(provider: String = "android_default"): String {
        return voiceIdentityRepository.startEnrollment(provider)
    }

    /**
     * Submit a voice sample for enrollment.
     * 
     * @param audioBase64 Base64-encoded 16kHz 16-bit PCM mono audio
     */
    suspend fun submitEnrollmentSample(audioBase64: String): SampleResult {
        return voiceIdentityRepository.submitEnrollmentSample(
            sessionId = voiceIdentityRepository.getActiveSessionId() ?: throw IllegalStateException("No active enrollment session"),
            audioBase64 = audioBase64
        )
    }

    /**
     * Complete enrollment and generate speaker embedding.
     */
    suspend fun completeEnrollment(): EnrollmentResult {
        return voiceIdentityRepository.completeEnrollment(
            sessionId = voiceIdentityRepository.getActiveSessionId() ?: throw IllegalStateException("No active enrollment session")
        )
    }

    /**
     * Cancel the current enrollment session.
     */
    suspend fun cancelEnrollment() {
        voiceIdentityRepository.getActiveSessionId()?.let { sessionId ->
            voiceIdentityRepository.cancelEnrollment(sessionId)
        }
    }

    /**
     * Verify the current speaker against enrolled voice identity.
     * 
     * @param audioBase64 Base64-encoded 16kHz 16-bit PCM mono audio
     * @return VerificationResult with state and confidence
     */
    suspend fun verifySpeaker(audioBase64: String): VerificationResult {
        return voiceIdentityRepository.verifySpeaker(audioBase64)
    }

    /**
     * Delete voice identity (disable voice verification).
     */
    suspend fun deleteVoiceIdentity(): Boolean {
        return voiceIdentityRepository.deleteVoiceIdentity()
    }

    /**
     * Re-enroll voice identity (deletes existing and starts fresh).
     */
    suspend fun reEnroll(provider: String = "android_default"): String {
        return voiceIdentityRepository.reEnroll(provider)
    }

    /**
     * Capture and verify speaker for hands-free wake-word flow.
     * Captures a short verification sample and updates owner identity state.
     * 
     * @return OwnerIdentityState after verification
     */
    suspend fun captureAndVerifySpeaker(): OwnerIdentityState {
        return voiceIdentityRepository.captureAndVerifySpeaker()
    }

    /**
     * Check if an action is allowed given current identity state.
     * 
     * @param actionSensitivity Sensitivity of the action
     * @param actionName Human-readable action name
     * @return Policy decision
     */
    suspend fun checkActionAccess(actionSensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision {
        return voiceIdentityRepository.checkActionAccess(actionSensitivity, actionName)
    }

    /**
     * Invalidate the current verified owner session.
     */
    suspend fun invalidateVerifiedSession() {
        voiceIdentityRepository.invalidateVerifiedSession()
    }

    /** Current step-up authentication state */
    val stepUpAuthState: StateFlow<com.swara.ai.domain.auth.StepUpAuthState> = stepUpAuthManager.stepUpAuthState

    /**
     * Initiate step-up authentication for a sensitive action.
     * 
     * @param action The action requiring step-up
     * @param sessionId Backend step-up session ID
     * @return StepUpAuthResult
     */
    suspend fun performStepUpAuth(action: String, sessionId: String): com.swara.ai.domain.auth.StepUpAuthResult {
        return stepUpAuthManager.authenticate(action, sessionId)
    }

    /** Cancel any ongoing step-up authentication */
    fun cancelStepUpAuth() {
        stepUpAuthManager.cancel()
    }

    // ─── Data Classes ────────────────────────────────────────────────────────

    sealed interface EnrollmentProgress {
        object Idle : EnrollmentProgress
        data class InProgress(
            val samplesCollected: Int,
            val samplesRequired: Int,
            val currentQuality: Float?
        ) : EnrollmentProgress
        data class Completed(val status: VoiceIdentityStatus.Enrolled) : EnrollmentProgress
        data class Failed(val message: String) : EnrollmentProgress
        object Cancelled : EnrollmentProgress

        companion object {
            fun from(enrollment: EnrollmentState, status: VoiceIdentityStatus): EnrollmentProgress {
                return when (enrollment) {
                    is EnrollmentState.InProgress -> InProgress(
                        samplesCollected = enrollment.samplesCollected,
                        samplesRequired = enrollment.samplesRequired,
                        currentQuality = enrollment.currentSampleQuality
                    )
                    is EnrollmentState.SampleAccepted -> InProgress(
                        samplesCollected = enrollment.sampleIndex,
                        samplesRequired = enrollment.samplesRemaining + enrollment.sampleIndex,
                        currentQuality = enrollment.qualityScore
                    )
                    is EnrollmentState.Completed -> Completed(enrollment.voiceIdentityStatus)
                    is EnrollmentState.Failed -> Failed(enrollment.message)
                    is EnrollmentState.Cancelled -> Cancelled
                }
            }
        }
    }
}
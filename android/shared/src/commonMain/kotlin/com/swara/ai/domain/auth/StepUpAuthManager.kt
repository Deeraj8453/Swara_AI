package com.swara.ai.domain.auth

import kotlinx.coroutines.flow.StateFlow

/**
 * StepUpAuthManager.kt
 *
 * Interface for step-up authentication (biometric/PIN) for sensitive actions.
 * Platform-independent - shared between Android and iOS.
 */
interface StepUpAuthManager {

    /** Current step-up authentication state. */
    val stepUpAuthState: StateFlow<StepUpAuthState>

    /**
     * Initiate step-up authentication for a sensitive action.
     * 
     * @param action The action requiring step-up
     * @param sessionId Backend step-up session ID
     * @return StepUpAuthResult with success/failure
     */
    suspend fun authenticate(action: String, sessionId: String): StepUpAuthResult

    /** Cancel any ongoing authentication. */
    fun cancel()

    /** Release resources. */
    fun destroy()
}

// ─── Step-Up Auth State ────────────────────────────────────────────────────────

sealed interface StepUpAuthState {
    /** Ready to authenticate */
    object Idle : StepUpAuthState
    
    /** Authentication in progress (biometric prompt showing) */
    object Authenticating : StepUpAuthState
    
    /** Authentication succeeded */
    data class Succeeded(val action: String, val sessionId: String) : StepUpAuthState
    
    /** Authentication failed */
    data class Failed(val reason: String) : StepUpAuthState
    
    /** Authentication cancelled by user */
    object Cancelled : StepUpAuthState
    
    /** Error during authentication */
    data class Error(val message: String) : StepUpAuthState
}

data class StepUpAuthResult(
    val success: Boolean,
    val action: String,
    val sessionId: String,
    val message: String
)

// ─── Android Implementation ────────────────────────────────────────────────────

/**
 * Android implementation using BiometricPrompt.
 * Requires Android API 23+ (BiometricPrompt available from API 28, but we use androidx.biometric for backward compatibility).
 */
@Suppress("UNUSED_PARAMETER")
expect class AndroidStepUpAuthManager(
    context: android.content.Context
) : StepUpAuthManager
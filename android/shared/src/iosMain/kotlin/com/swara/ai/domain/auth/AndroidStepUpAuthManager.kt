package com.swara.ai.domain.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * iOS placeholder implementation of StepUpAuthManager.
 * Uses LocalAuthentication framework (Face ID / Touch ID / Passcode).
 */
actual class AndroidStepUpAuthManager(
    context: any // Platform-specific context placeholder
) : StepUpAuthManager {

    private val _stepUpAuthState = MutableStateFlow<StepUpAuthState>(StepUpAuthState.Idle)
    actual override val stepUpAuthState: StateFlow<StepUpAuthState> = _stepUpAuthState

    actual override suspend fun authenticate(action: String, sessionId: String): StepUpAuthResult {
        _stepUpAuthState.value = StepUpAuthState.Authenticating
        
        // TODO: Implement iOS LocalAuthentication
        // For now, return unavailable
        val result = StepUpAuthResult(
            success = false,
            action = action,
            sessionId = sessionId,
            message = "Step-up authentication not implemented on iOS yet"
        )
        _stepUpAuthState.value = StepUpAuthState.Error(result.message)
        return result
    }

    actual override fun cancel() {
        _stepUpAuthState.value = StepUpAuthState.Cancelled
    }

    actual override fun destroy() {
        cancel()
    }
}
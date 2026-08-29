package com.swara.ai.domain.auth

import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt as BiometricPromptCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * AndroidStepUpAuthManager.kt
 *
 * Android implementation of StepUpAuthManager using BiometricPrompt.
 * Uses androidx.biometric for API 23+ compatibility.
 */
@Suppress("UNUSED_PARAMETER")
actual class AndroidStepUpAuthManager(
    private val context: Context
) : StepUpAuthManager {

    companion object {
        private const val TAG = "StepUpAuthManager"
    }

    private val _stepUpAuthState = MutableStateFlow<StepUpAuthState>(StepUpAuthState.Idle)
    override val stepUpAuthState: StateFlow<StepUpAuthState> = _stepUpAuthState

    private var currentAuthCallback: BiometricPromptCompat.AuthenticationCallback? = null
    private var currentCancellationSignal: CancellationSignal? = null
    private var pendingDeferred: CompletableDeferred<StepUpAuthResult>? = null
    private var pendingAction: String = ""
    private var pendingSessionId: String = ""

    override suspend fun authenticate(action: String, sessionId: String): StepUpAuthResult = withContext(Dispatchers.Main) {
        pendingAction = action
        pendingSessionId = sessionId
        _stepUpAuthState.value = StepUpAuthState.Authenticating

        val deferred = CompletableDeferred<StepUpAuthResult>()
        pendingDeferred = deferred

        // Check if biometric authentication is available
        val biometricManager = BiometricManager.from(context)
        val canAuthenticate = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)

        if (canAuthenticate != BiometricManager.BIOMETRIC_SUCCESS) {
            val reason = when (canAuthenticate) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric hardware available"
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Biometric hardware unavailable"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "No biometric enrolled"
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "Security update required"
                BiometricManager.BIOMETRIC_ERROR_UNABLE_TO_PROCESS -> "Unable to process biometric"
                else -> "Biometric authentication not available (code: $canAuthenticate)"
            }
            Log.w(TAG, "Biometric auth not available: $reason")
            
            // Fall back to device credential (PIN/pattern/password)
            val deviceCredentialAvailable = biometricManager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
            if (!deviceCredentialAvailable) {
                val errorResult = StepUpAuthResult(
                    success = false,
                    action = action,
                    sessionId = sessionId,
                    message = "No authentication method available: $reason"
                )
                _stepUpAuthState.value = StepUpAuthState.Error(errorResult.message)
                return@withContext errorResult
            }
        }

        // Create BiometricPrompt
        val executor = ContextCompat.getMainExecutor(context)
        val callback = object : BiometricPromptCompat.AuthenticationCallback() {
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                val message = "Authentication error: $errString"
                Log.w(TAG, message)
                val result = StepUpAuthResult(
                    success = false,
                    action = pendingAction,
                    sessionId = pendingSessionId,
                    message = message
                )
                _stepUpAuthState.value = StepUpAuthState.Failed(message)
                pendingDeferred?.complete(result)
            }

            override fun onAuthenticationSucceeded(result: BiometricPromptCompat.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                val message = "Authentication succeeded"
                Log.d(TAG, message)
                val authResult = StepUpAuthResult(
                    success = true,
                    action = pendingAction,
                    sessionId = pendingSessionId,
                    message = message
                )
                _stepUpAuthState.value = StepUpAuthState.Succeeded(pendingAction, pendingSessionId)
                pendingDeferred?.complete(authResult)
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                val message = "Authentication failed - biometric not recognized"
                Log.w(TAG, message)
                val result = StepUpAuthResult(
                    success = false,
                    action = pendingAction,
                    sessionId = pendingSessionId,
                    message = message
                )
                _stepUpAuthState.value = StepUpAuthState.Failed(message)
                pendingDeferred?.complete(result)
            }
        }

        currentAuthCallback = callback

        // Build prompt
        val promptInfo = BiometricPromptCompat.PromptInfo.Builder()
            .setTitle("Verify Identity")
            .setSubtitle("Authenticate to perform '$action'")
            .setDescription("Use your biometric or device credential to confirm")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()

        val prompt = BiometricPromptCompat(
            (context as androidx.fragment.app.FragmentActivity),
            executor,
            callback
        )

        try {
            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show biometric prompt", e)
            val errorResult = StepUpAuthResult(
                success = false,
                action = action,
                sessionId = sessionId,
                message = "Failed to show authentication prompt: ${e.message}"
            )
            _stepUpAuthState.value = StepUpAuthState.Error(e.message ?: "Authentication prompt error")
            return@withContext errorResult
        }

        // Wait for result
        return@withContext deferred.await()
    }

    override fun cancel() {
        currentCancellationSignal?.cancel()
        currentAuthCallback = null
        _stepUpAuthState.value = StepUpAuthState.Cancelled
        pendingDeferred?.complete(StepUpAuthResult(
            success = false,
            action = pendingAction,
            sessionId = pendingSessionId,
            message = "Authentication cancelled"
        ))
    }

    override fun destroy() {
        cancel()
    }
}
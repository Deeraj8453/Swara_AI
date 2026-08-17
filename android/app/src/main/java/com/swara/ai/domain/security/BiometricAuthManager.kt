package com.swara.ai.domain.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** Result of a biometric authentication attempt. */
sealed class BiometricResult {
    object Success : BiometricResult()
    data class Error(val code: Int, val message: String) : BiometricResult()
    object Failed : BiometricResult()   // wrong fingerprint / face
    object NotAvailable : BiometricResult()
    object NotEnrolled : BiometricResult()
}

/**
 * Phase 47 — BiometricAuthManager
 *
 * Wraps the AndroidX [BiometricPrompt] API into a clean suspend function,
 * eliminating callback boilerplate from the call site.
 *
 * Supports BIOMETRIC_STRONG (fingerprint / face) with DEVICE_CREDENTIAL
 * (PIN/pattern/password) as fallback.
 */
@Singleton
class BiometricAuthManager @Inject constructor() {

    /** Check whether biometric authentication is available on this device. */
    fun isAvailable(context: Context): Boolean {
        val bm = BiometricManager.from(context)
        return bm.canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS
    }

    /**
     * Launch biometric authentication from a [FragmentActivity].
     *
     * Suspend until the user completes, cancels, or an error occurs.
     */
    suspend fun authenticate(
        activity: FragmentActivity,
        title: String = "Authenticate to continue",
        subtitle: String = "Use your fingerprint, face, or PIN",
        negativeButtonText: String = "Cancel"
    ): BiometricResult {
        val bm = BiometricManager.from(activity)
        return when (bm.canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricResult.NotEnrolled
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricResult.NotAvailable
            else -> awaitPrompt(activity, title, subtitle, negativeButtonText)
        }
    }

    private suspend fun awaitPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String
    ): BiometricResult = suspendCancellableCoroutine { cont ->
        val executor = ContextCompat.getMainExecutor(activity)

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (cont.isActive) cont.resume(BiometricResult.Success)
            }

            override fun onAuthenticationFailed() {
                // Do not resume — the prompt remains open for retry
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (cont.isActive) cont.resume(BiometricResult.Error(errorCode, errString.toString()))
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()

        prompt.authenticate(promptInfo)

        cont.invokeOnCancellation { prompt.cancelAuthentication() }
    }
}

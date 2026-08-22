package com.swara.ai.domain.security

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * IntegrityChecker.kt
 */
class IntegrityChecker () {

    companion object {
        // TODO: Replace with your actual GCP project number (found in Cloud Console)
        private const val CLOUD_PROJECT_NUMBER = 0L
    }

    data class IntegrityToken(val token: String)

    sealed class IntegrityResult {
        data class Success(val token: IntegrityToken) : IntegrityResult()
        data class Error(val reason: String) : IntegrityResult()
        object Unavailable : IntegrityResult()
    }

    /**
     * Requests an integrity token bound to [requestHash].
     *
     * [requestHash] should be a SHA-256 digest of the current request payload
     * to bind the token to a specific server action (replay protection).
     */
    suspend fun requestToken(context: Context, requestHash: String): IntegrityResult {
        if (CLOUD_PROJECT_NUMBER == 0L) {
            // Not yet configured — return graceful unavailable
            return IntegrityResult.Unavailable
        }
        return try {
            val token = awaitIntegrityToken(context, requestHash)
            IntegrityResult.Success(IntegrityToken(token))
        } catch (e: Exception) {
            IntegrityResult.Error(e.message ?: "Unknown error")
        }
    }

    private suspend fun awaitIntegrityToken(context: Context, requestHash: String): String =
        suspendCancellableCoroutine { cont ->
            val integrityManager = IntegrityManagerFactory.create(context)
            val request = IntegrityTokenRequest.builder()
                .setNonce(requestHash)
                .setCloudProjectNumber(CLOUD_PROJECT_NUMBER)
                .build()

            val task = integrityManager.requestIntegrityToken(request)
            task.addOnSuccessListener { response: com.google.android.play.core.integrity.IntegrityTokenResponse ->
                if (cont.isActive) cont.resume(response.token())
            }
            task.addOnFailureListener { exception: Exception ->
                if (cont.isActive) cont.resumeWithException(exception)
            }
        }
}

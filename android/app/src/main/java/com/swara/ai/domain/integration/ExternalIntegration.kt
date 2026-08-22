package com.swara.ai.domain.integration

import android.content.Intent
import kotlinx.coroutines.flow.Flow

/**
 * Base interface for all third-party integrations (OAuth).
 */
interface ExternalIntegration {
    val serviceId: String
    val serviceName: String

    /** 
     * Returns true if we have a valid access token or a refresh token that can 
     * be used to get a new access token.
     */
    fun isAuthenticated(): Boolean

    /**
     * Returns an Intent that can be launched by an Activity to start the OAuth flow.
     * (E.g., opening a browser or the native app for authorization).
     */
    fun getAuthIntent(): Intent

    /**
     * Processes the result of the [getAuthIntent] after the user returns to Swara.
     * Extracts tokens and saves them using [OAuthTokenManager].
     */
    suspend fun handleAuthResult(intent: Intent): Result<Unit>

    /**
     * Deletes tokens from the device and attempts to revoke them on the remote server.
     */
    suspend fun disconnect()
}

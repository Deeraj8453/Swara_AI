package com.swara.ai.domain.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.swara.ai.domain.security.OAuthTokenManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GoogleWorkspaceIntegration (
    @ApplicationContext private val context: Context,
    private val tokenManager: OAuthTokenManager
) : ExternalIntegration {

    companion object {
        const val ID = "google_workspace"
        // TODO: Replace with real Client ID from Google Cloud Console
        private const val CLIENT_ID = "STUB_CLIENT_ID"
        private const val REDIRECT_URI = "com.swara.ai://oauth2callback"
        
        // Scopes
        private const val SCOPE_GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
        private const val SCOPE_GMAIL_SEND = "https://www.googleapis.com/auth/gmail.send"
        private const val SCOPE_CALENDAR = "https://www.googleapis.com/auth/calendar"
        private const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"
    }

    override val serviceId = ID
    override val serviceName = "Google Workspace"

    override fun isAuthenticated(): Boolean {
        // Technically we should also check if we have a refresh token, but for now
        // we'll just check if there's any token data stored.
        return tokenManager.getTokens(serviceId) != null
    }

    override fun getAuthIntent(): Intent {
        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "\$SCOPE_GMAIL_READONLY \$SCOPE_GMAIL_SEND \$SCOPE_CALENDAR \$SCOPE_DRIVE_READONLY")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()
            
        return Intent(Intent.ACTION_VIEW, authUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override suspend fun handleAuthResult(intent: Intent): Result<Unit> = withContext(Dispatchers.IO) {
        val uri = intent.data ?: return@withContext Result.failure(Exception("No data in intent"))
        val code = uri.getQueryParameter("code")
        
        if (code != null) {
            // TODO: Exchange authorization code for access and refresh tokens via POST to https://oauth2.googleapis.com/token
            // For now, we stub the save.
            tokenManager.saveTokens(
                serviceId = serviceId,
                accessToken = "STUB_ACCESS_TOKEN",
                refreshToken = "STUB_REFRESH_TOKEN",
                expiresInSecs = 3600
            )
            Result.success(Unit)
        } else {
            val error = uri.getQueryParameter("error") ?: "Unknown OAuth error"
            Result.failure(Exception(error))
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        val tokens = tokenManager.getTokens(serviceId)
        if (tokens != null) {
            // TODO: Call Google revocation endpoint: https://oauth2.googleapis.com/revoke?token=${tokens.accessToken}
        }
        tokenManager.clearTokens(serviceId)
    }

    /**
     * Helper for agents to get a valid token before making API calls.
     */
    suspend fun getValidAccessToken(): String? {
        if (!isAuthenticated()) return null
        
        if (!tokenManager.hasValidAccessToken(serviceId)) {
            // TODO: Use refresh token to get a new access token
            // tokenManager.saveTokens(...)
        }
        
        return tokenManager.getTokens(serviceId)?.accessToken
    }
}

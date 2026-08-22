package com.swara.ai.domain.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.swara.ai.domain.security.OAuthTokenManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SpotifyIntegration (
    @ApplicationContext private val context: Context,
    private val tokenManager: OAuthTokenManager
) : ExternalIntegration {

    companion object {
        const val ID = "spotify"
        // TODO: Replace with real Client ID from Spotify Developer Dashboard
        private const val CLIENT_ID = "STUB_CLIENT_ID"
        private const val REDIRECT_URI = "com.swara.ai://spotify-auth-callback"
        
        // Scopes
        private const val SCOPE_USER_MODIFY_PLAYBACK = "user-modify-playback-state"
        private const val SCOPE_USER_READ_PLAYBACK = "user-read-playback-state"
        private const val SCOPE_PLAYLIST_READ = "playlist-read-private"
    }

    override val serviceId = ID
    override val serviceName = "Spotify"

    override fun isAuthenticated(): Boolean {
        return tokenManager.getTokens(serviceId) != null
    }

    override fun getAuthIntent(): Intent {
        // Implementation using Spotify PKCE flow
        val authUri = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", "STUB_CODE_CHALLENGE") // Requires generating SHA256 of a random string
            .appendQueryParameter("scope", "\$SCOPE_USER_MODIFY_PLAYBACK \$SCOPE_USER_READ_PLAYBACK \$SCOPE_PLAYLIST_READ")
            .build()
            
        return Intent(Intent.ACTION_VIEW, authUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override suspend fun handleAuthResult(intent: Intent): Result<Unit> = withContext(Dispatchers.IO) {
        val uri = intent.data ?: return@withContext Result.failure(Exception("No data in intent"))
        val code = uri.getQueryParameter("code")
        
        if (code != null) {
            // TODO: Exchange code for tokens via https://accounts.spotify.com/api/token
            tokenManager.saveTokens(
                serviceId = serviceId,
                accessToken = "STUB_SPOTIFY_ACCESS",
                refreshToken = "STUB_SPOTIFY_REFRESH",
                expiresInSecs = 3600
            )
            Result.success(Unit)
        } else {
            val error = uri.getQueryParameter("error") ?: "Unknown OAuth error"
            Result.failure(Exception(error))
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        tokenManager.clearTokens(serviceId)
    }
    
    suspend fun getValidAccessToken(): String? {
        if (!isAuthenticated()) return null
        
        if (!tokenManager.hasValidAccessToken(serviceId)) {
            // TODO: Use refresh token to get a new access token
        }
        
        return tokenManager.getTokens(serviceId)?.accessToken
    }
}

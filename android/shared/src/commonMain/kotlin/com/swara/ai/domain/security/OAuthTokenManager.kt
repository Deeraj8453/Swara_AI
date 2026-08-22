package com.swara.ai.domain.security

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Phase 57 — OAuth Token Manager
 * 
 * Securely stores OAuth Access and Refresh tokens using [KeystoreManager].
 * Encrypted tokens are saved in SharedPreferences.
 */
class OAuthTokenManager (
    @ApplicationContext private val context: Context,
    private val keystoreManager: KeystoreManager
) {
    companion object {
        private const val PREFS_NAME = "oauth_secure_prefs"
        private const val KEY_ALIAS_OAUTH = "swara_oauth_key"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class TokenPair(
        val accessToken: String,
        val refreshToken: String?,
        val expirationTimeMs: Long
    )

    /**
     * Securely stores tokens for a specific [serviceId] (e.g. "google", "spotify").
     */
    fun saveTokens(serviceId: String, accessToken: String, refreshToken: String?, expiresInSecs: Long) {
        val expirationTimeMs = System.currentTimeMillis() + (expiresInSecs * 1000)
        
        val encryptedAccess = encrypt(accessToken)
        val encryptedRefresh = refreshToken?.let { encrypt(it) }

        prefs.edit().apply {
            putString("${serviceId}_access", encryptedAccess)
            if (encryptedRefresh != null) putString("${serviceId}_refresh", encryptedRefresh)
            putLong("${serviceId}_expires", expirationTimeMs)
            apply()
        }
    }

    /**
     * Retrieves valid tokens. Returns null if missing.
     * Note: Does not automatically refresh if expired. That logic belongs in the Integration layer.
     */
    fun getTokens(serviceId: String): TokenPair? {
        val encryptedAccess = prefs.getString("${serviceId}_access", null) ?: return null
        val encryptedRefresh = prefs.getString("${serviceId}_refresh", null)
        val expires = prefs.getLong("${serviceId}_expires", 0L)

        val accessToken = decrypt(encryptedAccess) ?: return null
        val refreshToken = encryptedRefresh?.let { decrypt(it) }

        return TokenPair(accessToken, refreshToken, expires)
    }

    /**
     * Checks if we have a valid (unexpired) access token for the service.
     */
    fun hasValidAccessToken(serviceId: String): Boolean {
        val tokens = getTokens(serviceId) ?: return false
        // Add a 5 minute buffer for expiration
        return tokens.expirationTimeMs > (System.currentTimeMillis() + 300000)
    }

    /**
     * Revokes tokens for a service.
     */
    fun clearTokens(serviceId: String) {
        prefs.edit().apply {
            remove("${serviceId}_access")
            remove("${serviceId}_refresh")
            remove("${serviceId}_expires")
            apply()
        }
    }

    private fun encrypt(data: String): String {
        val encryptedBytes = keystoreManager.encryptString(data, KEY_ALIAS_OAUTH)
        return Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
    }

    private fun decrypt(base64Data: String): String? {
        return try {
            val encryptedBytes = Base64.decode(base64Data, Base64.NO_WRAP)
            keystoreManager.decryptToString(encryptedBytes, KEY_ALIAS_OAUTH)
        } catch (e: Exception) {
            null
        }
    }
}

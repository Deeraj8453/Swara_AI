package com.swara.ai.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * TokenStore.kt
 *
 * Secure storage for JWT access and refresh tokens using EncryptedSharedPreferences
 * (AES-256 GCM via Android Keystore).
 *
 * SECURITY RULES:
 * - Token values are NEVER logged.
 * - Tokens are stored only in EncryptedSharedPreferences — never in plain SharedPreferences.
 * - Keys are derived from the Android Keystore — not from user credentials.
 */
class TokenStore(private val context: Context) {

    companion object {
        private const val FILE_NAME = "swara_tokens"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
    }

    private val prefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    suspend fun saveTokens(accessToken: String, refreshToken: String) =
        withContext(Dispatchers.IO) {
            prefs.edit()
                .putString(KEY_ACCESS_TOKEN, accessToken)
                .putString(KEY_REFRESH_TOKEN, refreshToken)
                .apply()
        }

    suspend fun getAccessToken(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_ACCESS_TOKEN, null)
    }

    suspend fun getRefreshToken(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_REFRESH_TOKEN, null)
    }

    suspend fun clearTokens() = withContext(Dispatchers.IO) {
        prefs.edit().clear().apply()
    }

    suspend fun hasTokens(): Boolean = getAccessToken() != null
}

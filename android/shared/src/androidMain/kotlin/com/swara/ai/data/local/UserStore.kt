package com.swara.ai.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * UserStore.kt
 *
 * Secure storage for current user identity using EncryptedSharedPreferences.
 * Stores user ID and email for local database scoping.
 */
class UserStore(private val context: Context) {

    companion object {
        private const val FILE_NAME = "swara_user"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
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

    suspend fun saveUser(userId: Long, email: String, name: String?) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putLong(KEY_USER_ID, userId)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_NAME, name ?: "")
            .apply()
    }

    suspend fun getUserId(): Long? = withContext(Dispatchers.IO) {
        val id = prefs.getLong(KEY_USER_ID, -1L)
        if (id == -1L) null else id
    }

    suspend fun getUserEmail(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_USER_EMAIL, null)
    }

    suspend fun getUserName(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_USER_NAME, null)
    }

    suspend fun clearUser() = withContext(Dispatchers.IO) {
        prefs.edit().clear().apply()
    }

    suspend fun hasUser(): Boolean = getUserId() != null
}
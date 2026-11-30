package com.swara.ai.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

/**
 * UserStore.kt
 *
 * Secure storage for current user identity using EncryptedSharedPreferences.
 * Stores both server UUID string and deterministic Long localRoomId for Room FK scoping.
 */
class UserStore(private val context: Context) {

    companion object {
        private const val FILE_NAME = "swara_user"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_UUID = "user_uuid"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_PREFERRED_LANG = "user_preferred_language"
        private const val KEY_TIMEZONE = "user_timezone"

        fun stableLongIdFromSeed(seed: String): Long {
            val uuid = UUID.nameUUIDFromBytes(seed.trim().lowercase().toByteArray(Charsets.UTF_8))
            val raw = abs(uuid.mostSignificantBits)
            return if (raw == 0L || raw == -1L) 1L else raw
        }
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

    suspend fun saveUserProfile(
        uuid: String,
        email: String,
        name: String?,
        preferredLanguage: String = "en-US",
        timezone: String = "Asia/Kolkata"
    ) = withContext(Dispatchers.IO) {
        val numericId = stableLongIdFromSeed(uuid.ifBlank { email })
        prefs.edit()
            .putLong(KEY_USER_ID, numericId)
            .putString(KEY_USER_UUID, uuid)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_NAME, name ?: "")
            .putString(KEY_PREFERRED_LANG, preferredLanguage)
            .putString(KEY_TIMEZONE, timezone)
            .apply()
    }

    suspend fun getUserId(): Long? = withContext(Dispatchers.IO) {
        val id = prefs.getLong(KEY_USER_ID, -1L)
        if (id == -1L) null else id
    }

    suspend fun getUserUuid(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_USER_UUID, null)?.takeIf { it.isNotBlank() }
    }

    suspend fun getUserEmail(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_USER_EMAIL, null)
    }

    suspend fun getUserName(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_USER_NAME, null)
    }

    suspend fun getPreferredLanguage(): String = withContext(Dispatchers.IO) {
        prefs.getString(KEY_PREFERRED_LANG, "en-US") ?: "en-US"
    }

    suspend fun getTimezone(): String = withContext(Dispatchers.IO) {
        prefs.getString(KEY_TIMEZONE, "Asia/Kolkata") ?: "Asia/Kolkata"
    }

    suspend fun clearUser() = withContext(Dispatchers.IO) {
        prefs.edit().clear().apply()
    }

    suspend fun hasUser(): Boolean = getUserId() != null
}

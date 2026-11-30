package com.swara.ai.data.local

import android.content.Context
import android.content.SharedPreferences
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.TimeZone

class SettingsRepositoryImpl(
    context: Context,
    private val defaultBackendBaseUrl: String = "http://10.0.2.2:8000"
) : SettingsRepository {

    private val prefs: SharedPreferences = context.getSharedPreferences("swara_settings", Context.MODE_PRIVATE)

    companion object {
        const val KEY_LANG = "pref_language"
        const val KEY_AUTO_DETECT = "pref_auto_detect"
        const val KEY_SPEECH_RATE = "pref_speech_rate"
        const val KEY_VOICE_PITCH = "pref_voice_pitch"
        const val KEY_WAKE_WORD_ENABLED = "pref_wake_word_enabled"
        const val KEY_WAKE_WORD_SENSITIVITY = "pref_wake_word_sensitivity"
        const val KEY_WS_URL = "pref_ws_url"
        const val KEY_BACKEND_BASE_URL = "pref_backend_base_url"
        const val KEY_TTS_ENABLED = "pref_tts_enabled"
        const val KEY_USER_TIMEZONE = "pref_user_timezone"
        const val KEY_MEMORY_CONSENT = "pref_memory_consent"
        const val KEY_ACTIVE_PERSONA = "pref_active_persona"

        fun deriveWebSocketUrl(httpBaseUrl: String): String {
            val clean = httpBaseUrl.trim().trimEnd('/')
            val wsBase = when {
                clean.startsWith("https://", ignoreCase = true) -> "wss://" + clean.removePrefix("https://")
                clean.startsWith("http://", ignoreCase = true) -> "ws://" + clean.removePrefix("http://")
                clean.startsWith("ws://", ignoreCase = true) || clean.startsWith("wss://", ignoreCase = true) -> clean
                else -> "ws://$clean"
            }
            return if (wsBase.endsWith("/api/v1/chat/ws/stream")) {
                wsBase
            } else {
                "$wsBase/api/v1/chat/ws/stream"
            }
        }
    }

    override fun getPreferredLanguage(): Flow<String> = getFlowForKey(KEY_LANG) {
        prefs.getString(KEY_LANG, "en-US") ?: "en-US"
    }

    override suspend fun setPreferredLanguage(language: String) {
        prefs.edit().putString(KEY_LANG, language).apply()
    }

    override fun getAutoDetectLanguage(): Flow<Boolean> = getFlowForKey(KEY_AUTO_DETECT) {
        prefs.getBoolean(KEY_AUTO_DETECT, true)
    }

    override suspend fun setAutoDetectLanguage(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DETECT, enabled).apply()
    }

    override fun getSpeechRate(): Flow<Float> = getFlowForKey(KEY_SPEECH_RATE) {
        prefs.getFloat(KEY_SPEECH_RATE, 1.0f)
    }

    override suspend fun setSpeechRate(rate: Float) {
        prefs.edit().putFloat(KEY_SPEECH_RATE, rate).apply()
    }

    override fun getVoicePitch(): Flow<Float> = getFlowForKey(KEY_VOICE_PITCH) {
        prefs.getFloat(KEY_VOICE_PITCH, 1.0f)
    }

    override suspend fun setVoicePitch(pitch: Float) {
        prefs.edit().putFloat(KEY_VOICE_PITCH, pitch).apply()
    }

    override fun getWakeWordEnabled(): Flow<Boolean> = getFlowForKey(KEY_WAKE_WORD_ENABLED) {
        prefs.getBoolean(KEY_WAKE_WORD_ENABLED, false)
    }

    override suspend fun setWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()
    }

    override fun getWakeWordSensitivity(): Flow<Float> = getFlowForKey(KEY_WAKE_WORD_SENSITIVITY) {
        prefs.getFloat(KEY_WAKE_WORD_SENSITIVITY, 0.75f)
    }

    override suspend fun setWakeWordSensitivity(sensitivity: Float) {
        prefs.edit().putFloat(KEY_WAKE_WORD_SENSITIVITY, sensitivity).apply()
    }

    override fun getWebSocketUrl(): Flow<String> = getFlowForKey(KEY_WS_URL, KEY_BACKEND_BASE_URL) {
        val explicit = prefs.getString(KEY_WS_URL, null)
        if (!explicit.isNullOrBlank()) {
            // Migrate legacy localhost:8000 default if user never customized URL
            if (explicit == "ws://localhost:8000/api/v1/chat/ws/stream") {
                deriveWebSocketUrl(getCurrentBackendBaseUrl())
            } else {
                deriveWebSocketUrl(explicit)
            }
        } else {
            deriveWebSocketUrl(getCurrentBackendBaseUrl())
        }
    }

    override suspend fun setWebSocketUrl(url: String) {
        prefs.edit().putString(KEY_WS_URL, deriveWebSocketUrl(url)).apply()
    }

    override fun getBackendBaseUrl(): Flow<String> = getFlowForKey(KEY_BACKEND_BASE_URL) {
        getCurrentBackendBaseUrl()
    }

    override suspend fun setBackendBaseUrl(url: String) {
        val cleaned = url.trim().trimEnd('/')
        if (cleaned.isNotEmpty()) {
            prefs.edit()
                .putString(KEY_BACKEND_BASE_URL, cleaned)
                .putString(KEY_WS_URL, deriveWebSocketUrl(cleaned))
                .apply()
        }
    }

    override fun getCurrentBackendBaseUrl(): String {
        return (prefs.getString(KEY_BACKEND_BASE_URL, null) ?: defaultBackendBaseUrl).trimEnd('/')
    }

    override fun getTtsEnabled(): Flow<Boolean> = getFlowForKey(KEY_TTS_ENABLED) {
        prefs.getBoolean(KEY_TTS_ENABLED, true)
    }

    override suspend fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
    }

    override fun getUserTimezone(): Flow<String> = getFlowForKey(KEY_USER_TIMEZONE) {
        prefs.getString(KEY_USER_TIMEZONE, null) ?: TimeZone.getDefault().id.ifBlank { "Asia/Kolkata" }
    }

    override suspend fun setUserTimezone(timezone: String) {
        prefs.edit().putString(KEY_USER_TIMEZONE, timezone.ifBlank { "Asia/Kolkata" }).apply()
    }

    override fun getSaveMemoryConsent(): Flow<Boolean> = getFlowForKey(KEY_MEMORY_CONSENT) {
        prefs.getBoolean(KEY_MEMORY_CONSENT, true)
    }

    override suspend fun setSaveMemoryConsent(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MEMORY_CONSENT, enabled).apply()
    }

    override fun getActivePersonaId(): Flow<String> = getFlowForKey(KEY_ACTIVE_PERSONA) {
        prefs.getString(KEY_ACTIVE_PERSONA, "default") ?: "default"
    }

    override suspend fun setActivePersonaId(id: String) {
        prefs.edit().putString(KEY_ACTIVE_PERSONA, id).apply()
    }

    private fun <T> getFlowForKey(vararg keys: String, getValue: () -> T): Flow<T> = callbackFlow {
        trySend(getValue())

        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey != null && keys.contains(changedKey)) {
                trySend(getValue())
            }
        }

        prefs.registerOnSharedPreferenceChangeListener(listener)

        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
}

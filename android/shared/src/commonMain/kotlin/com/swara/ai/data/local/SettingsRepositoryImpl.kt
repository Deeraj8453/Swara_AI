package com.swara.ai.data.local

import android.content.Context
import android.content.SharedPreferences
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import dagger.hilt.android.qualifiers.ApplicationContext

class SettingsRepositoryImpl (
    @ApplicationContext context: Context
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
        const val KEY_ACTIVE_PERSONA = "pref_active_persona"
        const val DEFAULT_WS_URL = "ws://localhost:8000/api/v1/chat/ws/stream"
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

    override fun getWebSocketUrl(): Flow<String> = getFlowForKey(KEY_WS_URL) {
        prefs.getString(KEY_WS_URL, DEFAULT_WS_URL) ?: DEFAULT_WS_URL
    }

    override suspend fun setWebSocketUrl(url: String) {
        prefs.edit().putString(KEY_WS_URL, url).apply()
    }

    override fun getActivePersonaId(): Flow<String> = getFlowForKey(KEY_ACTIVE_PERSONA) {
        prefs.getString(KEY_ACTIVE_PERSONA, "default") ?: "default"
    }

    override suspend fun setActivePersonaId(id: String) {
        prefs.edit().putString(KEY_ACTIVE_PERSONA, id).apply()
    }

    private fun <T> getFlowForKey(key: String, getValue: () -> T): Flow<T> = callbackFlow {
        // Emit initial value
        trySend(getValue())

        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == key) {
                trySend(getValue())
            }
        }
        
        prefs.registerOnSharedPreferenceChangeListener(listener)
        
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
}

package com.swara.ai.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface SettingsRepository {
    fun getPreferredLanguage(): Flow<String>
    suspend fun setPreferredLanguage(language: String)

    fun getAutoDetectLanguage(): Flow<Boolean>
    suspend fun setAutoDetectLanguage(enabled: Boolean)

    fun getSpeechRate(): Flow<Float>
    suspend fun setSpeechRate(rate: Float)

    fun getVoicePitch(): Flow<Float>
    suspend fun setVoicePitch(pitch: Float)

    fun getWakeWordEnabled(): Flow<Boolean>
    suspend fun setWakeWordEnabled(enabled: Boolean)

    fun getWakeWordSensitivity(): Flow<Float>
    suspend fun setWakeWordSensitivity(sensitivity: Float)

    fun getWebSocketUrl(): Flow<String>
    suspend fun setWebSocketUrl(url: String)

    // Backend HTTP base URL (used by REST & derived for WebSocket)
    fun getBackendBaseUrl(): Flow<String> = flowOf("http://10.0.2.2:8000")
    suspend fun setBackendBaseUrl(url: String) {}
    fun getCurrentBackendBaseUrl(): String = "http://10.0.2.2:8000"

    // Spoken response toggle & user preferences
    fun getTtsEnabled(): Flow<Boolean> = flowOf(true)
    suspend fun setTtsEnabled(enabled: Boolean) {}

    fun getUserTimezone(): Flow<String> = flowOf("Asia/Kolkata")
    suspend fun setUserTimezone(timezone: String) {}

    fun getSaveMemoryConsent(): Flow<Boolean> = flowOf(true)
    suspend fun setSaveMemoryConsent(enabled: Boolean) {}

    // Persona
    fun getActivePersonaId(): Flow<String>
    suspend fun setActivePersonaId(id: String)
}

package com.swara.ai.domain.repository

import kotlinx.coroutines.flow.Flow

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
    
    // Phase 58: Persona
    fun getActivePersonaId(): Flow<String>
    suspend fun setActivePersonaId(id: String)
}

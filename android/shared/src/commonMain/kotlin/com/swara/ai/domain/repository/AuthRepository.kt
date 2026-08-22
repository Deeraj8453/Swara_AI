package com.swara.ai.domain.repository

import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    suspend fun login(email: String, password: String): Result<String>
    fun getAuthToken(): Flow<String?>
    suspend fun logout()
}

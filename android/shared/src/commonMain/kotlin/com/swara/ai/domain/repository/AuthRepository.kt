package com.swara.ai.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * AuthRepository.kt
 *
 * Contract for authentication operations.
 * All token management is handled internally — callers never receive raw tokens.
 */
interface AuthRepository {
    /** Login with email/password. Returns Unit on success, error on failure. */
    suspend fun login(email: String, password: String): Result<Unit>

    /** Register a new account. */
    suspend fun register(email: String, password: String, fullName: String): Result<Unit>

    /** Silently refresh the access token using the stored refresh token. */
    suspend fun refreshToken(): Result<Unit>

    /** Revoke both tokens and clear local storage. */
    suspend fun logout()

    /** Emits true when a valid access token is present. */
    val isAuthenticated: Flow<Boolean>

    /**
     * Returns the current access token for use in Authorization headers / WS query params.
     * Returns null if not authenticated.
     * Internal use only — never log or expose the returned value.
     */
    suspend fun getAccessToken(): String?
}

package com.swara.ai.domain.repository

import kotlinx.coroutines.flow.Flow

data class BackendHealth(
    val reachable: Boolean,
    val mode: String = "unknown",
    val aiConfigured: Boolean = false,
    val message: String = ""
)

data class UserProfileDto(
    val id: String,
    val email: String,
    val fullName: String?,
    val preferredLanguage: String,
    val timezone: String
)

/**
 * AuthRepository.kt
 *
 * Contract for authentication and user-profile operations.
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

    /** Validate or refresh stored session cleanly on startup without dropping offline tokens. */
    suspend fun validateSession(): Result<Boolean> = Result.success(true)

    /** Check backend /api/v1/health reachability and mode. */
    suspend fun checkHealth(): Result<BackendHealth> =
        Result.success(BackendHealth(reachable = false))

    /** Fetch authenticated user profile from /api/v1/users/me. */
    suspend fun fetchCurrentUser(): Result<UserProfileDto> =
        Result.failure(Exception("Not implemented"))

    /** Update user preferences/name via PATCH /api/v1/users/me. */
    suspend fun updateUserProfile(
        fullName: String? = null,
        preferredLanguage: String? = null,
        timezone: String? = null
    ): Result<UserProfileDto> = Result.failure(Exception("Not implemented"))

    /** Delete the authenticated account via DELETE /api/v1/users/me and log out. */
    suspend fun deleteAccount(): Result<Unit> = Result.failure(Exception("Not implemented"))
}

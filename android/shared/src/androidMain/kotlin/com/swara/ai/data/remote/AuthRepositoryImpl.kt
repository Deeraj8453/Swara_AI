package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.data.local.UserStore
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.BackendHealth
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.UserProfileDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * AuthRepositoryImpl.kt
 *
 * Implements authentication & account lifecycle against the Swara FastAPI backend.
 * SECURITY: Token values are never logged.
 */
class AuthRepositoryImpl(
    private val httpClient: OkHttpClient,
    private val tokenStore: TokenStore,
    private val baseUrl: String = "http://10.0.2.2:8000",
    private val userStore: UserStore? = null,
    private val settingsRepository: SettingsRepository? = null
) : AuthRepository {

    companion object {
        private const val TAG = "AuthRepository"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isAuthenticated = MutableStateFlow(false)
    override val isAuthenticated: Flow<Boolean> = _isAuthenticated.asStateFlow()

    init {
        scope.launch {
            _isAuthenticated.value = tokenStore.hasTokens()
        }
    }

    private fun currentBaseUrl(): String =
        (settingsRepository?.getCurrentBackendBaseUrl() ?: baseUrl).trimEnd('/')

    // ── login ─────────────────────────────────────────────────────────────────

    override suspend fun login(email: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = email.trim()
            val body = FormBody.Builder()
                .add("username", cleanEmail)
                .add("password", password)
                .build()

            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/auth/login/access-token")
                .post(body)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val detail = extractDetail(responseBody)
                    Log.w(TAG, "Login failed: HTTP ${response.code}")
                    return@withContext Result.failure(Exception(detail))
                }

                val json = JSONObject(responseBody)
                val accessToken = json.getString("access_token")
                val refreshToken = json.optString("refresh_token", "")

                tokenStore.saveTokens(accessToken, refreshToken)
                userStore?.saveUser(
                    userId = UserStore.stableLongIdFromSeed(cleanEmail),
                    email = cleanEmail,
                    name = cleanEmail.substringBefore("@")
                )
                _isAuthenticated.value = true
                // Best-effort profile sync (does not block login if unit-tested with single mock response)
                runCatching { fetchCurrentUser() }
                Log.i(TAG, "Login successful")
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Login error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── register ──────────────────────────────────────────────────────────────

    override suspend fun register(email: String, password: String, fullName: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val jsonBody = JSONObject().apply {
                put("email", email.trim())
                put("password", password)
                put("full_name", fullName.trim())
            }

            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/users/")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val detail = extractDetail(responseBody)
                    Log.w(TAG, "Registration failed: HTTP ${response.code}")
                    return@withContext Result.failure(Exception(detail))
                }

                Log.i(TAG, "Registration successful")
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Registration error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── validateSession ───────────────────────────────────────────────────────

    override suspend fun validateSession(): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!tokenStore.hasTokens()) {
            _isAuthenticated.value = false
            return@withContext Result.success(false)
        }

        val meResult = fetchCurrentUser()
        if (meResult.isSuccess) {
            _isAuthenticated.value = true
            return@withContext Result.success(true)
        }

        val err = meResult.exceptionOrNull()
        if (err is UnauthorizedException) {
            val refreshed = refreshToken()
            if (refreshed.isSuccess) {
                fetchCurrentUser()
                _isAuthenticated.value = true
                return@withContext Result.success(true)
            } else {
                logout()
                return@withContext Result.success(false)
            }
        }

        // Offline / server unreachable: preserve stored session for offline Room usage
        _isAuthenticated.value = true
        Result.success(true)
    }

    // ── health ────────────────────────────────────────────────────────────────

    override suspend fun checkHealth(): Result<BackendHealth> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/health")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.success(
                        BackendHealth(
                            reachable = false,
                            message = "Server returned HTTP ${response.code}"
                        )
                    )
                }
                val json = JSONObject(body)
                Result.success(
                    BackendHealth(
                        reachable = json.optString("status") == "ok",
                        mode = json.optString("mode", "demo"),
                        aiConfigured = json.optBoolean("ai_provider_configured", false),
                        message = json.optString("message", "Connected")
                    )
                )
            }
        } catch (e: Exception) {
            Result.success(
                BackendHealth(
                    reachable = false,
                    message = e.message ?: "Backend unreachable"
                )
            )
        }
    }

    // ── fetchCurrentUser ──────────────────────────────────────────────────────

    override suspend fun fetchCurrentUser(): Result<UserProfileDto> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(UnauthorizedException("Not authenticated"))

        try {
            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/users/me")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (response.code == 401 || response.code == 403 || response.code == 404) {
                    return@withContext Result.failure(UnauthorizedException("Session expired (${response.code})"))
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: ${extractDetail(body)}"))
                }
                val json = JSONObject(body)
                val dto = parseProfile(json)
                userStore?.saveUserProfile(
                    uuid = dto.id,
                    email = dto.email,
                    name = dto.fullName,
                    preferredLanguage = dto.preferredLanguage,
                    timezone = dto.timezone
                )
                settingsRepository?.let { sr ->
                    sr.setPreferredLanguage(dto.preferredLanguage)
                    sr.setUserTimezone(dto.timezone)
                }
                Result.success(dto)
            }
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── updateUserProfile ─────────────────────────────────────────────────────

    override suspend fun updateUserProfile(
        fullName: String?,
        preferredLanguage: String?,
        timezone: String?
    ): Result<UserProfileDto> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("Not authenticated"))

        try {
            val jsonBody = JSONObject().apply {
                fullName?.let { put("full_name", it) }
                preferredLanguage?.let { put("preferred_language", it) }
                timezone?.let { put("timezone", it) }
            }
            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/users/me")
                .addHeader("Authorization", "Bearer $token")
                .patch(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception(extractDetail(body)))
                }
                val dto = parseProfile(JSONObject(body))
                userStore?.saveUserProfile(
                    uuid = dto.id,
                    email = dto.email,
                    name = dto.fullName,
                    preferredLanguage = dto.preferredLanguage,
                    timezone = dto.timezone
                )
                Result.success(dto)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── deleteAccount ─────────────────────────────────────────────────────────

    override suspend fun deleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("Not authenticated"))
        try {
            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/users/me")
                .addHeader("Authorization", "Bearer $token")
                .delete()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val body = response.body?.string() ?: ""
                    return@withContext Result.failure(Exception(extractDetail(body)))
                }
            }
            logout()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── refreshToken ──────────────────────────────────────────────────────────

    override suspend fun refreshToken(): Result<Unit> = withContext(Dispatchers.IO) {
        val storedRefresh = tokenStore.getRefreshToken()
            ?: return@withContext Result.failure(Exception("No refresh token available"))

        try {
            val jsonBody = JSONObject().apply {
                put("refresh_token", storedRefresh)
            }

            val request = Request.Builder()
                .url("${currentBaseUrl()}/api/v1/auth/refresh")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    Log.w(TAG, "Token refresh failed: HTTP ${response.code}")
                    if (response.code == 401 || response.code == 403) {
                        logout()
                    }
                    return@withContext Result.failure(Exception("Token refresh failed: ${response.code}"))
                }

                val json = JSONObject(responseBody)
                val newAccess = json.getString("access_token")
                val newRefresh = json.optString("refresh_token", storedRefresh)

                tokenStore.saveTokens(newAccess, newRefresh)
                Log.i(TAG, "Token refreshed successfully")
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Token refresh error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── logout ────────────────────────────────────────────────────────────────

    override suspend fun logout() = withContext(Dispatchers.IO) {
        try {
            val accessToken = tokenStore.getAccessToken()
            val refreshToken = tokenStore.getRefreshToken()

            if (accessToken != null) {
                val jsonBody = JSONObject().apply {
                    if (refreshToken != null) put("refresh_token", refreshToken)
                }

                val request = Request.Builder()
                    .url("${currentBaseUrl()}/api/v1/auth/logout")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                runCatching { httpClient.newCall(request).execute().close() }
                    .onFailure { Log.w(TAG, "Logout network call failed: ${it.message}") }
            }
        } finally {
            tokenStore.clearTokens()
            userStore?.clearUser()
            _isAuthenticated.value = false
            Log.i(TAG, "Logged out — tokens and user state cleared")
        }
    }

    // ── getAccessToken ────────────────────────────────────────────────────────

    override suspend fun getAccessToken(): String? = tokenStore.getAccessToken()

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun parseProfile(json: JSONObject): UserProfileDto {
        return UserProfileDto(
            id = json.getString("id"),
            email = json.getString("email"),
            fullName = json.optString("full_name").takeIf { it.isNotBlank() && it != "null" },
            preferredLanguage = json.optString("preferred_language", "en-US").ifBlank { "en-US" },
            timezone = json.optString("timezone", "Asia/Kolkata").ifBlank { "Asia/Kolkata" }
        )
    }

    private fun extractDetail(body: String): String {
        return try {
            JSONObject(body).optString("detail", "Unknown error")
        } catch (_: Exception) {
            "Unknown error"
        }
    }

    private class UnauthorizedException(message: String) : Exception(message)
}

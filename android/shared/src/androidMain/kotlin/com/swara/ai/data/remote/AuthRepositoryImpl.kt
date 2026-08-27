package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * AuthRepositoryImpl.kt
 *
 * Implements authentication against the Swara FastAPI backend.
 *
 * Endpoints used (all relative to baseUrl/api/v1):
 *   POST /auth/login/access-token    — application/x-www-form-urlencoded
 *   POST /auth/refresh               — application/json {"refresh_token": "..."}
 *   POST /auth/logout                — Bearer + body {"refresh_token": "..."}
 *   POST /users/                     — application/json user creation
 *
 * SECURITY: Token values are never logged.
 */
class AuthRepositoryImpl(
    private val httpClient: OkHttpClient,
    private val tokenStore: TokenStore,
    private val baseUrl: String
) : AuthRepository {

    companion object {
        private const val TAG = "AuthRepository"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isAuthenticated = MutableStateFlow(false)
    override val isAuthenticated: Flow<Boolean> = _isAuthenticated.asStateFlow()

    init {
        // Restore auth state on startup
        scope.launch {
            _isAuthenticated.value = tokenStore.hasTokens()
        }
    }

    // ── login ─────────────────────────────────────────────────────────────────

    override suspend fun login(email: String, password: String): Result<Unit> {
        return try {
            val body = FormBody.Builder()
                .add("username", email)
                .add("password", password)
                .build()

            val request = Request.Builder()
                .url("$baseUrl/api/v1/auth/login/access-token")
                .post(body)
                .build()

            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val detail = extractDetail(responseBody)
                Log.w(TAG, "Login failed: HTTP ${response.code}")
                return Result.failure(Exception(detail))
            }

            val json = JSONObject(responseBody)
            val accessToken = json.getString("access_token")
            val refreshToken = json.optString("refresh_token", "")

            tokenStore.saveTokens(accessToken, refreshToken)
            _isAuthenticated.value = true
            Log.i(TAG, "Login successful for $email")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Login error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── register ──────────────────────────────────────────────────────────────

    override suspend fun register(email: String, password: String, fullName: String): Result<Unit> {
        return try {
            val jsonBody = JSONObject().apply {
                put("email", email)
                put("password", password)
                put("full_name", fullName)
            }

            val request = Request.Builder()
                .url("$baseUrl/api/v1/users/")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val detail = extractDetail(responseBody)
                Log.w(TAG, "Registration failed: HTTP ${response.code}")
                return Result.failure(Exception(detail))
            }

            Log.i(TAG, "Registration successful for $email")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Registration error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── refreshToken ──────────────────────────────────────────────────────────

    override suspend fun refreshToken(): Result<Unit> {
        val storedRefresh = tokenStore.getRefreshToken()
            ?: return Result.failure(Exception("No refresh token available"))

        return try {
            val jsonBody = JSONObject().apply {
                put("refresh_token", storedRefresh)
            }

            val request = Request.Builder()
                .url("$baseUrl/api/v1/auth/refresh")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                // Refresh token itself is invalid — force logout
                Log.w(TAG, "Token refresh failed: HTTP ${response.code}")
                if (response.code == 401 || response.code == 403) {
                    logout()
                }
                return Result.failure(Exception("Token refresh failed: ${response.code}"))
            }

            val json = JSONObject(responseBody)
            val newAccess = json.getString("access_token")
            val newRefresh = json.optString("refresh_token", storedRefresh)

            tokenStore.saveTokens(newAccess, newRefresh)
            Log.i(TAG, "Token refreshed successfully")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Token refresh error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── logout ────────────────────────────────────────────────────────────────

    override suspend fun logout() {
        try {
            val accessToken = tokenStore.getAccessToken()
            val refreshToken = tokenStore.getRefreshToken()

            if (accessToken != null) {
                val jsonBody = JSONObject().apply {
                    if (refreshToken != null) put("refresh_token", refreshToken)
                }

                val request = Request.Builder()
                    .url("$baseUrl/api/v1/auth/logout")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                // Best-effort — do not block logout on network failure
                runCatching { httpClient.newCall(request).execute() }
                    .onFailure { Log.w(TAG, "Logout network call failed: ${it.message}") }
            }
        } finally {
            tokenStore.clearTokens()
            _isAuthenticated.value = false
            Log.i(TAG, "Logged out — tokens cleared")
        }
    }

    // ── getAccessToken ────────────────────────────────────────────────────────

    override suspend fun getAccessToken(): String? = tokenStore.getAccessToken()

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun extractDetail(body: String): String {
        return try {
            JSONObject(body).optString("detail", "Unknown error")
        } catch (_: Exception) {
            "Unknown error"
        }
    }
}

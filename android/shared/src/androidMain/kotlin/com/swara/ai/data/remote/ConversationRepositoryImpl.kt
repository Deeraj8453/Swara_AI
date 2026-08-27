package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.ConversationRepository
import com.swara.ai.domain.repository.ConversationSummary
import com.swara.ai.domain.repository.MessageRecord
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * ConversationRepositoryImpl.kt
 *
 * REST client for conversation history endpoints on the Swara backend.
 *
 * Base URL (e.g. "http://10.0.2.2:8000") is read from SettingsRepository via DI.
 *
 * SECURITY: Authorization header is injected per-request using the token
 * retrieved from AuthRepository — the token value is NOT logged.
 */
class ConversationRepositoryImpl(
    private val httpClient: OkHttpClient,
    private val authRepository: AuthRepository,
    private val baseUrl: String
) : ConversationRepository {

    companion object {
        private const val TAG = "ConversationRepo"
        private val ISO_FORMAT = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    // ── listConversations ─────────────────────────────────────────────────────

    override suspend fun listConversations(page: Int, pageSize: Int): Result<List<ConversationSummary>> {
        return try {
            val request = authenticatedGet(
                "$baseUrl/api/v1/conversations/?page=$page&page_size=$pageSize"
            ) ?: return Result.failure(Exception("Not authenticated"))

            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.w(TAG, "listConversations failed: HTTP ${response.code}")
                return Result.failure(Exception("HTTP ${response.code}"))
            }

            val json = JSONObject(body)
            val items = json.getJSONArray("items")
            val list = (0 until items.length()).map { i ->
                val item = items.getJSONObject(i)
                ConversationSummary(
                    id = item.getString("id"),
                    title = item.optString("title", null.toString()).takeIf { it != "null" },
                    messageCount = item.optInt("message_count", 0),
                    updatedAtMs = item.optString("updated_at", "").toEpochMs()
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Log.e(TAG, "listConversations error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── getMessages ───────────────────────────────────────────────────────────

    override suspend fun getMessages(
        conversationId: String,
        limit: Int,
        beforeId: String?
    ): Result<List<MessageRecord>> {
        return try {
            val url = buildString {
                append("$baseUrl/api/v1/conversations/$conversationId/messages?limit=$limit")
                if (beforeId != null) append("&before_id=$beforeId")
            }
            val request = authenticatedGet(url)
                ?: return Result.failure(Exception("Not authenticated"))

            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.w(TAG, "getMessages failed: HTTP ${response.code}")
                return Result.failure(Exception("HTTP ${response.code}"))
            }

            val json = JSONObject(body)
            val items = json.getJSONArray("items")
            val list = (0 until items.length()).map { i ->
                val item = items.getJSONObject(i)
                MessageRecord(
                    id = item.getString("id"),
                    role = item.getString("role"),
                    content = item.getString("content"),
                    createdAtMs = item.getString("created_at").toEpochMs() ?: 0L
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Log.e(TAG, "getMessages error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── createConversation ────────────────────────────────────────────────────

    override suspend fun createConversation(title: String): Result<ConversationSummary> {
        return try {
            val token = authRepository.getAccessToken()
                ?: return Result.failure(Exception("Not authenticated"))

            val jsonBody = JSONObject().apply { put("title", title) }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/conversations/")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            val body = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.w(TAG, "createConversation failed: HTTP ${response.code}")
                return Result.failure(Exception("HTTP ${response.code}"))
            }

            val json = JSONObject(body)
            Result.success(ConversationSummary(
                id = json.getString("id"),
                title = json.optString("title", null.toString()).takeIf { it != "null" },
                messageCount = 0,
                updatedAtMs = null
            ))
        } catch (e: Exception) {
            Log.e(TAG, "createConversation error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── deleteConversation ────────────────────────────────────────────────────

    override suspend fun deleteConversation(conversationId: String): Result<Unit> {
        return try {
            val token = authRepository.getAccessToken()
                ?: return Result.failure(Exception("Not authenticated"))

            val request = Request.Builder()
                .url("$baseUrl/api/v1/conversations/$conversationId")
                .addHeader("Authorization", "Bearer $token")
                .delete()
                .build()

            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful && response.code != 204) {
                Log.w(TAG, "deleteConversation failed: HTTP ${response.code}")
                return Result.failure(Exception("HTTP ${response.code}"))
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "deleteConversation error: ${e.message}")
            Result.failure(e)
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private suspend fun authenticatedGet(url: String): Request? {
        val token = authRepository.getAccessToken() ?: return null
        return Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
    }

    /** Parse ISO-8601 timestamp to epoch millis. Returns null on failure. */
    private fun String?.toEpochMs(): Long? {
        if (this.isNullOrBlank() || this == "null") return null
        return try {
            // Trim fractional seconds and 'Z' suffix for simple parsing
            val trimmed = this.substringBefore('.').trimEnd('Z')
            ISO_FORMAT.parse(trimmed)?.time
        } catch (_: Exception) {
            null
        }
    }
}

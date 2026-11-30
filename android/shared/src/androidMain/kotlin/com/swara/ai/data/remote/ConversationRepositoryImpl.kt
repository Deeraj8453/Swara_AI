package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.ConversationRepository
import com.swara.ai.domain.repository.ConversationSummary
import com.swara.ai.domain.repository.MessageRecord
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
 * SECURITY: Authorization header is injected per-request; token values are NOT logged.
 */
class ConversationRepositoryImpl(
    private val httpClient: OkHttpClient,
    private val authRepository: AuthRepository,
    private val baseUrl: String,
    private val settingsRepository: SettingsRepository? = null
) : ConversationRepository {

    companion object {
        private const val TAG = "ConversationRepo"
        private val ISO_FORMAT = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    private fun currentBaseUrl(): String =
        (settingsRepository?.getCurrentBackendBaseUrl() ?: baseUrl).trimEnd('/')

    override suspend fun listConversations(page: Int, pageSize: Int): Result<List<ConversationSummary>> =
        withContext(Dispatchers.IO) {
            try {
                val request = authenticatedGet(
                    "${currentBaseUrl()}/api/v1/conversations/?page=$page&page_size=$pageSize"
                ) ?: return@withContext Result.failure(Exception("Not authenticated"))

                httpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string() ?: ""
                    if (!response.isSuccessful) {
                        Log.w(TAG, "listConversations failed: HTTP ${response.code}")
                        return@withContext Result.failure(Exception("HTTP ${response.code}"))
                    }

                    val json = JSONObject(body)
                    val items = json.getJSONArray("items")
                    val list = (0 until items.length()).map { i ->
                        val item = items.getJSONObject(i)
                        ConversationSummary(
                            id = item.getString("id"),
                            title = item.optString("title", "").takeIf { it.isNotBlank() && it != "null" },
                            messageCount = item.optInt("message_count", 0),
                            updatedAtMs = item.optString("updated_at", "").toEpochMs()
                        )
                    }
                    Result.success(list)
                }
            } catch (e: Exception) {
                Log.e(TAG, "listConversations error: ${e.message}")
                Result.failure(e)
            }
        }

    override suspend fun getMessages(
        conversationId: String,
        limit: Int,
        beforeId: String?
    ): Result<List<MessageRecord>> = withContext(Dispatchers.IO) {
        try {
            val url = buildString {
                append("${currentBaseUrl()}/api/v1/conversations/$conversationId/messages?limit=$limit")
                if (beforeId != null) append("&before_id=$beforeId")
            }
            val request = authenticatedGet(url)
                ?: return@withContext Result.failure(Exception("Not authenticated"))

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "getMessages failed: HTTP ${response.code}")
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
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
            }
        } catch (e: Exception) {
            Log.e(TAG, "getMessages error: ${e.message}")
            Result.failure(e)
        }
    }

    override suspend fun createConversation(title: String): Result<ConversationSummary> =
        withContext(Dispatchers.IO) {
            try {
                val token = authRepository.getAccessToken()
                    ?: return@withContext Result.failure(Exception("Not authenticated"))

                val jsonBody = JSONObject().apply { put("title", title) }
                val request = Request.Builder()
                    .url("${currentBaseUrl()}/api/v1/conversations/")
                    .addHeader("Authorization", "Bearer $token")
                    .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string() ?: ""
                    if (!response.isSuccessful) {
                        Log.w(TAG, "createConversation failed: HTTP ${response.code}")
                        return@withContext Result.failure(Exception("HTTP ${response.code}"))
                    }

                    val json = JSONObject(body)
                    Result.success(
                        ConversationSummary(
                            id = json.getString("id"),
                            title = json.optString("title", "").takeIf { it.isNotBlank() && it != "null" },
                            messageCount = 0,
                            updatedAtMs = null
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "createConversation error: ${e.message}")
                Result.failure(e)
            }
        }

    override suspend fun deleteConversation(conversationId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val token = authRepository.getAccessToken()
                    ?: return@withContext Result.failure(Exception("Not authenticated"))

                val request = Request.Builder()
                    .url("${currentBaseUrl()}/api/v1/conversations/$conversationId")
                    .addHeader("Authorization", "Bearer $token")
                    .delete()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful && response.code != 204) {
                        Log.w(TAG, "deleteConversation failed: HTTP ${response.code}")
                        return@withContext Result.failure(Exception("HTTP ${response.code}"))
                    }
                    Result.success(Unit)
                }
            } catch (e: Exception) {
                Log.e(TAG, "deleteConversation error: ${e.message}")
                Result.failure(e)
            }
        }

    private suspend fun authenticatedGet(url: String): Request? {
        val token = authRepository.getAccessToken() ?: return null
        return Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
    }

    private fun String?.toEpochMs(): Long? {
        if (this.isNullOrBlank() || this == "null") return null
        return try {
            val trimmed = this.substringBefore('.').trimEnd('Z')
            synchronized(ISO_FORMAT) { ISO_FORMAT.parse(trimmed)?.time }
        } catch (_: Exception) {
            null
        }
    }
}

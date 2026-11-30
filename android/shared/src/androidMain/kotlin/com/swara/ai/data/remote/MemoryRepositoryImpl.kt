package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.MemoryRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.data.local.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class MemoryRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val tokenStore: TokenStore,
    private val settingsRepository: SettingsRepository? = null,
    private val authRepository: AuthRepository? = null
) : MemoryRepository {

    companion object {
        private const val TAG = "MemoryRepositoryImpl"
        private const val JSON = "application/json"
    }

    private fun currentBaseUrl(): String =
        (settingsRepository?.getCurrentBackendBaseUrl() ?: baseUrl).trimEnd('/')

    private suspend fun executeRaw(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        var token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("No auth token"))

        fun buildReq(tok: String): Request {
            val reqBody = when {
                method.equals("GET", true) || method.equals("HEAD", true) -> null
                method.equals("DELETE", true) && body == null -> null
                else -> (body?.toString() ?: "{}").toRequestBody(JSON.toMediaType())
            }
            return Request.Builder()
                .url("${currentBaseUrl()}$endpoint")
                .method(method, reqBody)
                .addHeader("Authorization", "Bearer $tok")
                .addHeader("Content-Type", JSON)
                .build()
        }

        try {
            client.newCall(buildReq(token)).execute().use { response ->
                if (response.code == 401 && authRepository != null && authRepository.refreshToken().isSuccess) {
                    val refreshedToken = tokenStore.getAccessToken()
                    if (refreshedToken != null) {
                        client.newCall(buildReq(refreshedToken)).execute().use { retryResp ->
                            val retryBody = retryResp.body?.string() ?: ""
                            if (!retryResp.isSuccessful) {
                                return@withContext Result.failure(Exception("HTTP ${retryResp.code}: $retryBody"))
                            }
                            return@withContext Result.success(retryBody)
                        }
                    }
                }
                val responseBody = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: $responseBody"))
                }
                Result.success(responseBody)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Memory request failed ($method $endpoint): ${e.message}")
            Result.failure(e)
        }
    }

    private suspend fun authenticatedRequest(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<JSONObject> = executeRaw(method, endpoint, body).mapCatching { raw ->
        if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }

    private suspend fun authenticatedRequestList(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<JSONArray> = executeRaw(method, endpoint, body).mapCatching { raw ->
        if (raw.isBlank()) JSONArray() else JSONArray(raw)
    }

    override suspend fun getMemories(
        limit: Int,
        page: Int,
        type: String?,
        status: String?,
        sensitivity: String?
    ): Result<MemorySearchResult> = withContext(Dispatchers.IO) {
        var endpoint = "/api/v1/memories/?limit=$limit&page=$page"
        if (type != null) endpoint += "&type=${URLEncoder.encode(type, "UTF-8")}"
        if (status != null) endpoint += "&status=${URLEncoder.encode(status, "UTF-8")}"
        if (sensitivity != null) endpoint += "&sensitivity=${URLEncoder.encode(sensitivity, "UTF-8")}"

        authenticatedRequest("GET", endpoint).mapCatching { json ->
            val memoriesArray = json.getJSONArray("memories")
            val memories = (0 until memoriesArray.length()).map { i ->
                parseMemory(memoriesArray.getJSONObject(i))
            }
            MemorySearchResult(
                memories = memories,
                totalCount = json.getInt("total_count"),
                page = json.getInt("page"),
                pageSize = json.getInt("page_size")
            )
        }
    }

    override suspend fun getMemory(id: String): Result<Memory> = withContext(Dispatchers.IO) {
        authenticatedRequest("GET", "/api/v1/memories/$id").mapCatching { json ->
            parseMemory(json.optJSONObject("memory") ?: json)
        }
    }

    override suspend fun searchMemories(
        query: String,
        limit: Int,
        type: String?,
        sensitivity: String?
    ): Result<List<Memory>> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query, "UTF-8")
        var endpoint = "/api/v1/memories/search?query=$encoded&top_k=$limit"
        type?.let { endpoint += "&memory_type=${URLEncoder.encode(it, "UTF-8")}" }

        authenticatedRequestList("GET", endpoint).mapCatching { resultsArray ->
            val memories = mutableListOf<Memory>()
            for (i in 0 until resultsArray.length()) {
                val obj = resultsArray.getJSONObject(i)
                val memObj = obj.optJSONObject("memory") ?: obj
                memories.add(parseMemory(memObj))
            }
            memories
        }
    }

    override suspend fun createMemory(
        content: String,
        type: String,
        sensitivity: String,
        source: String,
        importanceScore: Int,
        confidence: Float,
        keywords: List<String>,
        expiresAt: String?
    ): Result<Memory> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            put("content", content)
            put("memory_type", type)
            put("importance_score", importanceScore)
            put("confidence", confidence)
            put("source", source)
            put("keywords", JSONArray(keywords))
            expiresAt?.toIntOrNull()?.let { put("expires_in_days", it) }
        }
        authenticatedRequest("POST", "/api/v1/memories/", requestBody).mapCatching { json ->
            parseMemory(json.optJSONObject("memory") ?: json)
        }
    }

    override suspend fun updateMemory(
        id: String,
        content: String?,
        summary: String?,
        importanceScore: Int?,
        confidence: Float?,
        keywords: List<String>?,
        expiresAt: String?,
        version: Int
    ): Result<Memory> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            content?.let { put("content", it) }
            summary?.let { put("summary", it) }
            importanceScore?.let { put("importance_score", it) }
            confidence?.let { put("confidence", it) }
            keywords?.let { put("keywords", JSONArray(it)) }
            put("version", version)
            expiresAt?.toIntOrNull()?.let { put("expires_in_days", it) }
        }
        authenticatedRequest("PATCH", "/api/v1/memories/$id", requestBody).mapCatching { json ->
            parseMemory(json.optJSONObject("memory") ?: json)
        }
    }

    override suspend fun deleteMemory(id: String, hardDelete: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        authenticatedRequest("DELETE", "/api/v1/memories/$id?hard_delete=$hardDelete").mapCatching { Unit }
    }

    override suspend fun restoreMemory(id: String): Result<Memory> = withContext(Dispatchers.IO) {
        authenticatedRequest("POST", "/api/v1/memories/$id/restore").mapCatching { json ->
            parseMemory(json.optJSONObject("memory") ?: json)
        }
    }

    override suspend fun deleteAllMemories(hardDelete: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        authenticatedRequest("DELETE", "/api/v1/memories/?hard_delete=$hardDelete").mapCatching { Unit }
    }

    override suspend fun getStats(): Result<MemoryStats> = withContext(Dispatchers.IO) {
        authenticatedRequest("GET", "/api/v1/memories/stats").mapCatching { json ->
            MemoryStats(
                totalMemories = json.getInt("total_memories"),
                byType = json.getJSONObject("by_type").toMap(),
                bySensitivity = json.getJSONObject("by_sensitivity").toMap(),
                oldestMemory = json.optString("oldest_memory").takeIf { it.isNotEmpty() && it != "null" },
                newestMemory = json.optString("newest_memory").takeIf { it.isNotEmpty() && it != "null" }
            )
        }
    }

    override suspend fun incrementAccessCount(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        authenticatedRequest("POST", "/api/v1/memories/$id/access").mapCatching { Unit }
    }

    private fun parseMemory(obj: JSONObject): Memory {
        return Memory(
            id = obj.getString("id"),
            type = obj.getString("type"),
            content = obj.getString("content"),
            summary = obj.optString("summary").takeIf { it.isNotEmpty() && it != "null" },
            importanceScore = obj.optInt("importance_score", 5),
            confidence = obj.optDouble("confidence", 1.0).toFloat(),
            source = obj.optString("source", "USER_STATED"),
            keywords = obj.optJSONArray("keywords")?.toStringList() ?: emptyList(),
            status = obj.optString("status", "ACTIVE"),
            version = obj.optInt("version", 1),
            expiresAt = obj.optString("expires_at").takeIf { it.isNotEmpty() && it != "null" },
            lastAccessedAt = obj.optString("last_accessed_at").takeIf { it.isNotEmpty() && it != "null" },
            accessCount = obj.optInt("access_count", 0),
            createdAt = obj.optString("created_at", ""),
            updatedAt = obj.optString("updated_at").takeIf { it.isNotEmpty() && it != "null" }
        )
    }

    private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }

    private fun JSONObject.toMap(): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        keys().forEach { key -> map[key] = optInt(key, 0) }
        return map
    }
}

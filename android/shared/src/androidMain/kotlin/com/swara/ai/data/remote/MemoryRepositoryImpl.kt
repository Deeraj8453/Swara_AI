package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.model.MemorySearchResult
import com.swara.ai.domain.model.MemoryStats
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class MemoryRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val tokenStore: TokenStore
) : MemoryRepository {

    companion object {
        private const val TAG = "MemoryRepositoryImpl"
        private const val JSON = "application/json"
    }

    private suspend fun authenticatedRequest(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("No auth token"))

        val requestBuilder = Request.Builder()
            .url("$baseUrl$endpoint")
            .method(method, body?.toString()?.toRequestBody(JSON.toMediaType()) ?: RequestBody.create("", JSON.toMediaType()))
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", JSON)

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val responseBody = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: $responseBody"))
                }
                if (responseBody.isEmpty()) {
                    return@withContext Result.success(JSONObject())
                }
                Result.success(JSONObject(responseBody))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun authenticatedRequestList(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<JSONArray> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("No auth token"))

        val requestBuilder = Request.Builder()
            .url("$baseUrl$endpoint")
            .method(method, body?.toString()?.toRequestBody(JSON.toMediaType()) ?: RequestBody.create("", JSON.toMediaType()))
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", JSON)

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val responseBody = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: $responseBody"))
                }
                if (responseBody.isEmpty()) {
                    return@withContext Result.success(JSONArray())
                }
                Result.success(JSONArray(responseBody))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getMemories(
        limit: Int = 100,
        page: Int = 1,
        type: String? = null,
        status: String? = null,
        sensitivity: String? = null
    ): Result<MemorySearchResult> = withContext(Dispatchers.IO) {
        var endpoint = "/api/v1/memories?limit=$limit&page=$page"
        if (type != null) endpoint += "&type=$type"
        if (status != null) endpoint += "&status=$status"
        if (sensitivity != null) endpoint += "&sensitivity=$sensitivity"

        authenticatedRequest("GET", endpoint).mapCatching { json ->
            val memoriesArray = json.getJSONArray("memories")
            val memories = mutableListOf<Memory>()
            for (i in 0 until memoriesArray.length()) {
                val obj = memoriesArray.getJSONObject(i)
                memories.add(parseMemory(obj))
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
            parseMemory(json.getJSONObject("memory"))
        }
    }

    override suspend fun searchMemories(
        query: String,
        limit: Int = 10,
        type: String? = null,
        sensitivity: String? = null
    ): Result<List<Memory>> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            put("query", query)
            put("top_k", limit)
            type?.let { put("memory_type", it) }
            sensitivity?.let { put("min_similarity", 0.0) } // Note: backend uses min_similarity not sensitivity
        }
        authenticatedRequest("POST", "/api/v1/memories/search", requestBody).mapCatching { json ->
            val resultsArray = json.getJSONArray("results")
            val memories = mutableListOf<Memory>()
            for (i in 0 until resultsArray.length()) {
                val obj = resultsArray.getJSONObject(i)
                memories.add(parseMemory(obj.getJSONObject("memory")))
            }
            memories
        }
    }

    override suspend fun createMemory(
        content: String,
        type: String = "SEMANTIC",
        sensitivity: String = "NORMAL",
        source: String = "USER_STATED",
        importanceScore: Int = 5,
        confidence: Float = 1.0f,
        keywords: List<String> = emptyList(),
        expiresAt: String? = null
    ): Result<Memory> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            put("content", content)
            put("memory_type", type)
            put("importance_score", importanceScore)
            put("confidence", confidence)
            put("source", source)
            put("keywords", JSONArray(keywords))
            expiresAt?.let { put("expires_in_days", it) }
        }
        authenticatedRequest("POST", "/api/v1/memories", requestBody).mapCatching { json ->
            parseMemory(json.getJSONObject("memory"))
        }
    }

    override suspend fun updateMemory(
        id: String,
        content: String? = null,
        summary: String? = null,
        importanceScore: Int? = null,
        confidence: Float? = null,
        keywords: List<String>? = null,
        expiresAt: String? = null,
        version: Int
    ): Result<Memory> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            content?.let { put("content", it) }
            summary?.let { put("summary", it) }
            importanceScore?.let { put("importance_score", it) }
            confidence?.let { put("confidence", it) }
            keywords?.let { put("keywords", JSONArray(it)) }
            put("version", version)
            expiresAt?.let { put("expires_in_days", it.toIntOrNull() ?: 0) }
        }
        authenticatedRequest("PATCH", "/api/v1/memories/$id", requestBody).mapCatching { json ->
            parseMemory(json.getJSONObject("memory"))
        }
    }

    override suspend fun deleteMemory(id: String, hardDelete: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val endpoint = "/api/v1/memories/$id?hard_delete=$hardDelete"
        authenticatedRequest("DELETE", endpoint).mapCatching { Unit }
    }

    override suspend fun restoreMemory(id: String): Result<Memory> = withContext(Dispatchers.IO) {
        authenticatedRequest("POST", "/api/v1/memories/$id/restore").mapCatching { json ->
            parseMemory(json.getJSONObject("memory"))
        }
    }

    override suspend fun deleteAllMemories(hardDelete: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val endpoint = "/api/v1/memories/all?hard_delete=$hardDelete"
        authenticatedRequest("DELETE", endpoint).mapCatching { Unit }
    }

    override suspend fun getStats(): Result<MemoryStats> = withContext(Dispatchers.IO) {
        authenticatedRequest("GET", "/api/v1/memories/stats").mapCatching { json ->
            MemoryStats(
                totalMemories = json.getInt("total_memories"),
                byType = json.getJSONObject("by_type").toMap(),
                bySensitivity = json.getJSONObject("by_sensitivity").toMap(),
                oldestMemory = json.optString("oldest_memory", null).takeIf { it.isNotEmpty() },
                newestMemory = json.optString("newest_memory", null).takeIf { it.isNotEmpty() }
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
            summary = obj.optString("summary").takeIf { it.isNotEmpty() },
            importanceScore = obj.getInt("importance_score"),
            confidence = obj.getDouble("confidence").toFloat(),
            source = obj.optString("source", "USER_STATED"),
            keywords = obj.optJSONArray("keywords")?.toStringList() ?: emptyList(),
            status = obj.optString("status", "ACTIVE"),
            version = obj.getInt("version"),
            expiresAt = obj.optString("expires_at").takeIf { it.isNotEmpty() },
            lastAccessedAt = obj.optString("last_accessed_at").takeIf { it.isNotEmpty() },
            accessCount = obj.getInt("access_count"),
            createdAt = obj.getString("created_at"),
            updatedAt = obj.optString("updated_at").takeIf { it.isNotEmpty() }
        )
    }

    private fun JSONArray.toStringList(): List<String> {
        return (0 until length()).map { getString(it) }
    }

    private fun JSONObject.toMap(): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        keys().forEach { key ->
            map[key] = getInt(key)
        }
        return map
    }
}
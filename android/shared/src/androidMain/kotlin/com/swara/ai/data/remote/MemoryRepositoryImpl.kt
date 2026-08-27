package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.domain.model.Memory
import com.swara.ai.domain.repository.MemoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class MemoryRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val tokenStore: TokenStore
) : MemoryRepository {

    override suspend fun getMemories(limit: Int): Result<List<Memory>> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("No auth token"))

        val request = Request.Builder()
            .url("$baseUrl/api/v1/memories?limit=$limit")
            .get()
            .addHeader("Authorization", "Bearer $token")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                
                val body = response.body?.string() ?: return@withContext Result.failure(Exception("Empty response"))
                val jsonArray = JSONArray(body)
                val memories = mutableListOf<Memory>()
                
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    memories.add(
                        Memory(
                            id = obj.getString("id"),
                            type = obj.getString("type"),
                            content = obj.getString("content"),
                            summary = if (obj.has("summary") && !obj.isNull("summary")) obj.getString("summary") else null,
                            importanceScore = obj.getInt("importance_score"),
                            createdAt = obj.getString("created_at")
                        )
                    )
                }
                Result.success(memories)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteMemory(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("No auth token"))

        val request = Request.Builder()
            .url("$baseUrl/api/v1/memories/$id")
            .delete()
            .addHeader("Authorization", "Bearer $token")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteAllMemories(): Result<Unit> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
            ?: return@withContext Result.failure(Exception("No auth token"))

        val request = Request.Builder()
            .url("$baseUrl/api/v1/memories/all")
            .delete()
            .addHeader("Authorization", "Bearer $token")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

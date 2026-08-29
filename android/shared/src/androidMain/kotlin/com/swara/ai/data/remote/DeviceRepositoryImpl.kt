package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.DeviceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class DeviceRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val tokenStore: TokenStore
) : DeviceRepository {

    companion object {
        private const val TAG = "DeviceRepositoryImpl"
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

    override suspend fun getDevices(includeRevoked: Boolean = false): Result<List<Device>> = withContext(Dispatchers.IO) {
        var endpoint = "/api/v1/devices"
        if (includeRevoked) endpoint += "?include_revoked=true"
        
        authenticatedRequestList("GET", endpoint).mapCatching { jsonArray ->
            val devices = mutableListOf<Device>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                devices.add(parseDevice(obj))
            }
            devices
        }
    }

    override suspend fun getDevice(deviceId: String): Result<Device> = withContext(Dispatchers.IO) {
        authenticatedRequest("GET", "/api/v1/devices/$deviceId").mapCatching { json ->
            parseDevice(json.getJSONObject("device"))
        }
    }

    override suspend fun registerDevice(
        deviceId: String,
        deviceName: String? = null,
        platform: String? = null,
        appVersion: String? = null,
        osVersion: String? = null
    ): Result<Device> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            put("device_id", deviceId)
            deviceName?.let { put("device_name", it) }
            platform?.let { put("platform", it) }
            appVersion?.let { put("app_version", it) }
            osVersion?.let { put("os_version", it) }
        }
        authenticatedRequest("POST", "/api/v1/devices/register", requestBody).mapCatching { json ->
            parseDevice(json.getJSONObject("device"))
        }
    }

    override suspend fun updateDevice(
        deviceId: String,
        deviceName: String? = null,
        isTrusted: Boolean? = null
    ): Result<Device> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            deviceName?.let { put("device_name", it) }
            isTrusted?.let { put("is_trusted", it) }
        }
        authenticatedRequest("PATCH", "/api/v1/devices/$deviceId", requestBody).mapCatching { json ->
            parseDevice(json.getJSONObject("device"))
        }
    }

    override suspend fun revokeDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        authenticatedRequest("POST", "/api/v1/devices/$deviceId/revoke").mapCatching { Unit }
    }

    override suspend fun revokeOtherDevices(currentDeviceId: String): Result<Int> = withContext(Dispatchers.IO) {
        authenticatedRequest("POST", "/api/v1/devices/revoke-others?current_device_id=$currentDeviceId")
            .mapCatching { json -> json.getInt("count") }
    }

    private fun parseDevice(obj: JSONObject): Device {
        return Device(
            id = obj.getString("id"),
            deviceId = obj.getString("device_id"),
            deviceName = obj.optString("device_name").takeIf { it.isNotEmpty() },
            platform = obj.optString("platform").takeIf { it.isNotEmpty() },
            appVersion = obj.optString("app_version").takeIf { it.isNotEmpty() },
            osVersion = obj.optString("os_version").takeIf { it.isNotEmpty() },
            isTrusted = obj.getBoolean("is_trusted"),
            isRevoked = obj.getBoolean("is_revoked"),
            lastSeenAt = obj.optString("last_seen_at").takeIf { it.isNotEmpty() },
            registeredAt = obj.getString("registered_at"),
            revokedAt = obj.optString("revoked_at").takeIf { it.isNotEmpty() },
            isCurrent = obj.optBoolean("is_current", false)
        )
    }
}
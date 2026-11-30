package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.domain.model.Device
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.DeviceRepository
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class DeviceRepositoryImpl(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val tokenStore: TokenStore,
    private val settingsRepository: SettingsRepository? = null,
    private val authRepository: AuthRepository? = null
) : DeviceRepository {

    companion object {
        private const val TAG = "DeviceRepositoryImpl"
        private const val JSON = "application/json"
    }

    private fun currentBaseUrl(): String =
        (settingsRepository?.getCurrentBackendBaseUrl() ?: baseUrl).trimEnd('/')

    private suspend fun executeRaw(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = tokenStore.getAccessToken()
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
                    val refreshed = tokenStore.getAccessToken()
                    if (refreshed != null) {
                        client.newCall(buildReq(refreshed)).execute().use { retryResp ->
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
            Log.e(TAG, "Device request failed ($method $endpoint): ${e.message}")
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

    override suspend fun getDevices(includeRevoked: Boolean): Result<List<Device>> = withContext(Dispatchers.IO) {
        var endpoint = "/api/v1/devices/"
        if (includeRevoked) endpoint += "?include_revoked=true"

        authenticatedRequestList("GET", endpoint).mapCatching { jsonArray ->
            (0 until jsonArray.length()).map { i -> parseDevice(jsonArray.getJSONObject(i)) }
        }
    }

    override suspend fun getDevice(deviceId: String): Result<Device> = withContext(Dispatchers.IO) {
        authenticatedRequest("GET", "/api/v1/devices/$deviceId").mapCatching { json ->
            parseDevice(json.optJSONObject("device") ?: json)
        }
    }

    override suspend fun registerDevice(
        deviceId: String,
        deviceName: String?,
        platform: String?,
        appVersion: String?,
        osVersion: String?
    ): Result<Device> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            put("device_id", deviceId)
            deviceName?.let { put("device_name", it) }
            platform?.let { put("platform", it) }
            appVersion?.let { put("app_version", it) }
            osVersion?.let { put("os_version", it) }
        }
        authenticatedRequest("POST", "/api/v1/devices/register", requestBody).mapCatching { json ->
            parseDevice(json.optJSONObject("device") ?: json)
        }
    }

    override suspend fun updateDevice(
        deviceId: String,
        deviceName: String?,
        isTrusted: Boolean?
    ): Result<Device> = withContext(Dispatchers.IO) {
        val requestBody = JSONObject().apply {
            deviceName?.let { put("device_name", it) }
            isTrusted?.let { put("is_trusted", it) }
        }
        authenticatedRequest("PATCH", "/api/v1/devices/$deviceId", requestBody).mapCatching { json ->
            parseDevice(json.optJSONObject("device") ?: json)
        }
    }

    override suspend fun revokeDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        authenticatedRequest("POST", "/api/v1/devices/$deviceId/revoke").mapCatching { Unit }
    }

    override suspend fun revokeOtherDevices(currentDeviceId: String): Result<Int> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(currentDeviceId, "UTF-8")
        authenticatedRequest("POST", "/api/v1/devices/revoke-others?current_device_id=$encoded")
            .mapCatching { json -> json.optInt("count", json.optInt("revoked_count", 0)) }
    }

    private fun parseDevice(obj: JSONObject): Device {
        return Device(
            id = obj.getString("id"),
            deviceId = obj.getString("device_id"),
            deviceName = obj.optString("device_name").takeIf { it.isNotEmpty() && it != "null" },
            platform = obj.optString("platform").takeIf { it.isNotEmpty() && it != "null" },
            appVersion = obj.optString("app_version").takeIf { it.isNotEmpty() && it != "null" },
            osVersion = obj.optString("os_version").takeIf { it.isNotEmpty() && it != "null" },
            isTrusted = obj.optBoolean("is_trusted", false),
            isRevoked = obj.optBoolean("is_revoked", false),
            lastSeenAt = obj.optString("last_seen_at").takeIf { it.isNotEmpty() && it != "null" },
            registeredAt = obj.optString("registered_at", ""),
            revokedAt = obj.optString("revoked_at").takeIf { it.isNotEmpty() && it != "null" },
            isCurrent = obj.optBoolean("is_current", false)
        )
    }
}

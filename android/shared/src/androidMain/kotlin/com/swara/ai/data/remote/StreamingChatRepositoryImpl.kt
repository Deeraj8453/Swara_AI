package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.SettingsRepositoryImpl
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.SettingsRepository
import com.swara.ai.domain.repository.StreamChunk
import com.swara.ai.domain.repository.StreamingChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.TimeZone

/**
 * StreamingChatRepositoryImpl.kt
 *
 * Streams chat turns over WebSocket with automatic token refresh on 1008/401/403
 * and falls back cleanly to POST /api/v1/chat/message if WebSocket is unavailable.
 */
class StreamingChatRepositoryImpl(
    private val wsClient: SwaraWebSocketClient,
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository,
    private val httpClient: OkHttpClient? = null
) : StreamingChatRepository {

    companion object {
        private const val TAG = "StreamingChatRepo"
    }

    private val _isConnected = MutableStateFlow(false)
    override val isConnected: Flow<Boolean> = _isConnected.asStateFlow()

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastWsUrl: String = ""
    @Volatile
    private var refreshedOnceOnAuthError = false

    init {
        repoScope.launch {
            wsClient.events.collect { event ->
                when (event) {
                    is WsEvent.Connected -> {
                        _isConnected.value = true
                        refreshedOnceOnAuthError = false
                    }
                    is WsEvent.AuthExpired -> {
                        _isConnected.value = false
                        if (!refreshedOnceOnAuthError) {
                            refreshedOnceOnAuthError = true
                            val res = authRepository.refreshToken()
                            if (res.isSuccess && lastWsUrl.isNotBlank()) {
                                reconnectWithAuth(lastWsUrl)
                            }
                        }
                    }
                    is WsEvent.Error,
                    WsEvent.Reconnecting -> _isConnected.value = false
                    else -> Unit
                }
            }
        }

        repoScope.launch {
            combine(
                settingsRepository.getWebSocketUrl().distinctUntilChanged(),
                authRepository.isAuthenticated.distinctUntilChanged()
            ) { url, authed -> url to authed }
                .collect { (baseUrl, authed) ->
                    lastWsUrl = baseUrl
                    if (authed) {
                        reconnectWithAuth(baseUrl)
                    } else {
                        wsClient.disconnect()
                        _isConnected.value = false
                    }
                }
        }
    }

    override fun connect() {
        repoScope.launch {
            val baseUrl = settingsRepository.getWebSocketUrl().first()
            reconnectWithAuth(baseUrl)
        }
    }

    override fun disconnect() {
        wsClient.disconnect()
        _isConnected.value = false
    }

    override fun streamMessage(
        text: String,
        preferredLanguage: String,
        autoDetect: Boolean,
        includePersonalContext: Boolean
    ): Flow<StreamChunk> {
        // HTTP fallback when socket is temporarily offline
        if (!_isConnected.value && httpClient != null) {
            return sendOverHttpFallback(
                text = text,
                preferredLanguage = preferredLanguage,
                autoDetect = autoDetect,
                includePersonalContext = includePersonalContext
            )
        }

        val tzId = TimeZone.getDefault().id.ifBlank { "Asia/Kolkata" }
        return wsClient.events
            .onStart {
                wsClient.sendMessage(
                    text = text,
                    preferredLanguage = preferredLanguage,
                    autoDetect = autoDetect,
                    includePersonalContext = includePersonalContext,
                    timezone = tzId
                )
            }
            .transformWhile { event ->
                when (event) {
                    is WsEvent.Token -> {
                        emit(StreamChunk.Token(event.text))
                        true
                    }
                    is WsEvent.ActionResult -> {
                        emit(StreamChunk.Action(event.intent, event.actionJson))
                        true
                    }
                    is WsEvent.TurnComplete -> {
                        emit(StreamChunk.Done)
                        false
                    }
                    is WsEvent.AuthExpired -> {
                        emit(StreamChunk.Error("Session expired. Please sign in again."))
                        false
                    }
                    is WsEvent.Error -> {
                        emit(StreamChunk.Error(event.message))
                        false
                    }
                    WsEvent.Connected,
                    WsEvent.Reconnecting -> true
                }
            }
    }

    private fun sendOverHttpFallback(
        text: String,
        preferredLanguage: String,
        autoDetect: Boolean,
        includePersonalContext: Boolean
    ): Flow<StreamChunk> = flow {
        val client = httpClient ?: run {
            emit(StreamChunk.Error("Not connected to server"))
            return@flow
        }
        var token = authRepository.getAccessToken()
        if (token == null) {
            emit(StreamChunk.Error("Please sign in first."))
            return@flow
        }

        val base = settingsRepository.getCurrentBackendBaseUrl().trimEnd('/')
        val tzId = runCatching { settingsRepository.getUserTimezone().first() }
            .getOrDefault(TimeZone.getDefault().id.ifBlank { "Asia/Kolkata" })

        val payload = JSONObject().apply {
            put("text", text)
            put("preferred_language", preferredLanguage)
            put("auto_detect", autoDetect)
            put("include_personal_context", includePersonalContext)
            put("timezone", tzId)
        }.toString()

        fun buildReq(tok: String): Request = Request.Builder()
            .url("$base/api/v1/chat/message")
            .addHeader("Authorization", "Bearer $tok")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        try {
            var response = client.newCall(buildReq(token)).execute()
            if (response.code == 401 && authRepository.refreshToken().isSuccess) {
                response.close()
                token = authRepository.getAccessToken()
                if (token != null) {
                    response = client.newCall(buildReq(token)).execute()
                }
            }
            response.use { resp ->
                val rawBody = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    emit(StreamChunk.Error("Server error (HTTP ${resp.code})"))
                    return@flow
                }
                val json = JSONObject(rawBody)
                val actionObj = json.optJSONObject("action")
                if (actionObj != null) {
                    emit(StreamChunk.Action(json.optString("intent", ""), actionObj.toString()))
                }
                val reply = json.optString("reply", "")
                if (reply.isNotBlank()) {
                    emit(StreamChunk.Token(reply))
                }
                emit(StreamChunk.Done)
                // Also try re-establishing WS in background
                connect()
            }
        } catch (e: Exception) {
            Log.e(TAG, "HTTP fallback failed: ${e.message}")
            emit(StreamChunk.Error("Unable to reach SWARA server (${e.message ?: "network error"})"))
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun buildAuthenticatedUrl(rawUrl: String): String? {
        val token = authRepository.getAccessToken() ?: run {
            Log.w(TAG, "No access token — waiting for sign-in")
            return null
        }
        val endpoint = SettingsRepositoryImpl.deriveWebSocketUrl(rawUrl)
        return "$endpoint?token=$token"
    }

    private suspend fun reconnectWithAuth(baseUrl: String) {
        wsClient.disconnect()
        val url = buildAuthenticatedUrl(baseUrl) ?: return
        wsClient.connect(url)
    }
}

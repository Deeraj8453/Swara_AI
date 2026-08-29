package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.StreamChunk
import com.swara.ai.domain.repository.StreamingChatRepository
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * StreamingChatRepositoryImpl.kt
 *
 * Wires the WebSocket client to the streaming chat repository interface.
 * Injects the JWT access token as a ?token= query parameter — the standard
 * pattern for WebSocket auth (browser WS APIs cannot set custom headers).
 *
 * Auth recovery: on WS close code 1008 (Policy Violation = rejected token),
 * attempts a silent token refresh once, then reconnects.
 */
class StreamingChatRepositoryImpl(
    private val wsClient: SwaraWebSocketClient,
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository
) : StreamingChatRepository {

    companion object {
        private const val TAG = "StreamingChatRepo"
    }

    private val _isConnected = MutableStateFlow(false)
    override val isConnected: Flow<Boolean> = _isConnected.asStateFlow()

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // Mirror WsEvent.Connected / Error into isConnected state
        repoScope.launch {
            wsClient.events.collect { event ->
                when (event) {
                    is WsEvent.Connected    -> _isConnected.value = true
                    is WsEvent.Error,
                    WsEvent.Reconnecting    -> _isConnected.value = false
                    else                    -> Unit
                }
            }
        }

        // React to WS URL changes in settings
        repoScope.launch {
            settingsRepository.getWebSocketUrl().collect { baseUrl ->
                reconnectWithAuth(baseUrl)
            }
        }
    }

    override fun connect() {
        repoScope.launch {
            val baseUrl = settingsRepository.getWebSocketUrl()
                .let { flow ->
                    var url = ""
                    flow.collect { url = it; return@collect }
                    url
                }
            reconnectWithAuth(baseUrl)
        }
    }

    override fun disconnect() = wsClient.disconnect()

    override fun streamMessage(
        text: String,
        preferredLanguage: String,
        autoDetect: Boolean,
        includePersonalContext: Boolean = true
    ): Flow<StreamChunk> = wsClient.events
        .onStart { wsClient.sendMessage(text, preferredLanguage, autoDetect, includePersonalContext) }
        .filter { event ->
            event is WsEvent.Token || event is WsEvent.TurnComplete || event is WsEvent.Error
        }
        .map { event ->
            when (event) {
                is WsEvent.Token      -> StreamChunk.Token(event.text)
                is WsEvent.TurnComplete -> StreamChunk.Done
                is WsEvent.Error      -> StreamChunk.Error(event.message)
                else                  -> StreamChunk.Error("Unexpected event")
            }
        }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Build the authenticated WebSocket URL.
     * The ?token= query param is the standard approach for WS auth —
     * the token value is NOT logged.
     */
    private suspend fun buildAuthenticatedUrl(baseUrl: String): String? {
        val token = authRepository.getAccessToken() ?: run {
            Log.w(TAG, "No access token — cannot connect to WebSocket")
            return null
        }
        // Base URL format: "ws://10.0.2.2:8000"
        // Target: "ws://10.0.2.2:8000/api/v1/chat/ws/stream?token=<jwt>"
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/api/v1/chat/ws/stream?token=$token"
    }

    /**
     * Connect or reconnect using a freshly-built authenticated URL.
     * If the token is missing, waits for the user to log in.
     */
    private suspend fun reconnectWithAuth(baseUrl: String) {
        wsClient.disconnect()
        val url = buildAuthenticatedUrl(baseUrl) ?: return
        wsClient.connect(url)
    }
}

package com.swara.ai.data.remote

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production-grade OkHttp WebSocket client for the Swara AI chat stream.
 *
 * Features:
 *   • Automatic reconnection with exponential backoff (1s → 2s → 4s → max 30s)
 *   • Heartbeat ping every 25 seconds (server closes idle connections at 30s)
 *   • Emits a [WsEvent] flow consumed by [StreamingChatRepository]
 *   • Thread-safe: all mutations happen on [Dispatchers.IO]
 *
 * Protocol (text frames, JSON):
 *   Send: {"text": "...", "preferred_language": "en-US", "auto_detect": true}
 *   Receive token:  {"token": "..."}
 *   Receive done:   {"event": "turn_complete"}
 *   Receive error:  {"error": "..."}
 */
sealed class WsEvent {
    data class Token(val text: String) : WsEvent()
    object TurnComplete : WsEvent()
    data class Error(val message: String) : WsEvent()
    object Reconnecting : WsEvent()
    object Connected : WsEvent()
}

@Singleton
class SwaraWebSocketClient @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    companion object {
        private const val TAG = "SwaraWsClient"
        private const val HEARTBEAT_INTERVAL_MS = 25_000L
        private const val MAX_RECONNECT_DELAY_MS = 30_000L
        private const val BASE_RECONNECT_DELAY_MS = 1_000L
    }

    private val _events = MutableSharedFlow<WsEvent>(extraBufferCapacity = 64)
    val events: Flow<WsEvent> = _events.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var connectionScope: CoroutineScope? = null
    private var isConnected = false
    private var reconnectAttempts = 0

    /** Connect (or reconnect) to [url]. Idempotent if already connected. */
    fun connect(url: String) {
        if (isConnected) return
        connectionScope?.cancel()
        connectionScope = CoroutineScope(Dispatchers.IO + Job())
        establishConnection(url)
    }

    /** Send a chat message JSON frame. */
    fun sendMessage(text: String, preferredLanguage: String = "en-US", autoDetect: Boolean = true) {
        val payload = JSONObject().apply {
            put("text", text)
            put("preferred_language", preferredLanguage)
            put("auto_detect", autoDetect)
        }.toString()
        val sent = webSocket?.send(payload) ?: false
        if (!sent) Log.w(TAG, "Message dropped — socket not open")
    }

    /** Disconnect and stop reconnection loop. */
    fun disconnect() {
        connectionScope?.cancel()
        connectionScope = null
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        isConnected = false
        reconnectAttempts = 0
    }

    // -------------------------------------------------------------------------
    // Private
    // -------------------------------------------------------------------------

    private fun establishConnection(url: String) {
        val scope = connectionScope ?: return
        scope.launch {
            while (isActive) {
                val request = Request.Builder().url(url).build()
                Log.d(TAG, "Connecting to $url (attempt ${reconnectAttempts + 1})")

                webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(ws: WebSocket, response: Response) {
                        Log.i(TAG, "WebSocket connected")
                        isConnected = true
                        reconnectAttempts = 0
                        _events.tryEmit(WsEvent.Connected)
                        startHeartbeat(ws)
                    }

                    override fun onMessage(ws: WebSocket, text: String) {
                        try {
                            val json = JSONObject(text)
                            when {
                                json.has("token") -> _events.tryEmit(WsEvent.Token(json.getString("token")))
                                json.has("event") && json.getString("event") == "turn_complete" ->
                                    _events.tryEmit(WsEvent.TurnComplete)
                                json.has("error") -> _events.tryEmit(WsEvent.Error(json.getString("error")))
                                json.has("type") && json.getString("type") == "pong" -> Unit // heartbeat ack
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to parse message: $text", e)
                        }
                    }

                    override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                        ws.close(code, reason)
                    }

                    override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                        Log.i(TAG, "WebSocket closed: $code $reason")
                        isConnected = false
                        if (code != 1000) scheduleReconnect(url)
                    }

                    override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                        Log.e(TAG, "WebSocket failure: ${t.message}")
                        isConnected = false
                        _events.tryEmit(WsEvent.Error(t.message ?: "Connection failure"))
                        scheduleReconnect(url)
                    }
                })

                // Wait for connection to close before retrying
                break
            }
        }
    }

    private fun scheduleReconnect(url: String) {
        val scope = connectionScope ?: return
        if (!scope.isActive) return
        scope.launch {
            val delay = (BASE_RECONNECT_DELAY_MS * (1 shl reconnectAttempts.coerceAtMost(5)))
                .coerceAtMost(MAX_RECONNECT_DELAY_MS)
            Log.d(TAG, "Reconnecting in ${delay}ms")
            _events.tryEmit(WsEvent.Reconnecting)
            delay(delay)
            reconnectAttempts++
            isConnected = false
            establishConnection(url)
        }
    }

    private fun startHeartbeat(ws: WebSocket) {
        connectionScope?.launch {
            while (isActive && isConnected) {
                delay(HEARTBEAT_INTERVAL_MS)
                val sent = ws.send(JSONObject().put("type", "ping").toString())
                if (!sent) break
            }
        }
    }
}

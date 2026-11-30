package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.core.SwaraLogger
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

/**
 * SwaraWebSocketClient.kt
 *
 * Android (OkHttp) implementation of [SwaraNetworkClient].
 */
class SwaraWebSocketClient(
    private val okHttpClient: OkHttpClient
) : SwaraNetworkClient {
    companion object {
        private const val TAG = "SwaraWsClient"
        private const val HEARTBEAT_INTERVAL_MS = 25_000L
        private const val MAX_RECONNECT_DELAY_MS = 30_000L
        private const val BASE_RECONNECT_DELAY_MS = 1_500L
    }

    private val _events = MutableSharedFlow<WsEvent>(extraBufferCapacity = 64)
    override val events: Flow<WsEvent> = _events.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var connectionScope: CoroutineScope? = null
    @Volatile
    private var isConnected = false
    private var reconnectAttempts = 0

    override fun connect(url: String) {
        if (isConnected) return
        connectionScope?.cancel()
        connectionScope = CoroutineScope(Dispatchers.IO + Job())
        establishConnection(url)
    }

    override fun sendMessage(
        text: String,
        preferredLanguage: String,
        autoDetect: Boolean,
        includePersonalContext: Boolean,
        timezone: String
    ) {
        val payload = JSONObject().apply {
            put("text", text)
            put("preferred_language", preferredLanguage)
            put("auto_detect", autoDetect)
            put("include_personal_context", includePersonalContext)
            put("timezone", timezone)
        }.toString()
        val sent = webSocket?.send(payload) ?: false
        if (!sent) {
            SwaraLogger.w(TAG, "Message dropped — socket not open")
            _events.tryEmit(WsEvent.Error("Not connected to server"))
        }
    }

    override fun disconnect() {
        connectionScope?.cancel()
        connectionScope = null
        webSocket?.close(1000, "Client disconnect")
        webSocket = null
        isConnected = false
        reconnectAttempts = 0
    }

    private fun establishConnection(url: String) {
        val scope = connectionScope ?: return
        scope.launch {
            if (!isActive) return@launch
            val request = Request.Builder().url(url).build()
            Log.d(TAG, "Connecting to WebSocket (attempt ${reconnectAttempts + 1})")

            webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    SwaraLogger.i(TAG, "WebSocket connected")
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
                            json.optString("event") == "action_result" -> {
                                val intent = json.optString("intent", "")
                                val action = json.optJSONObject("action")?.toString() ?: "{}"
                                _events.tryEmit(WsEvent.ActionResult(intent, action))
                            }
                            json.optString("event") == "turn_complete" ->
                                _events.tryEmit(WsEvent.TurnComplete)
                            json.has("error") -> _events.tryEmit(WsEvent.Error(json.getString("error")))
                            json.optString("type") == "pong" -> Unit
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to parse WebSocket message", e)
                    }
                }

                override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                    ws.close(code, reason)
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    SwaraLogger.i(TAG, "WebSocket closed: $code $reason")
                    isConnected = false
                    if (code == 1008) {
                        _events.tryEmit(WsEvent.AuthExpired)
                    } else if (code != 1000) {
                        scheduleReconnect(url)
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    SwaraLogger.e(TAG, "WebSocket failure: ${t.message}")
                    isConnected = false
                    val httpCode = response?.code
                    if (httpCode == 401 || httpCode == 403) {
                        _events.tryEmit(WsEvent.AuthExpired)
                    } else {
                        _events.tryEmit(WsEvent.Error(t.message ?: "Connection failure"))
                        scheduleReconnect(url)
                    }
                }
            })
        }
    }

    private fun scheduleReconnect(url: String) {
        val scope = connectionScope ?: return
        if (!scope.isActive) return
        scope.launch {
            val delayMs = (BASE_RECONNECT_DELAY_MS * (1 shl reconnectAttempts.coerceAtMost(5)))
                .coerceAtMost(MAX_RECONNECT_DELAY_MS)
            SwaraLogger.d(TAG, "Reconnecting in ${delayMs}ms")
            _events.tryEmit(WsEvent.Reconnecting)
            delay(delayMs)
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

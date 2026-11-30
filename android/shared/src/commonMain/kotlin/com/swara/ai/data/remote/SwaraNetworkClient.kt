package com.swara.ai.data.remote

import kotlinx.coroutines.flow.Flow

/**
 * SwaraNetworkClient.kt
 *
 * Platform-agnostic WebSocket client interface.
 * Android implementation uses OkHttp (androidMain).
 */
interface SwaraNetworkClient {

    /** All WebSocket events as a shared flow. */
    val events: Flow<WsEvent>

    /** Connect (or reconnect) to [url]. Idempotent if already connected. */
    fun connect(url: String)

    /** Send a chat message to the server. */
    fun sendMessage(
        text: String,
        preferredLanguage: String = "en-US",
        autoDetect: Boolean = true,
        includePersonalContext: Boolean = true,
        timezone: String = "Asia/Kolkata"
    )

    /** Disconnect and stop reconnection loop. */
    fun disconnect()
}

sealed class WsEvent {
    data class Token(val text: String) : WsEvent()
    data class ActionResult(val intent: String, val actionJson: String) : WsEvent()
    object TurnComplete : WsEvent()
    data class Error(val message: String) : WsEvent()
    object AuthExpired : WsEvent()
    object Reconnecting : WsEvent()
    object Connected : WsEvent()
}

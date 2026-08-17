package com.swara.ai.data.remote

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Concrete implementation of [StreamingChatRepository] backed by [SwaraWebSocketClient].
 *
 * Lifecycle: singleton — the WebSocket is connected lazily on first [streamMessage] call
 * and stays connected for the lifetime of the app process.
 */
@Singleton
class StreamingChatRepositoryImpl @Inject constructor(
    private val wsClient: SwaraWebSocketClient,
    private val settingsRepository: SettingsRepository
) : StreamingChatRepository {

    private val _isConnected = MutableStateFlow(false)
    override val isConnected: Flow<Boolean> = _isConnected.asStateFlow()

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // Mirror WsEvent.Connected / Error into isConnected state
        repoScope.launch {
            wsClient.events.collect { event ->
                when (event) {
                    is WsEvent.Connected -> _isConnected.value = true
                    is WsEvent.Error, WsEvent.Reconnecting -> _isConnected.value = false
                    else -> Unit
                }
            }
        }

        // React to WS URL changes in settings
        repoScope.launch {
            settingsRepository.getWebSocketUrl().collect { url ->
                wsClient.disconnect()
                wsClient.connect(url)
            }
        }
    }

    override fun connect() {
        repoScope.launch {
            val url = settingsRepository.getWebSocketUrl().first()
            wsClient.connect(url)
        }
    }

    override fun disconnect() = wsClient.disconnect()

    override fun streamMessage(
        text: String,
        preferredLanguage: String,
        autoDetect: Boolean
    ): Flow<StreamChunk> = wsClient.events
        .onStart { wsClient.sendMessage(text, preferredLanguage, autoDetect) }
        .filter { event ->
            event is WsEvent.Token || event is WsEvent.TurnComplete || event is WsEvent.Error
        }
        .map { event ->
            when (event) {
                is WsEvent.Token -> StreamChunk.Token(event.text)
                is WsEvent.TurnComplete -> StreamChunk.Done
                is WsEvent.Error -> StreamChunk.Error(event.message)
                else -> StreamChunk.Error("Unexpected event")
            }
        }
}


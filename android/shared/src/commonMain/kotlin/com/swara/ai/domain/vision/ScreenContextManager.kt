package com.swara.ai.domain.vision

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ScreenContextManager.kt
 */
class ScreenContextManager () {

    private val _latestContext = MutableStateFlow<ScreenContextNode?>(null)
    val latestContext: StateFlow<ScreenContextNode?> = _latestContext.asStateFlow()

    /**
     * Called by the AccessibilityService whenever the screen updates.
     */
    fun updateContext(node: ScreenContextNode) {
        _latestContext.value = node
    }
    
    /**
     * Clears the context when the service is disconnected or disabled.
     */
    fun clearContext() {
        _latestContext.value = null
    }
}

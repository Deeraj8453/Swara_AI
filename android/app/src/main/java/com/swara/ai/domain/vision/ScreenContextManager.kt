package com.swara.ai.domain.vision

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Phase 54 — Screen Understanding.
 *
 * Singleton manager to hold the latest UI node tree extracted by the AccessibilityService.
 * Other components (like AgentOrchestrator) can query this to build LLM prompts
 * containing screen context.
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

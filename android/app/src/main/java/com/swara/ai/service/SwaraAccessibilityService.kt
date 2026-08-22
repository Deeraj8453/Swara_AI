package com.swara.ai.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.swara.ai.domain.vision.ScreenContextManager
import com.swara.ai.domain.vision.ScreenContextNode
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Phase 54 — Screen Understanding.
 *
 * Extracts the current UI hierarchy when the screen changes.
 * Pushes the structured [ScreenContextNode] tree to [ScreenContextManager].
 */
@AndroidEntryPoint
class SwaraAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var screenContextManager: ScreenContextManager

    companion object {
        private const val TAG = "SwaraAccessibility"
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Accessibility Service Connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // We only care about events that represent a significant window or content change
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            
            val rootNode = rootInActiveWindow
            if (rootNode != null) {
                val contextTree = buildNodeTree(rootNode)
                screenContextManager.updateContext(contextTree)
                rootNode.recycle()
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility Service Interrupted")
        screenContextManager.clearContext()
    }

    private fun buildNodeTree(nodeInfo: AccessibilityNodeInfo): ScreenContextNode {
        val rect = Rect()
        nodeInfo.getBoundsInScreen(rect)
        val bounds = "[${rect.left},${rect.top}][${rect.right},${rect.bottom}]"

        val children = mutableListOf<ScreenContextNode>()
        for (i in 0 until nodeInfo.childCount) {
            val child = nodeInfo.getChild(i)
            if (child != null) {
                if (child.isVisibleToUser) {
                    children.add(buildNodeTree(child))
                }
                child.recycle()
            }
        }

        return ScreenContextNode(
            id = nodeInfo.viewIdResourceName,
            text = nodeInfo.text?.toString(),
            contentDescription = nodeInfo.contentDescription?.toString(),
            className = nodeInfo.className?.toString(),
            isClickable = nodeInfo.isClickable,
            isFocused = nodeInfo.isFocused,
            boundsInScreen = bounds,
            children = children
        )
    }
}

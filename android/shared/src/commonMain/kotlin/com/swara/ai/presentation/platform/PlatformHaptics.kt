package com.swara.ai.presentation.platform

import androidx.compose.runtime.Composable

/**
 * PlatformHaptics.kt
 *
 * expect/actual abstraction for haptic feedback.
 * Android uses HapticFeedbackType; iOS uses UIImpactFeedbackGenerator.
 */
expect class PlatformHaptics {
    fun lightTap()
    fun heavyTap()
}

@Composable
expect fun rememberPlatformHaptics(): PlatformHaptics

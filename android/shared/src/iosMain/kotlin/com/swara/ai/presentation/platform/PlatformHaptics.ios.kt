package com.swara.ai.presentation.platform

import androidx.compose.runtime.Composable

/**
 * PlatformHaptics.ios.kt
 *
 * iOS stub — full UIImpactFeedbackGenerator integration via cinterop in next sprint.
 */
actual class PlatformHaptics {
    actual fun lightTap() { /* TODO: UIImpactFeedbackGenerator.impactOccurred() */ }
    actual fun heavyTap() { /* TODO: UIImpactFeedbackGenerator.impactOccurred() */ }
}

@Composable
actual fun rememberPlatformHaptics(): PlatformHaptics = PlatformHaptics()

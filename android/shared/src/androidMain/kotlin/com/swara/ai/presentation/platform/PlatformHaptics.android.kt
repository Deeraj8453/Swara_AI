package com.swara.ai.presentation.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * PlatformHaptics.android.kt
 */
actual class PlatformHaptics(private val hapticFeedback: androidx.compose.ui.hapticfeedback.HapticFeedback) {
    actual fun lightTap() = hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    actual fun heavyTap() = hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
}

@Composable
actual fun rememberPlatformHaptics(): PlatformHaptics {
    val hf = LocalHapticFeedback.current
    return PlatformHaptics(hf)
}

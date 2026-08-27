package com.swara.ai.presentation.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

actual class PermissionController {
    actual fun requestMicrophonePermission(onGranted: () -> Unit, onDenied: () -> Unit) {
        // Simple stub for iOS compilation. Real implementation requires AVFoundation.
        onGranted()
    }

    actual fun hasMicrophonePermission(): Boolean {
        // Stub
        return true
    }
}

@Composable
actual fun rememberPermissionController(): PermissionController {
    return remember { PermissionController() }
}

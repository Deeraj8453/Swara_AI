package com.swara.ai.presentation.permissions

/**
 * Multiplatform permission controller for handling runtime permissions.
 */
expect class PermissionController {
    /**
     * Request the microphone permission.
     * @param onGranted Called if the permission is granted.
     * @param onDenied Called if the permission is denied.
     */
    fun requestMicrophonePermission(onGranted: () -> Unit, onDenied: () -> Unit)
    
    /**
     * Check if the microphone permission is currently granted.
     */
    fun hasMicrophonePermission(): Boolean
}

/**
 * Creates a platform-specific instance of PermissionController.
 * This is meant to be called within a Composable function.
 */
@androidx.compose.runtime.Composable
expect fun rememberPermissionController(): PermissionController

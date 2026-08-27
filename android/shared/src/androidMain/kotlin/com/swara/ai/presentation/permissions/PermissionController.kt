package com.swara.ai.presentation.permissions

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

actual class PermissionController(
    private val checkPermission: () -> Boolean,
    private val requestPermission: (() -> Unit, () -> Unit) -> Unit
) {
    actual fun requestMicrophonePermission(onGranted: () -> Unit, onDenied: () -> Unit) {
        requestPermission(onGranted, onDenied)
    }

    actual fun hasMicrophonePermission(): Boolean {
        return checkPermission()
    }
}

@Composable
actual fun rememberPermissionController(): PermissionController {
    val context = LocalContext.current
    var onGrantedCallback: (() -> Unit)? = remember { null }
    var onDeniedCallback: (() -> Unit)? = remember { null }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            onGrantedCallback?.invoke()
        } else {
            onDeniedCallback?.invoke()
        }
        onGrantedCallback = null
        onDeniedCallback = null
    }

    return remember(context, launcher) {
        PermissionController(
            checkPermission = {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            },
            requestPermission = { onGranted, onDenied ->
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    onGranted()
                } else {
                    onGrantedCallback = onGranted
                    onDeniedCallback = onDenied
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        )
    }
}

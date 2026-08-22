package com.swara.ai.core

import platform.UIKit.UIDevice

/**
 * Phase 2 — SwaraPlatform (iOS actual)
 */
actual object SwaraPlatform {
    actual val name: String
        get() = "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}"
    actual val isAndroid: Boolean = false
    actual val isIos: Boolean = true
    actual val isDebug: Boolean = false // Swap for DEBUG build config in Xcode via compiler flags
}

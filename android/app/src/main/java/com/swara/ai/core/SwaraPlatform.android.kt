package com.swara.ai.core

import android.os.Build
import com.swara.ai.BuildConfig

/**
 * Phase 2 — SwaraPlatform (Android actual)
 */
actual object SwaraPlatform {
    actual val name: String
        get() = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    actual val isAndroid: Boolean = true
    actual val isIos: Boolean = false
    actual val isDebug: Boolean = BuildConfig.DEBUG
}

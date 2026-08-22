package com.swara.ai.core

/**
 * SwaraPlatform.kt
 */
expect object SwaraPlatform {
    val name: String         // e.g. "Android 13", "iOS 17.0"
    val isAndroid: Boolean
    val isIos: Boolean
    val isDebug: Boolean
}

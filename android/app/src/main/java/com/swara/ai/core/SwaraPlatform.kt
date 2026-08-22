package com.swara.ai.core

/**
 * Phase 2 — KMP Platform Abstraction
 *
 * Shared code can call SwaraPlatform.name or SwaraPlatform.isDebug
 * without importing any Android or iOS SDKs.
 *
 * Each target provides a concrete implementation via expect/actual.
 */
expect object SwaraPlatform {
    val name: String         // e.g. "Android 13", "iOS 17.0"
    val isAndroid: Boolean
    val isIos: Boolean
    val isDebug: Boolean
}

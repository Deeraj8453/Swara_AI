package com.swara.ai.core

/**
 * Phase 2 — KMP Logger (shared expect declaration)
 * Android actual: android.util.Log
 * iOS actual: platform.Foundation.NSLog
 */
expect object SwaraLogger {
    fun v(tag: String, msg: String)
    fun d(tag: String, msg: String)
    fun i(tag: String, msg: String)
    fun w(tag: String, msg: String)
    fun e(tag: String, msg: String, throwable: Throwable? = null)
}

package com.swara.ai.core

/**
 * Phase 2 — KMP Logger (expect declaration)
 *
 * This interface is declared in the shared module. Each target platform
 * provides a concrete `actual` implementation:
 *   • Android  → android.util.Log
 *   • iOS      → NSLog / OSLog
 *
 * All domain-layer code uses this instead of android.util.Log directly,
 * making the shared module compilable for both targets.
 */
expect object SwaraLogger {
    fun v(tag: String, msg: String)
    fun d(tag: String, msg: String)
    fun i(tag: String, msg: String)
    fun w(tag: String, msg: String)
    fun e(tag: String, msg: String, throwable: Throwable? = null)
}

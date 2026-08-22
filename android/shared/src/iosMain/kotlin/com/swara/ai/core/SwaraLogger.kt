package com.swara.ai.core

import platform.Foundation.NSLog

/**
 * Phase 2 — KMP Logger (iOS actual)
 */
actual object SwaraLogger {
    actual fun v(tag: String, msg: String) { NSLog("VERBOSE [$tag] $msg") }
    actual fun d(tag: String, msg: String) { NSLog("DEBUG   [$tag] $msg") }
    actual fun i(tag: String, msg: String) { NSLog("INFO    [$tag] $msg") }
    actual fun w(tag: String, msg: String) { NSLog("WARN    [$tag] $msg") }
    actual fun e(tag: String, msg: String, throwable: Throwable?) {
        NSLog("ERROR   [$tag] $msg" + (throwable?.let { " — ${it.message}" } ?: ""))
    }
}

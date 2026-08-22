package com.swara.ai.core

/**
 * Phase 2 — KMP Logger (iOS actual implementation)
 *
 * This file lives in the iosMain source set.
 * NSLog is bridged from Kotlin via the Kotlin/Native stdlib.
 * For production iOS, consider using OSLog for privacy-safe structured logging.
 */
@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual object SwaraLogger {
    actual fun v(tag: String, msg: String) = NSLog("VERBOSE [$tag]: $msg")
    actual fun d(tag: String, msg: String) = NSLog("DEBUG   [$tag]: $msg")
    actual fun i(tag: String, msg: String) = NSLog("INFO    [$tag]: $msg")
    actual fun w(tag: String, msg: String) = NSLog("WARN    [$tag]: $msg")
    actual fun e(tag: String, msg: String, throwable: Throwable?) {
        NSLog("ERROR   [$tag]: $msg" + (throwable?.let { " — ${it.message}" } ?: ""))
    }
}

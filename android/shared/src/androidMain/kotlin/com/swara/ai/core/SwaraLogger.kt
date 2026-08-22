package com.swara.ai.core

import android.util.Log

/**
 * Phase 2 — KMP Logger (Android actual)
 */
actual object SwaraLogger {
    actual fun v(tag: String, msg: String) { Log.v(tag, msg) }
    actual fun d(tag: String, msg: String) { Log.d(tag, msg) }
    actual fun i(tag: String, msg: String) { Log.i(tag, msg) }
    actual fun w(tag: String, msg: String) { Log.w(tag, msg) }
    actual fun e(tag: String, msg: String, throwable: Throwable?) {
        if (throwable != null) Log.e(tag, msg, throwable) else Log.e(tag, msg)
    }
}

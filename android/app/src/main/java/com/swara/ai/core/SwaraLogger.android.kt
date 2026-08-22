package com.swara.ai.core

import android.util.Log

/**
 * SwaraLogger.android.kt
 */
actual object SwaraLogger {
    actual fun v(tag: String, msg: String) = Log.v(tag, msg).let { Unit }
    actual fun d(tag: String, msg: String) = Log.d(tag, msg).let { Unit }
    actual fun i(tag: String, msg: String) = Log.i(tag, msg).let { Unit }
    actual fun w(tag: String, msg: String) = Log.w(tag, msg).let { Unit }
    actual fun e(tag: String, msg: String, throwable: Throwable?) {
        if (throwable != null) Log.e(tag, msg, throwable) else Log.e(tag, msg)
    }
}

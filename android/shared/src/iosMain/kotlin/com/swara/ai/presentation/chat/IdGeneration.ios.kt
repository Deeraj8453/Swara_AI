package com.swara.ai.presentation.chat

import platform.Foundation.NSUUID
import platform.Foundation.NSDate

/**
 * IdGeneration.ios.kt
 */
actual fun generateSessionId(): String = NSUUID().UUIDString()
actual fun generateMessageId(): String = NSUUID().UUIDString()
actual fun currentTimeMillis(): Long = (NSDate.timeIntervalSinceReferenceDate() * 1000).toLong()


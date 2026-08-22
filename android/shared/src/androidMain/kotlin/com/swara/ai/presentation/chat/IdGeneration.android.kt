package com.swara.ai.presentation.chat

import java.util.UUID

/**
 * IdGeneration.android.kt
 */
actual fun generateSessionId(): String = UUID.randomUUID().toString()
actual fun generateMessageId(): String = UUID.randomUUID().toString()
actual fun currentTimeMillis(): Long = System.currentTimeMillis()


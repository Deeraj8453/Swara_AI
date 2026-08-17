package com.swara.ai

import android.content.Context
import android.os.Bundle
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralised analytics wrapper (Phase 22).
 *
 * Wraps Firebase Analytics with a stable API so call sites are not coupled to
 * the Firebase SDK. Swap the underlying implementation without touching any
 * feature code.
 *
 * All methods are no-ops if Firebase is not initialised (e.g. during tests or
 * when google-services.json is absent).
 */
@Singleton
class AnalyticsManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "Analytics"

        // Standard event names
        const val EVENT_VOICE_USED = "voice_used"
        const val EVENT_WAKE_WORD_TRIGGERED = "wake_word_triggered"
        const val EVENT_MESSAGE_SENT = "message_sent"
        const val EVENT_VISION_USED = "vision_used"
        const val EVENT_LANGUAGE_SWITCHED = "language_switched"
        const val EVENT_SUBSCRIPTION_VIEWED = "subscription_viewed"
        const val EVENT_TOOL_USED = "tool_used"
        const val EVENT_ERROR = "app_error"
        const val EVENT_SESSION_START = "session_start"
    }

    private val firebaseAnalytics: com.google.firebase.analytics.FirebaseAnalytics? by lazy {
        try {
            com.google.firebase.analytics.FirebaseAnalytics.getInstance(context)
        } catch (e: Exception) {
            Log.w(TAG, "Firebase Analytics not available: ${e.message}")
            null
        }
    }

    fun logEvent(name: String, params: Map<String, String> = emptyMap()) {
        try {
            val bundle = Bundle()
            params.forEach { (k, v) -> bundle.putString(k, v) }
            firebaseAnalytics?.logEvent(name, bundle)
            Log.d(TAG, "Event: $name $params")
        } catch (e: Exception) {
            Log.e(TAG, "logEvent failed: ${e.message}")
        }
    }

    fun logVoiceUsed(languageCode: String) =
        logEvent(EVENT_VOICE_USED, mapOf("language" to languageCode))

    fun logWakeWord() = logEvent(EVENT_WAKE_WORD_TRIGGERED)

    fun logMessageSent(charCount: Int) =
        logEvent(EVENT_MESSAGE_SENT, mapOf("char_count" to charCount.toString()))

    fun logVisionUsed(feature: String) =
        logEvent(EVENT_VISION_USED, mapOf("feature" to feature))

    fun logLanguageSwitched(from: String, to: String) =
        logEvent(EVENT_LANGUAGE_SWITCHED, mapOf("from" to from, "to" to to))

    fun logToolUsed(toolName: String) =
        logEvent(EVENT_TOOL_USED, mapOf("tool" to toolName))

    fun logError(errorType: String, message: String) {
        logEvent(EVENT_ERROR, mapOf("type" to errorType, "message" to message.take(100)))
        try {
            com.google.firebase.crashlytics.FirebaseCrashlytics.getInstance()
                .recordException(RuntimeException("$errorType: $message"))
        } catch (_: Exception) {}
    }

    fun setUserId(userId: String) {
        try { firebaseAnalytics?.setUserId(userId) } catch (_: Exception) {}
    }
}

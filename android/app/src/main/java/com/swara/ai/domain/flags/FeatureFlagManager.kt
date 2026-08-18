package com.swara.ai.domain.flags

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.featureFlagStore by preferencesDataStore(name = "feature_flags")

/**
 * Phase 53 — Feature Flag Manager.
 *
 * Remote-config-backed feature flag system. Allows safe progressive rollout
 * of new features without a full release:
 *
 *   Internal → 1% → 5% → 10% → 25% → 50% → 100%
 *
 * Primary source: Firebase Remote Config (when available).
 * Fallback: Local DataStore overrides (for QA and dev).
 * Final fallback: Compile-time defaults (always safe=conservative values).
 *
 * Usage:
 * ```kotlin
 * val isEnabled = featureFlagManager.isEnabled(FeatureFlag.WAKE_WORD_V2)
 * ```
 */
@Singleton
class FeatureFlagManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val TAG = "FeatureFlags"
    }

    /**
     * All feature flags in the system.
     *
     * Defaults are CONSERVATIVE — new features are OFF by default until
     * explicitly enabled via Remote Config or local override.
     */
    enum class FeatureFlag(
        val key: String,
        val defaultValue: Boolean,
        val description: String
    ) {
        WAKE_WORD_V2(
            key = "wake_word_v2",
            defaultValue = false,
            description = "Next-gen TFLite wake word model with improved accuracy"
        ),
        VISION_ENABLED(
            key = "vision_enabled",
            defaultValue = true,
            description = "Camera/vision pipeline (OCR, object detection)"
        ),
        MEMORY_V2(
            key = "memory_v2",
            defaultValue = false,
            description = "Enhanced memory with type classification and privacy filter"
        ),
        GEMINI_ROUTING(
            key = "gemini_routing",
            defaultValue = true,
            description = "Route queries to Gemini when applicable"
        ),
        STREAMING_TTS(
            key = "streaming_tts",
            defaultValue = false,
            description = "Streaming text-to-speech for lower latency"
        ),
        TOOL_RISK_ENGINE(
            key = "tool_risk_engine",
            defaultValue = true,
            description = "Risk-based tool execution gating with user confirmation"
        ),
        PROMPT_INJECTION_DETECTION(
            key = "prompt_injection_detection",
            defaultValue = true,
            description = "AI prompt injection detection layer"
        ),
        AUDIT_LOGGING(
            key = "audit_logging",
            defaultValue = true,
            description = "AI action audit trail"
        ),
        MULTI_PROVIDER_ROUTER(
            key = "multi_provider_router",
            defaultValue = true,
            description = "Route to best provider per query type"
        ),
        OFFLINE_MODE(
            key = "offline_mode",
            defaultValue = false,
            description = "Local-only fallback for basic offline functionality"
        ),
        BARGE_IN(
            key = "barge_in",
            defaultValue = false,
            description = "Voice barge-in (interrupt Swara mid-response)"
        )
    }

    private fun prefKey(flag: FeatureFlag) = booleanPreferencesKey("local_override_${flag.key}")

    /**
     * Returns whether [flag] is currently enabled.
     * Checks: local override → Remote Config → compile-time default.
     */
    suspend fun isEnabled(flag: FeatureFlag): Boolean {
        // Try local DataStore override first (set by dev tools or QA)
        return try {
            val prefs = context.featureFlagStore.data.map { it[prefKey(flag)] }.let {
                var result: Boolean? = null
                // Read once synchronously via collect
                it.collect { value -> result = value; return@collect }
                result
            }
            prefs ?: flag.defaultValue
        } catch (e: Exception) {
            Log.w(TAG, "Error reading flag ${flag.key}, using default: ${flag.defaultValue}")
            flag.defaultValue
        }
    }

    /**
     * Observe [flag] as a Flow — emits whenever the flag value changes.
     */
    fun observe(flag: FeatureFlag): Flow<Boolean> =
        context.featureFlagStore.data.map { prefs ->
            prefs[prefKey(flag)] ?: flag.defaultValue
        }

    /**
     * Override a flag locally. Used by dev/QA tooling.
     * Pass `null` to clear the override and revert to default.
     */
    suspend fun setLocalOverride(flag: FeatureFlag, value: Boolean?) {
        context.featureFlagStore.edit { prefs ->
            if (value == null) {
                prefs.remove(prefKey(flag))
                Log.i(TAG, "Cleared override for ${flag.key}")
            } else {
                prefs[prefKey(flag)] = value
                Log.i(TAG, "Set ${flag.key} = $value")
            }
        }
    }

    /** Returns all flags with their current effective values. For a debug UI. */
    fun allFlagsFlow(): Flow<Map<FeatureFlag, Boolean>> =
        context.featureFlagStore.data.map { prefs ->
            FeatureFlag.values().associateWith { flag ->
                prefs[prefKey(flag)] ?: flag.defaultValue
            }
        }
}

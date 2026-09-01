package com.swara.ai.domain.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * VerificationSessionManager.kt
 *
 * Manages verified owner sessions with automatic expiration, device lock invalidation,
 * and re-verification triggers.
 *
 * This is the central component for session lifecycle management.
 * Platform-independent - shared between Android and iOS.
 */
interface VerificationSessionManager {

    /** Current session state. */
    val sessionState: StateFlow<VerificationSessionState>

    /**
     * Start a new verified owner session.
     *
     * @param userId User identifier
     * @param confidence Verification confidence score
     * @param source Verification source
     */
    suspend fun startSession(
        userId: String,
        confidence: Float,
        source: VerificationSource
    )

    /**
     * Extend the current session (e.g., on successful re-verification).
     *
     * @param additionalMs Additional milliseconds to extend
     */
    suspend fun extendSession(additionalMs: Long)

    /**
     * Invalidate the current session.
     *
     * @param reason Reason for invalidation
     */
    suspend fun invalidateSession(reason: String)

    /**
     * Check if current session is valid and not expired.
     */
    fun isSessionValid(): Boolean

    /**
     * Get remaining session time in milliseconds.
     */
    fun getRemainingTimeMs(): Long

    /** Release resources. */
    fun destroy()
}

// ─── Session State ────────────────────────────────────────────────────────────

sealed interface VerificationSessionState {
    /** No active session */
    object NoSession : VerificationSessionState

    /** Session active and valid */
    data class Active(
        val userId: String,
        val confidence: Float,
        val source: VerificationSource,
        val startedAt: Long,
        val expiresAt: Long
    ) : VerificationSessionState

    /** Session expired */
    data class Expired(val reason: String) : VerificationSessionState

    /** Session invalidated (device lock, logout, etc.) */
    data class Invalidated(val reason: String) : VerificationSessionState

    /** Session requires re-verification (low confidence, sensitive action) */
    data class RequiresReverification(
        val reason: String,
        val previousSource: VerificationSource
    ) : VerificationSessionState
}

// ─── Session Configuration ────────────────────────────────────────────────────

data class SessionConfig(
    val defaultTtlMs: Long = 30 * 60 * 1000,        // 30 minutes
    val lowConfidenceTtlMs: Long = 5 * 60 * 1000,   // 5 minutes
    val unknownSpeakerTtlMs: Long = 2 * 60 * 1000,  // 2 minutes
    val stepUpTtlMs: Long = 5 * 60 * 1000,          // 5 minutes
    val extendOnActivityMs: Long = 5 * 60 * 1000,   // Extend by 5 min on activity
    val maxSessionDurationMs: Long = 4 * 60 * 60 * 1000, // 4 hours max
    val warnBeforeExpiryMs: Long = 2 * 60 * 1000    // Warn 2 min before expiry
) {
    companion object {
        val DEFAULT = SessionConfig()
        val HIGH_SECURITY = SessionConfig(
            defaultTtlMs = 15 * 60 * 1000,      // 15 minutes
            lowConfidenceTtlMs = 2 * 60 * 1000, // 2 minutes
            maxSessionDurationMs = 2 * 60 * 60 * 1000 // 2 hours
        )
        val CONVENIENT = SessionConfig(
            defaultTtlMs = 60 * 60 * 1000,       // 1 hour
            lowConfidenceTtlMs = 10 * 60 * 1000, // 10 minutes
            maxSessionDurationMs = 8 * 60 * 60 * 1000 // 8 hours
        )
    }
}

// ─── Default Implementation ────────────────────────────────────────────────────

class DefaultVerificationSessionManager(
    private val config: SessionConfig = SessionConfig.DEFAULT,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main + Job()),
    private val deviceLockListener: DeviceLockListener? = null
) : VerificationSessionManager {

    private val _sessionState = MutableStateFlow<VerificationSessionState>(
        VerificationSessionState.NoSession
    )
    override val sessionState: StateFlow<VerificationSessionState> = _sessionState

    private var expiryJob: Job? = null
    private var warningJob: Job? = null
    private var maxDurationJob: Job? = null

    init {
        deviceLockListener?.onDeviceLock { reason ->
            scope.launch { invalidateSession(reason) }
        }
    }

    override suspend fun startSession(
        userId: String,
        confidence: Float,
        source: VerificationSource
    ) {
        cancelJobs()

        val now = System.currentTimeMillis()
        val ttl = when (source) {
            VerificationSource.VOICE_HIGH_CONFIDENCE -> config.defaultTtlMs
            VerificationSource.VOICE_LOW_CONFIDENCE -> config.lowConfidenceTtlMs
            VerificationSource.STEP_UP_BIOMETRIC,
            VerificationSource.STEP_UP_PIN -> config.stepUpTtlMs
        }

        val expiresAt = now + ttl.coerceAtMost(config.maxSessionDurationMs)

        _sessionState.value = VerificationSessionState.Active(
            userId = userId,
            confidence = confidence,
            source = source,
            startedAt = now,
            expiresAt = expiresAt
        )

        // Schedule expiry
        expiryJob = scope.launch {
            delay(ttl)
            if (_sessionState.value is VerificationSessionState.Active) {
                _sessionState.value = VerificationSessionState.Expired("Session expired")
            }
        }

        // Schedule warning
        val warningDelay = ttl - config.warnBeforeExpiryMs
        if (warningDelay > 0) {
            warningJob = scope.launch {
                delay(warningDelay)
                // Could emit a warning state here if needed
            }
        }

        // Schedule max duration enforcement
        maxDurationJob = scope.launch {
            delay(config.maxSessionDurationMs)
            if (_sessionState.value is VerificationSessionState.Active) {
                invalidateSession("Maximum session duration reached")
            }
        }
    }

    override suspend fun extendSession(additionalMs: Long) {
        val currentState = _sessionState.value
        if (currentState is VerificationSessionState.Active) {
            val newExpiresAt = (currentState.expiresAt + additionalMs)
                .coerceAtMost(currentState.startedAt + config.maxSessionDurationMs)

            _sessionState.value = currentState.copy(expiresAt = newExpiresAt)

            // Reschedule expiry
            expiryJob?.cancel()
            val remaining = newExpiresAt - System.currentTimeMillis()
            if (remaining > 0) {
                expiryJob = scope.launch {
                    delay(remaining)
                    if (_sessionState.value is VerificationSessionState.Active) {
                        _sessionState.value = VerificationSessionState.Expired("Session expired")
                    }
                }
            }
        }
    }

    override suspend fun invalidateSession(reason: String) {
        cancelJobs()
        val currentState = _sessionState.value
        _sessionState.value = when (currentState) {
            is VerificationSessionState.Active -> VerificationSessionState.Invalidated(reason)
            is VerificationSessionState.RequiresReverification -> VerificationSessionState.Invalidated(reason)
            else -> VerificationSessionState.Invalidated(reason)
        }
    }

    override fun isSessionValid(): Boolean {
        val state = _sessionState.value
        return state is VerificationSessionState.Active && !state.isExpired()
    }

    override fun getRemainingTimeMs(): Long {
        val state = _sessionState.value
        return if (state is VerificationSessionState.Active) {
            maxOf(0L, state.expiresAt - System.currentTimeMillis())
        } else {
            0L
        }
    }

    override fun destroy() {
        cancelJobs()
        scope.cancel()
    }

    private fun cancelJobs() {
        expiryJob?.cancel()
        warningJob?.cancel()
        maxDurationJob?.cancel()
    }

    // Helper extension
    private fun VerificationSessionState.Active.isExpired(): Boolean =
        System.currentTimeMillis() > expiresAt
}

// ─── Device Lock Listener ────────────────────────────────────────────────────

interface DeviceLockListener {
    fun onDeviceLock(callback: (String) -> Unit)
}

/**
 * Android implementation using BroadcastReceiver for screen off/lock events.
 * Place in androidMain.
 */
expect class AndroidDeviceLockListener(
    context: android.content.Context
) : DeviceLockListener
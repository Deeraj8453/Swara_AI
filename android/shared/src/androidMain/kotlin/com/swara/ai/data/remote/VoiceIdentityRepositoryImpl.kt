package com.swara.ai.data.remote

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import com.swara.ai.data.local.TokenStore
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.voice.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * VoiceIdentityRepositoryImpl.kt
 *
 * Android implementation of VoiceIdentityRepository.
 * Uses OkHttpClient directly for REST API calls to the backend.
 * Maintains the OwnerIdentityState machine as single source of truth.
 * Integrates with session manager, device lock listener, and audit logger.
 */
class VoiceIdentityRepositoryImpl(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val authRepository: AuthRepository,
    private val baseUrl: String,
    private val verificationEngine: AndroidSpeakerVerificationEngine,
    private val enrollmentEngine: AndroidVoiceEnrollmentEngine,
    private val embeddingProvider: SpeakerEmbeddingProvider,
    private val audioPreprocessor: AudioPreprocessor,
    private val sessionManager: VerificationSessionManager,
    private val deviceLockListener: DeviceLockListener,
    private val auditLogger: VoiceIdentityAuditLogger,
    private val tokenStore: TokenStore
) : VoiceIdentityRepository {

    companion object {
        private const val TAG = "VoiceIdentityRepo"
        private const val PREFS_NAME = "voice_identity_prefs"
        private const val KEY_EMBEDDING = "encrypted_embedding"
        private const val KEY_STATUS = "voice_identity_status"
        private const val KEY_PROVIDER = "voice_provider"
        private const val KEY_MODEL_VERSION = "voice_model_version"
        private const val KEY_ENROLLMENT_VERSION = "voice_enrollment_version"
        private const val KEY_QUALITY_SCORE = "voice_quality_score"
        private const val KEY_SAMPLE_COUNT = "voice_sample_count"
        private const val KEY_LAST_VERIFIED = "voice_last_verified"
        
        // Verification capture settings
        private const val VERIFICATION_CAPTURE_DURATION_MS = 3000L // 3 seconds
        private const val VERIFICATION_SAMPLE_RATE = 16000
        private const val VERIFICATION_CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val VERIFICATION_AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    }

    // ─── Local State ──────────────────────────────────────────────────────────

    private val _voiceIdentityStatus = MutableStateFlow<VoiceIdentityStatus>(
        VoiceIdentityStatus.NotEnrolled("Not fetched")
    )
    override val voiceIdentityStatus: StateFlow<VoiceIdentityStatus> = _voiceIdentityStatus.asStateFlow()

    private val _verificationState = MutableStateFlow<VerificationState>(
        VerificationState.Unverified("Idle")
    )
    override val verificationState: StateFlow<VerificationState> = _verificationState.asStateFlow()

    private val _enrollmentState = MutableStateFlow<EnrollmentState>(
        EnrollmentState.Cancelled("No active session")
    )
    override val enrollmentState: StateFlow<EnrollmentState> = _enrollmentState.asStateFlow()

    // Owner Identity State Machine - Single Source of Truth
    private val _ownerIdentityState = MutableStateFlow<OwnerIdentityState>(
        OwnerIdentityState.Unenrolled("Not initialized")
    )
    override val ownerIdentityState: StateFlow<OwnerIdentityState> = _ownerIdentityState
        .stateIn(
            scope = CoroutineScope(Dispatchers.Main + Job()),
            started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000),
            initialValue = OwnerIdentityState.Unenrolled("Not initialized")
        )

    // Identity Policy Engine
    private val identityPolicyEngine = DefaultIdentityPolicyEngine()

    // Verification capture state
    private var isCapturingVerification = false
    private val verificationScope = CoroutineScope(Dispatchers.IO + Job())

    private val scope = CoroutineScope(Dispatchers.Main + Job())

    // Forward enrollment engine state
    init {
        scope.launch {
            enrollmentEngine.enrollmentState.collect { state ->
                _enrollmentState.value = state
            }
        }

        // Listen for device lock events to invalidate session
        deviceLockListener.onDeviceLock { reason ->
            scope.launch {
                invalidateVerifiedSession()
                auditLogger.logSessionEvent(SessionAuditEvent(
                    userId = getCurrentUserId() ?: "unknown",
                    deviceId = getDeviceId(),
                    eventType = SessionEventType.INVALIDATED,
                    source = "DEVICE_LOCK",
                    reason = reason
                ))
            }
        }

        // Initialize owner identity state from local status
        initializeOwnerIdentityState()
    }

    // ─── Repository Interface ────────────────────────────────────────────────

    override suspend fun fetchVoiceIdentityStatus(): VoiceIdentityStatus = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: return@withContext VoiceIdentityStatus.NotEnrolled("Not authenticated")
        
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/status")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "fetchVoiceIdentityStatus failed: HTTP ${response.code}")
                    val errorStatus = VoiceIdentityStatus.Error("HTTP ${response.code}")
                    updateLocalStatus(errorStatus)
                    return@withContext errorStatus
                }
                val status = parseVoiceIdentityStatus(body)
                updateLocalStatus(status)
                return@withContext status
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch voice identity status", e)
            val errorStatus = VoiceIdentityStatus.Error(e.message ?: "Failed to fetch status")
            updateLocalStatus(errorStatus)
            return@withContext errorStatus
        }
    }

    override suspend fun startEnrollment(provider: String): String = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: throw IllegalStateException("Not authenticated")
        
        try {
            val jsonBody = JSONObject().apply { put("provider", provider) }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/enroll/start")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "startEnrollment failed: HTTP ${response.code}")
                    throw RuntimeException("HTTP ${response.code}: $body")
                }
                val json = JSONObject(body)
                val sessionId = json.getString("session_id")
                
                // Also start local enrollment engine
                enrollmentEngine.startEnrollment(provider)
                
                // Update owner identity state
                _ownerIdentityState.value = OwnerIdentityState.Enrolling(
                    sessionId = sessionId,
                    samplesCollected = 0,
                    samplesRequired = 3
                )
                
                return@withContext sessionId
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start enrollment", e)
            _ownerIdentityState.value = OwnerIdentityState.Error(e.message ?: "Failed to start enrollment")
            throw RuntimeException("Failed to start enrollment: ${e.message}", e)
        }
    }

    override suspend fun submitEnrollmentSample(sessionId: String, audioBase64: String): SampleResult = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: throw IllegalStateException("Not authenticated")
        
        try {
            val jsonBody = JSONObject().apply {
                put("session_id", sessionId)
                put("audio_base64", audioBase64)
            }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/enroll/sample")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "submitEnrollmentSample failed: HTTP ${response.code}")
                    return@withContext SampleResult(
                        accepted = false,
                        sampleIndex = 0,
                        qualityScore = null,
                        message = "HTTP ${response.code}"
                    )
                }
                val json = JSONObject(body)
                return@withContext SampleResult(
                    accepted = true,
                    sampleIndex = json.getInt("sample_index"),
                    qualityScore = json.optDouble("quality_score", 0.0).toFloat(),
                    message = json.getString("message")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to submit enrollment sample", e)
            return@withContext SampleResult(
                accepted = false,
                sampleIndex = 0,
                qualityScore = null,
                message = e.message ?: "Failed to submit sample"
            )
        }
    }

    override suspend fun completeEnrollment(sessionId: String): EnrollmentResult = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: throw IllegalStateException("Not authenticated")
        val userId = getCurrentUserId() ?: throw IllegalStateException("Not authenticated")
        val deviceId = getDeviceId()

        try {
            val jsonBody = JSONObject().apply { put("session_id", sessionId) }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/enroll/complete")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "completeEnrollment failed: HTTP ${response.code}")
                    _ownerIdentityState.value = OwnerIdentityState.Error("HTTP ${response.code}")
                    return@withContext EnrollmentResult(
                        success = false,
                        voiceIdentityStatus = null,
                        message = "HTTP ${response.code}"
                    )
                }
                val json = JSONObject(body)
                val voiceIdentityJson = json.getJSONObject("voice_identity")
                val status = parseVoiceIdentityStatus(voiceIdentityJson.toString())
                updateLocalStatus(status)

                // Store embedding locally for offline verification
                val embeddingBase64 = voiceIdentityJson.optString("embedding", null)
                embeddingBase64?.let {
                    storeLocalEmbedding(Base64.decode(it, Base64.DEFAULT))
                }

                // Update owner identity state
                if (status is VoiceIdentityStatus.Enrolled) {
                    updateOwnerIdentityStateEnrolled(status)
                    
                    scope.launch {
                        auditLogger.logEnrollmentEvent(EnrollmentAuditEvent(
                            userId = userId,
                            deviceId = deviceId,
                            eventType = EnrollmentEventType.COMPLETED,
                            provider = status.provider,
                            sampleCount = status.sampleCount,
                            qualityScore = status.qualityScore,
                            modelVersion = embeddingProvider.modelVersion,
                            enrollmentVersion = status.enrollmentVersion,
                            success = true
                        ))
                    }
                }

                EnrollmentResult(
                    success = true,
                    voiceIdentityStatus = status as? VoiceIdentityStatus.Enrolled,
                    message = json.getString("message")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to complete enrollment", e)
            _ownerIdentityState.value = OwnerIdentityState.Error(e.message ?: "Failed to complete enrollment")

            scope.launch {
                auditLogger.logEnrollmentEvent(EnrollmentAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = EnrollmentEventType.COMPLETED,
                    provider = "android_default",
                    modelVersion = embeddingProvider.modelVersion,
                    success = false,
                    errorMessage = e.message
                ))
            }

            return@withContext EnrollmentResult(
                success = false,
                voiceIdentityStatus = null,
                message = e.message ?: "Failed to complete enrollment"
            )
        }
    }

    override suspend fun cancelEnrollment(sessionId: String) = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: return@withContext
        
        try {
            val jsonBody = JSONObject().apply { put("session_id", sessionId) }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/enroll/cancel")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(request).execute().use { response ->
                // Best effort
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cancel enrollment on backend", e)
        }
        
        enrollmentEngine.cancelEnrollment(sessionId)
        _ownerIdentityState.value = OwnerIdentityState.EnrollmentRequired
    }

    override suspend fun verifySpeaker(audioBase64: String): VerificationResult = withContext(Dispatchers.IO) {
        // Decode audio
        val audioData = Base64.decode(audioBase64, Base64.DEFAULT)
        val userId = getCurrentUserId() ?: return@withContext VerificationResult(
            state = VerificationState.Error("Not authenticated"),
            confidence = 0f,
            requiresStepUp = true,
            message = "Not authenticated"
        )
        val deviceId = getDeviceId()

        // Try local verification first if embedding is cached
        val localEmbedding = getLocalEmbedding()
        if (localEmbedding != null) {
            val localResult = verificationEngine.verify(audioData, localEmbedding)
            _verificationState.value = localResult.state
            updateOwnerIdentityStateFromVerification(localResult)

            // Audit log
            scope.launch {
                auditLogger.logVerificationEvent(VerificationAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = when (localResult.state) {
                        is VerificationState.Verified -> VerificationEventType.SUCCESS
                        is VerificationState.LowConfidence -> VerificationEventType.LOW_CONFIDENCE
                        is VerificationState.UnknownSpeaker -> VerificationEventType.UNKNOWN_SPEAKER
                        else -> VerificationEventType.FAILED
                    },
                    confidence = localResult.confidence,
                    state = localResult.state.toString(),
                    requiresStepUp = localResult.requiresStepUp,
                    modelVersion = embeddingProvider.modelVersion,
                    audioDurationMs = (audioData.size / 32).toLong(), // 16kHz 16-bit mono
                    success = localResult.state is VerificationState.Verified
                ))
            }

            return@withContext localResult
        }

        // Fallback to backend verification
        val token = authRepository.getAccessToken() ?: throw IllegalStateException("Not authenticated")

        try {
            val jsonBody = JSONObject().apply { put("audio_base64", audioBase64) }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/verify")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "verifySpeaker failed: HTTP ${response.code}")
                    val errorResult = VerificationResult(
                        state = VerificationState.Error("HTTP ${response.code}"),
                        confidence = 0f,
                        requiresStepUp = true,
                        message = "Verification failed"
                    )
                    _verificationState.value = errorResult.state
                    updateOwnerIdentityStateFromVerification(errorResult)

                    scope.launch {
                        auditLogger.logVerificationEvent(VerificationAuditEvent(
                            userId = userId,
                            deviceId = deviceId,
                            eventType = VerificationEventType.FAILED,
                            confidence = 0f,
                            state = "ERROR",
                            requiresStepUp = true,
                            modelVersion = embeddingProvider.modelVersion,
                            audioDurationMs = (audioData.size / 32).toLong(),
                            success = false,
                            errorMessage = "HTTP ${response.code}"
                        ))
                    }

                    return@withContext errorResult
                }
                val json = JSONObject(body)
                val result = parseVerificationResponse(json)
                _verificationState.value = result.state
                updateOwnerIdentityStateFromVerification(result)

                scope.launch {
                    auditLogger.logVerificationEvent(VerificationAuditEvent(
                        userId = userId,
                        deviceId = deviceId,
                        eventType = when (result.state) {
                            is VerificationState.Verified -> VerificationEventType.SUCCESS
                            is VerificationState.LowConfidence -> VerificationEventType.LOW_CONFIDENCE
                            is VerificationState.UnknownSpeaker -> VerificationEventType.UNKNOWN_SPEAKER
                            else -> VerificationEventType.FAILED
                        },
                        confidence = result.confidence,
                        state = result.state.toString(),
                        requiresStepUp = result.requiresStepUp,
                        modelVersion = embeddingProvider.modelVersion,
                        audioDurationMs = (audioData.size / 32).toLong(),
                        success = result.state is VerificationState.Verified
                    ))
                }

                return@withContext result
            }
        } catch (e: Exception) {
            Log.e(TAG, "Speaker verification failed", e)
            val errorResult = VerificationResult(
                state = VerificationState.Error(e.message ?: "Verification failed"),
                confidence = 0f,
                requiresStepUp = true,
                message = e.message ?: "Verification failed"
            )
            _verificationState.value = errorResult.state
            updateOwnerIdentityStateFromVerification(errorResult)

            scope.launch {
                auditLogger.logVerificationEvent(VerificationAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = VerificationEventType.FAILED,
                    confidence = 0f,
                    state = "ERROR",
                    requiresStepUp = true,
                    modelVersion = embeddingProvider.modelVersion,
                    audioDurationMs = (audioData.size / 32).toLong(),
                    success = false,
                    errorMessage = e.message
                ))
            }

            return@withContext errorResult
        }
    }

    override suspend fun captureAndVerifySpeaker(): OwnerIdentityState = withContext(Dispatchers.IO) {
        // Check if enrolled
        val currentStatus = _voiceIdentityStatus.value
        if (currentStatus !is VoiceIdentityStatus.Enrolled) {
            return@withContext OwnerIdentityState.EnrollmentRequired
        }

        // Capture verification audio
        _ownerIdentityState.value = OwnerIdentityState.Verifying

        val audioData = captureVerificationAudio()
        if (audioData.isEmpty()) {
            val errorState = OwnerIdentityState.Error("Failed to capture verification audio")
            _ownerIdentityState.value = errorState
            return@withContext _ownerIdentityState.value
        }

        val userId = getCurrentUserId() ?: return@withContext OwnerIdentityState.Error("Not authenticated")
        val deviceId = getDeviceId()

        // Verify locally first
        val localEmbedding = getLocalEmbedding()
        if (localEmbedding != null) {
            val localResult = verificationEngine.verify(audioData, localEmbedding)
            _verificationState.value = localResult.state
            updateOwnerIdentityStateFromVerification(localResult)

            // Start session if verified
            if (localResult.state is VerificationState.Verified) {
                val source = if (localResult.confidence >= 0.75f) VerificationSource.VOICE_HIGH_CONFIDENCE else VerificationSource.VOICE_LOW_CONFIDENCE
                sessionManager.startSession(userId, localResult.confidence, source)

                scope.launch {
                    auditLogger.logSessionEvent(SessionAuditEvent(
                        userId = userId,
                        deviceId = deviceId,
                        eventType = SessionEventType.STARTED,
                        source = source.name
                    ))
                }
            }

            return@withContext _ownerIdentityState.value
        }

        // Fallback to backend
        val audioBase64 = Base64.encodeToString(audioData, Base64.DEFAULT)
        val result = verifySpeaker(audioBase64)
        updateOwnerIdentityStateFromVerification(result)

        // Start session if verified
        if (result.state is VerificationState.Verified) {
            val source = if (result.confidence >= 0.75f) VerificationSource.VOICE_HIGH_CONFIDENCE else VerificationSource.VOICE_LOW_CONFIDENCE
            sessionManager.startSession(userId, result.confidence, source)

            scope.launch {
                auditLogger.logSessionEvent(SessionAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = SessionEventType.STARTED,
                    source = source.name
                ))
            }
        }

        return@withContext _ownerIdentityState.value
    }

    override suspend fun deleteVoiceIdentity(): Boolean = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: return@withContext false
        val userId = getCurrentUserId() ?: return@withContext false
        val deviceId = getDeviceId()

        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/")
                .addHeader("Authorization", "Bearer $token")
                .delete()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 204) {
                    Log.w(TAG, "deleteVoiceIdentity failed: HTTP ${response.code}")
                    return@withContext false
                }
            }
            clearLocalEmbedding()
            updateLocalStatus(VoiceIdentityStatus.NotEnrolled("Deleted"))
            _ownerIdentityState.value = OwnerIdentityState.Unenrolled("Voice identity deleted")
            sessionManager.invalidateSession("Voice identity deleted")

            scope.launch {
                auditLogger.logEnrollmentEvent(EnrollmentAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = EnrollmentEventType.DELETED,
                    provider = "android_default",
                    modelVersion = embeddingProvider.modelVersion,
                    success = true
                ))
            }

            return@withContext true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete voice identity", e)

            scope.launch {
                auditLogger.logEnrollmentEvent(EnrollmentAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = EnrollmentEventType.DELETED,
                    provider = "android_default",
                    modelVersion = embeddingProvider.modelVersion,
                    success = false,
                    errorMessage = e.message
                ))
            }

            return@withContext false
        }
    }

    override suspend fun reEnroll(provider: String): String = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken() ?: throw IllegalStateException("Not authenticated")
        val userId = getCurrentUserId() ?: throw IllegalStateException("Not authenticated")
        val deviceId = getDeviceId()

        try {
            val jsonBody = JSONObject().apply { put("provider", provider) }
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice-identity/re-enroll")
                .addHeader("Authorization", "Bearer $token")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    Log.w(TAG, "reEnroll failed: HTTP ${response.code}")
                    throw RuntimeException("HTTP ${response.code}: $body")
                }
                val json = JSONObject(body)
                val sessionId = json.getString("session_id")

                // Also start local enrollment
                enrollmentEngine.startEnrollment(provider)

                _ownerIdentityState.value = OwnerIdentityState.Enrolling(
                    sessionId = sessionId,
                    samplesCollected = 0,
                    samplesRequired = 3
                )

                scope.launch {
                    auditLogger.logEnrollmentEvent(EnrollmentAuditEvent(
                        userId = userId,
                        deviceId = deviceId,
                        eventType = EnrollmentEventType.RE_ENROLLMENT_STARTED,
                        provider = provider,
                        modelVersion = embeddingProvider.modelVersion,
                        success = true
                    ))
                }

                return@withContext sessionId
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start re-enrollment", e)
            _ownerIdentityState.value = OwnerIdentityState.Error(e.message ?: "Failed to start re-enrollment")

            scope.launch {
                auditLogger.logEnrollmentEvent(EnrollmentAuditEvent(
                    userId = userId,
                    deviceId = deviceId,
                    eventType = EnrollmentEventType.RE_ENROLLMENT_STARTED,
                    provider = provider,
                    modelVersion = embeddingProvider.modelVersion,
                    success = false,
                    errorMessage = e.message
                ))
            }

            throw RuntimeException("Failed to start re-enrollment: ${e.message}", e)
        }
    }

    override suspend fun getLocalEmbedding(): ByteArray? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = prefs.getString(KEY_EMBEDDING, null)
        encoded?.let { Base64.decode(it, Base64.DEFAULT) }
    }

    override suspend fun storeLocalEmbedding(embedding: ByteArray) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = Base64.encodeToString(embedding, Base64.DEFAULT)
        prefs.edit().putString(KEY_EMBEDDING, encoded).apply()
        Log.d(TAG, "Stored local embedding (${embedding.size} bytes)")
        Unit
    }

    override suspend fun clearLocalEmbedding() = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_EMBEDDING).apply()
        Log.d(TAG, "Cleared local embedding")
        Unit
    }

    override suspend fun checkActionAccess(actionSensitivity: ActionSensitivity, actionName: String): IdentityPolicyDecision {
        val currentState = _ownerIdentityState.value
        return identityPolicyEngine.checkAccess(currentState, actionSensitivity, actionName)
    }

    override suspend fun invalidateVerifiedSession() {
        _ownerIdentityState.value = OwnerIdentityState.Unenrolled("Session invalidated")
    }

    override fun getActiveSessionId(): String? {
        return enrollmentEngine.getActiveSessionId()
    }

    // ─── Private Helpers ──────────────────────────────────────────────────────

    private fun initializeOwnerIdentityState() {
        val status = _voiceIdentityStatus.value
        when (status) {
            is VoiceIdentityStatus.Enrolled -> updateOwnerIdentityStateEnrolled(status)
            is VoiceIdentityStatus.NotEnrolled -> _ownerIdentityState.value = OwnerIdentityState.Unenrolled(status.reason)
            is VoiceIdentityStatus.Disabled -> _ownerIdentityState.value = OwnerIdentityState.Unenrolled("Disabled")
            is VoiceIdentityStatus.Error -> _ownerIdentityState.value = OwnerIdentityState.Error(status.message)
            else -> _ownerIdentityState.value = OwnerIdentityState.EnrollmentRequired
        }
    }

    private fun updateOwnerIdentityStateEnrolled(status: VoiceIdentityStatus.Enrolled) {
        // Default to requiring verification - will be updated on actual verification
        _ownerIdentityState.value = OwnerIdentityState.UnknownSpeaker(
            confidence = 0f,
            sessionExpiresAt = System.currentTimeMillis() + 2 * 60 * 1000 // 2 min for unknown
        )
    }

    private fun updateOwnerIdentityStateFromVerification(result: VerificationResult) {
        val now = System.currentTimeMillis()
        val verifiedSessionTtl = 30 * 60 * 1000L // 30 minutes
        val lowConfidenceTtl = 5 * 60 * 1000L // 5 minutes
        val unknownSpeakerTtl = 2 * 60 * 1000L // 2 minutes

        _ownerIdentityState.value = when (result.state) {
            is VerificationState.Verified -> OwnerIdentityState.VerifiedOwner(
                confidence = result.confidence,
                verifiedAt = now,
                sessionExpiresAt = now + verifiedSessionTtl
            )
            is VerificationState.LowConfidence -> OwnerIdentityState.LowConfidence(
                confidence = result.confidence,
                requiresStepUp = result.requiresStepUp,
                sessionExpiresAt = now + lowConfidenceTtl
            )
            is VerificationState.UnknownSpeaker -> OwnerIdentityState.UnknownSpeaker(
                confidence = result.confidence,
                sessionExpiresAt = now + unknownSpeakerTtl
            )
            is VerificationState.EnrollmentRequired -> OwnerIdentityState.EnrollmentRequired
            is VerificationState.Error -> OwnerIdentityState.Error(result.message)
            else -> OwnerIdentityState.Error("Unknown verification state")
        }
    }

    private fun captureVerificationAudio(): ByteArray {
        val minBufferSize = AudioRecord.getMinBufferSize(
            VERIFICATION_SAMPLE_RATE,
            VERIFICATION_CHANNEL_CONFIG,
            VERIFICATION_AUDIO_FORMAT
        )
        val bufferSize = maxOf(minBufferSize, VERIFICATION_SAMPLE_RATE * 2 * 2) // ~2 seconds buffer
        
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            VERIFICATION_SAMPLE_RATE,
            VERIFICATION_CHANNEL_CONFIG,
            VERIFICATION_AUDIO_FORMAT,
            bufferSize
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialise for verification capture")
            return ByteArray(0)
        }

        record.startRecording()
        val targetBytes = (VERIFICATION_SAMPLE_RATE * 2 * (VERIFICATION_CAPTURE_DURATION_MS / 1000)).toInt() // 16-bit = 2 bytes
        val audioBuffer = ByteArray(targetBytes)
        var totalRead = 0

        try {
            while (totalRead < targetBytes) {
                val read = record.read(audioBuffer, totalRead, targetBytes - totalRead)
                if (read > 0) {
                    totalRead += read
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e(TAG, "AudioRecord read error: $read")
                    break
                }
            }
        } finally {
            record.stop()
            record.release()
        }

        if (totalRead > 0) {
            return audioBuffer.copyOf(totalRead)
        }
        return ByteArray(0)
    }

    private fun updateLocalStatus(status: VoiceIdentityStatus) {
        _voiceIdentityStatus.value = status
        persistStatus(status)
        initializeOwnerIdentityState()
    }

    private fun persistStatus(status: VoiceIdentityStatus) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        
        when (status) {
            is VoiceIdentityStatus.NotEnrolled -> {
                editor.putString(KEY_STATUS, "NOT_ENROLLED")
                editor.remove(KEY_PROVIDER)
                editor.remove(KEY_MODEL_VERSION)
                editor.remove(KEY_ENROLLMENT_VERSION)
                editor.remove(KEY_QUALITY_SCORE)
                editor.remove(KEY_SAMPLE_COUNT)
                editor.remove(KEY_LAST_VERIFIED)
            }
            is VoiceIdentityStatus.Enrolled -> {
                editor.putString(KEY_STATUS, "ENROLLED")
                editor.putString(KEY_PROVIDER, status.provider)
                editor.putString(KEY_MODEL_VERSION, status.modelVersion)
                editor.putInt(KEY_ENROLLMENT_VERSION, status.enrollmentVersion)
                status.qualityScore?.let { editor.putFloat(KEY_QUALITY_SCORE, it) }
                editor.putInt(KEY_SAMPLE_COUNT, status.sampleCount)
                editor.putLong(KEY_LAST_VERIFIED, status.lastVerifiedAt ?: 0)
            }
            is VoiceIdentityStatus.Disabled -> {
                editor.putString(KEY_STATUS, "DISABLED")
            }
            is VoiceIdentityStatus.Error -> {
                editor.putString(KEY_STATUS, "ERROR")
            }
            else -> {
                editor.putString(KEY_STATUS, "ENROLLING")
            }
        }
        editor.apply()
    }

    private fun parseVoiceIdentityStatus(jsonStr: String): VoiceIdentityStatus {
        val json = JSONObject(jsonStr)
        val status = json.getString("status")
        
        return when (status) {
            "ENROLLED" -> VoiceIdentityStatus.Enrolled(
                provider = json.getString("provider"),
                modelVersion = json.getString("model_version"),
                enrollmentVersion = json.getInt("enrollment_version"),
                qualityScore = json.optDouble("quality_score", 0.0).toFloat(),
                sampleCount = json.getInt("sample_count"),
                lastVerifiedAt = json.optLong("last_verified_at", 0).takeIf { it > 0 }
            )
            "NOT_ENROLLED" -> VoiceIdentityStatus.NotEnrolled()
            "DISABLED" -> VoiceIdentityStatus.Disabled
            "ERROR" -> VoiceIdentityStatus.Error(json.optString("message", "Unknown error"))
            else -> VoiceIdentityStatus.Enrolling
        }
    }

    private fun parseVerificationResponse(json: JSONObject): VerificationResult {
        val stateStr = json.getString("state")
        val confidence = json.optDouble("confidence", 0.0).toFloat()
        val requiresStepUp = json.optBoolean("requires_step_up", true)
        val message = json.getString("message")
        
        val state = when (stateStr) {
            "VERIFIED" -> VerificationState.Verified(confidence)
            "LOW_CONFIDENCE" -> VerificationState.LowConfidence(confidence, requiresStepUp)
            "UNKNOWN_SPEAKER" -> VerificationState.UnknownSpeaker(confidence)
            "ENROLLMENT_REQUIRED" -> VerificationState.EnrollmentRequired(message)
            else -> VerificationState.Error(message)
        }
        
        return VerificationResult(state, confidence, requiresStepUp, message)
    }

    private suspend fun getCurrentUserId(): String? {
        return authRepository.getAccessToken()?.let { "user_id_from_token" }
    }

    private fun getDeviceId(): String {
        return "android_device_id"
    }
}
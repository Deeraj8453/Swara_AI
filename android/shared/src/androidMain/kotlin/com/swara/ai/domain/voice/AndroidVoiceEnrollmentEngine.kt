package com.swara.ai.domain.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * AndroidVoiceEnrollmentEngine.kt
 *
 * Android implementation of VoiceEnrollmentEngine.
 * Manages enrollment sessions, sample collection, and embedding generation.
 * Integrates with AudioPreprocessor for quality validation.
 */
class AndroidVoiceEnrollmentEngine(
    private val context: Context,
    private val verificationEngine: AndroidSpeakerVerificationEngine,
    private val embeddingProvider: SpeakerEmbeddingProvider,
    private val audioPreprocessor: AudioPreprocessor? = null,
    private val config: VerificationConfig = VerificationConfig.DEFAULT
) : VoiceEnrollmentEngine {

    companion object {
        private const val TAG = "VoiceEnrollmentEngine"
        private const val SESSION_TTL_MINUTES = 10
    }

    private val _enrollmentState = MutableStateFlow<EnrollmentState>(
        EnrollmentState.Cancelled("No active session")
    )
    override val enrollmentState: StateFlow<EnrollmentState> = _enrollmentState

    // In-memory session store (use DataStore/Room for persistence across process death)
    private val sessions = ConcurrentHashMap<String, EnrollmentSession>()

    private inner class EnrollmentSession(
        val sessionId: String,
        val provider: String,
        val samples: MutableList<ByteArray> = mutableListOf(),
        val createdAt: Long = System.currentTimeMillis()
    ) {
        fun isExpired(): Boolean {
            return System.currentTimeMillis() - createdAt > SESSION_TTL_MINUTES * 60 * 1000L
        }
        
        fun canAcceptSample(): Boolean = samples.size < config.enrollmentMaxSamples && !isExpired()
        fun isComplete(): Boolean = samples.size >= config.enrollmentMinSamples
    }

    override suspend fun startEnrollment(provider: String): String = withContext(Dispatchers.IO) {
        cleanupExpiredSessions()
        
        val sessionId = java.util.UUID.randomUUID().toString()
        val session = EnrollmentSession(sessionId, provider)
        sessions[sessionId] = session
        
        _enrollmentState.value = EnrollmentState.InProgress(
            sessionId = sessionId,
            samplesCollected = 0,
            samplesRequired = config.enrollmentMinSamples,
            currentSampleQuality = null
        )
        
        Log.d(TAG, "Started enrollment session: $sessionId (provider: $provider)")
        sessionId
    }

    override suspend fun submitSample(sessionId: String, audioData: ByteArray): SampleResult = withContext(Dispatchers.IO) {
        val session = sessions[sessionId] ?: return@withContext SampleResult(
            accepted = false,
            sampleIndex = 0,
            qualityScore = null,
            message = "Session not found or expired"
        )

        if (session.isExpired()) {
            sessions.remove(sessionId)
            _enrollmentState.value = EnrollmentState.Failed("Session expired")
            return@withContext SampleResult(
                accepted = false,
                sampleIndex = session.samples.size,
                qualityScore = null,
                message = "Session expired"
            )
        }

        if (!session.canAcceptSample()) {
            return@withContext SampleResult(
                accepted = false,
                sampleIndex = session.samples.size,
                qualityScore = null,
                message = "Maximum samples reached or session expired"
            )
        }

        // Preprocess audio if preprocessor available
        val processedAudio = audioPreprocessor?.let { preprocessor ->
            preprocessor.process(audioData, AudioFormat.STANDARD_16KHZ_MONO).audioData
        } ?: audioData

        // Validate audio quality
        val quality = embeddingProvider.validateAudioQuality(processedAudio)
        if (!quality.isValid) {
            return@withContext SampleResult(
                accepted = false,
                sampleIndex = session.samples.size,
                qualityScore = null,
                message = quality.errorMessage!!
            )
        }

        // Accept sample
        session.samples.add(processedAudio)
        val sampleIndex = session.samples.size
        val samplesRemaining = maxOf(0, config.enrollmentMinSamples - sampleIndex)

        // Normalize quality score (0-1)
        val normalizedQuality = (quality.rms / 5000f).coerceIn(0f, 1f)

        _enrollmentState.value = EnrollmentState.SampleAccepted(
            sampleIndex = sampleIndex,
            qualityScore = normalizedQuality,
            samplesRemaining = samplesRemaining
        )

        Log.d(TAG, "Accepted sample $sampleIndex/${session.samples.size} for session $sessionId (RMS: ${quality.rms}, Quality: $normalizedQuality)")
        
        return@withContext SampleResult(
            accepted = true,
            sampleIndex = sampleIndex,
            qualityScore = normalizedQuality,
            message = if (sampleIndex < config.enrollmentMinSamples) {
                "Sample $sampleIndex accepted. $samplesRemaining more needed."
            } else {
                "Minimum samples reached. You can complete enrollment."
            }
        )
    }

    override suspend fun completeEnrollment(sessionId: String): EnrollmentResult = withContext(Dispatchers.IO) {
        val session = sessions.remove(sessionId) ?: return@withContext EnrollmentResult(
            success = false,
            voiceIdentityStatus = null,
            message = "Session not found"
        )

        if (!session.isComplete()) {
            _enrollmentState.value = EnrollmentState.Failed("Insufficient samples")
            return@withContext EnrollmentResult(
                success = false,
                voiceIdentityStatus = null,
                message = "Need at least ${config.enrollmentMinSamples} samples"
            )
        }

        try {
            // Generate embedding from collected samples
            val embedding = verificationEngine.generateEmbedding(session.samples)
            
            // Encrypt for storage
            val encryptedEmbedding = embeddingProvider.encryptEmbedding(embedding, "current_user") // User ID passed at call site
            
            val enrolledStatus = VoiceIdentityStatus.Enrolled(
                provider = session.provider,
                modelVersion = embeddingProvider.modelVersion,
                enrollmentVersion = 1,
                qualityScore = calculateOverallQuality(session.samples),
                sampleCount = session.samples.size,
                lastVerifiedAt = null
            )

            _enrollmentState.value = EnrollmentState.Completed(enrolledStatus)
            
            Log.d(TAG, "Enrollment completed for session $sessionId with ${session.samples.size} samples")
            
            EnrollmentResult(
                success = true,
                voiceIdentityStatus = enrolledStatus,
                message = "Voice identity enrolled successfully"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Enrollment completion failed", e)
            _enrollmentState.value = EnrollmentState.Failed(e.message ?: "Enrollment failed")
            EnrollmentResult(
                success = false,
                voiceIdentityStatus = null,
                message = e.message ?: "Enrollment failed"
            )
        }
    }

    override suspend fun cancelEnrollment(sessionId: String) = withContext(Dispatchers.IO) {
        sessions.remove(sessionId)
        _enrollmentState.value = EnrollmentState.Cancelled("Enrollment cancelled by user")
        Log.d(TAG, "Cancelled enrollment session: $sessionId")
        Unit
    }

    override fun hasActiveSession(): Boolean {
        cleanupExpiredSessions()
        return sessions.isNotEmpty()
    }

    override fun getActiveSessionId(): String? {
        cleanupExpiredSessions()
        return sessions.keys.firstOrNull()
    }

    override fun destroy() {
        sessions.clear()
        _enrollmentState.value = EnrollmentState.Cancelled("Engine destroyed")
    }

    private fun cleanupExpiredSessions() {
        val expiredKeys = sessions.entries
            .filter { it.value.isExpired() }
            .map { it.key }
        for (key in expiredKeys) {
            sessions.remove(key)
        }
    }

    private fun calculateOverallQuality(samples: List<ByteArray>): Float {
        if (samples.isEmpty()) return 0f
        var totalRms = 0f
        for (sample in samples) {
            totalRms += embeddingProvider.validateAudioQuality(sample).rms
        }
        return (totalRms / samples.size / 5000f).coerceIn(0f, 1f)
    }
}
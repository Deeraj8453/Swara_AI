package com.swara.ai.presentation.voiceidentity

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavController
import com.swara.ai.domain.voice.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * VoiceVerificationTestScreen.kt
 *
 * Screen for testing voice verification.
 * Records a short sample and verifies against enrolled profile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceVerificationTestScreen(
    navController: NavController,
    viewModel: VoiceIdentityViewModel = viewModel()
) {
    val ownerIdentityState by viewModel.ownerIdentityState.collectAsState()
    val isVerifying by viewModel.isVerifying.collectAsState()
    val context = LocalContext.current

    // Recording state
    var audioRecord by remember { mutableStateOf<AudioRecord?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordedAudio by remember { mutableStateOf<ByteArray?>(null) }
    val recordingScope = remember { CoroutineScope(Job() + Dispatchers.IO) }

    // Audio visualizer state
    var audioAmplitude by remember { mutableStateOf(0f) }
    var visualizerJob by remember { mutableStateOf<Job?>(null) }

    // Audio configuration
    private val SAMPLE_RATE = 16000
    private val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private val VERIFICATION_DURATION_MS = 3000L // 3 seconds

    // Result state
    var verificationResult by remember { mutableStateOf<String?>(null) }
    var verificationConfidence by remember { mutableStateOf<Float?>(null) }

    // Cleanup on leave
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            stopRecording()
            visualizerJob?.cancel()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.IconButton(onClick = { navController.popBackStack() }) {
                androidx.compose.material.Icon(
                    imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Voice Verification Test", style = MaterialTheme.typography.headlineMedium)
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Current Identity State
        IdentityModeIndicator(ownerIdentityState = ownerIdentityState)

        Spacer(modifier = Modifier.height(24.dp))

        // Test Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(24.dp)) {
                // Instruction
                Text(
                    text = "Speak naturally for 3 seconds to test verification",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))

                // Audio visualizer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.height((50.dp * audioAmplitude).coerceAtLeast(4.dp)),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width((100.dp * audioAmplitude).coerceAtLeast(20.dp))
                                    .height(8.dp)
                                    .background(MaterialTheme.colorScheme.primary, androidx.compose.ui.graphics.CornerRadius(4.dp))
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (isRecording) "Recording... Speak now" else if (isVerifying) "Verifying..." else "Tap to start verification test",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))

                // Action button
                if (isRecording) {
                    Button(
                        onClick = { stopAndVerify() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Stop & Verify")
                    }
                } else if (isVerifying) {
                    androidx.compose.material3.ProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Button(
                        onClick = { startRecording() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start Verification Test")
                    }
                }

                // Result display
                verificationResult?.let { result ->
                    Spacer(modifier = Modifier.height(16.dp))
                    VerificationResultCard(
                        result = result,
                        confidence = verificationConfidence
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Info
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("About Verification", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "• This tests if Swara recognizes your enrolled voice\n" +
                           "• High confidence (≥75%): Full access granted\n" +
                           "• Medium confidence (50-75%): Limited access, step-up for sensitive actions\n" +
                           "• Low confidence (<50%): Public mode only\n" +
                           "• Results are not stored - this is a test only",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // ─── Recording Functions ────────────────────────────────────────────────

    private fun startRecording() {
        if (isRecording) return
        verificationResult = null
        verificationConfidence = null

        recordingScope.launch(Dispatchers.IO) {
            try {
                val minBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT
                )
                val bufferSize = maxOf(minBufferSize, SAMPLE_RATE * 2 * 4) // 4 seconds buffer

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord failed to initialise")
                }

                audioRecord = recorder
                recorder.startRecording()
                isRecording = true
                recordedAudio = null

                // Start visualizer
                startVisualizer(recorder)
                // Capture audio for verification duration
                captureVerificationAudio(recorder)
                Log.d("VoiceVerificationTest", "AudioRecord started")
            } catch (e: Exception) {
                Log.e("VoiceVerificationTest", "Failed to start recording", e)
                isRecording = false
            }
        }
    }

    private fun stopAndVerify() {
        if (!isRecording) return

        recordingScope.launch(Dispatchers.IO) {
            try {
                val recorder = audioRecord
                audioRecord = null
                isRecording = false
                visualizerJob?.cancel()

                recorder?.apply {
                    stop()
                    release()
                }

                // Use the recorded audio bytes
                val audioBytes = recordedAudio ?: return@launch
                recordedAudio = null

                // Convert to base64 and verify
                val audioBase64 = Base64.encodeToString(audioBytes, Base64.DEFAULT)

                // Verify on main thread
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    val result = viewModel.captureAndVerifySpeaker()
                    // The ownerIdentityState will be updated automatically
                    // We can also show immediate feedback
                    when (result) {
                        is OwnerIdentityState.VerifiedOwner -> {
                            verificationResult = "VERIFIED OWNER"
                            verificationConfidence = result.confidence
                        }
                        is OwnerIdentityState.LowConfidence -> {
                            verificationResult = "LOW CONFIDENCE"
                            verificationConfidence = result.confidence
                        }
                        is OwnerIdentityState.UnknownSpeaker -> {
                            verificationResult = "UNKNOWN SPEAKER"
                            verificationConfidence = result.confidence
                        }
                        is OwnerIdentityState.EnrollmentRequired -> {
                            verificationResult = "NOT ENROLLED"
                        }
                        is OwnerIdentityState.Error -> {
                            verificationResult = "ERROR: ${result.message}"
                        }
                        else -> {
                            verificationResult = "RESULT: ${result}"
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("VoiceVerificationTest", "Failed to stop/verify", e)
                isRecording = false
                verificationResult = "Error: ${e.message}"
            }
        }
    }

    private fun stopRecording() {
        if (isRecording) {
            recordingScope.launch(Dispatchers.IO) {
                try {
                    val recorder = audioRecord
                    audioRecord = null
                    isRecording = false
                    visualizerJob?.cancel()
                    recorder?.apply {
                        stop()
                        release()
                    }
                    recordedAudio = null
                } catch (e: Exception) {
                    Log.e("VoiceVerificationTest", "Failed to stop recording", e)
                }
            }
        }
    }

    private fun startVisualizer(recorder: AudioRecord) {
        visualizerJob = recordingScope.launch(Dispatchers.Main) {
            val buffer = ShortArray(160) // 10ms at 16kHz
            while (isRecording) {
                try {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var sumSquares = 0L
                        for (i in 0 until read) {
                            val sample = buffer[i].toLong()
                            sumSquares += sample * sample
                        }
                        val rms = Math.sqrt(sumSquares.toDouble() / read)
                        audioAmplitude = (rms / 5000.0).coerceIn(0.0, 1.0).toFloat()
                    }
                } catch (e: Exception) {
                    // Ignore
                }
                kotlinx.coroutines.delay(50)
            }
            audioAmplitude = 0f
        }
    }

    private fun captureVerificationAudio(recorder: AudioRecord) {
        recordingScope.launch(Dispatchers.IO) {
            val buffer = ByteArray(SAMPLE_RATE * 2 * (VERIFICATION_DURATION_MS / 1000))
            var totalRead = 0

            while (isRecording && totalRead < buffer.size) {
                val remaining = buffer.size - totalRead
                val read = recorder.read(buffer, totalRead, remaining.coerceAtMost(4096))
                if (read > 0) {
                    totalRead += read
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e("VoiceVerificationTest", "AudioRecord read error: $read")
                    break
                }
            }

            if (totalRead > 0) {
                recordedAudio = buffer.copyOf(totalRead)
            }

            // Auto-stop after duration
            if (isRecording) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    stopAndVerify()
                }
            }
        }
    }
}

@Composable
fun VerificationResultCard(result: String, confidence: Float?) {
    val (color, icon) = when {
        result.contains("VERIFIED OWNER") -> Pair(MaterialTheme.colorScheme.tertiary, androidx.compose.material.icons.Icons.Default.CheckCircle)
        result.contains("LOW CONFIDENCE") -> Pair(MaterialTheme.colorScheme.secondary, androidx.compose.material.icons.Icons.Default.Warning)
        result.contains("UNKNOWN SPEAKER") -> Pair(MaterialTheme.colorScheme.error, androidx.compose.material.icons.Icons.Default.PersonOff)
        result.contains("NOT ENROLLED") -> Pair(MaterialTheme.colorScheme.onSurfaceVariant, androidx.compose.material.icons.Icons.Default.MicOff)
        else -> Pair(MaterialTheme.colorScheme.error, androidx.compose.material.icons.Icons.Default.Error)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.1f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "Result",
                    tint = color,
                    modifier = Modifier.size(24.dp).padding(end = 8.dp)
                )
                Text(
                    text = result,
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
            confidence?.let { conf ->
                Spacer(modifier = Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                    ) {
                        Text("Confidence", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${String.format("%.1f%%", conf * 100)}", style = MaterialTheme.typography.bodySmall, color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = conf,
                        modifier = Modifier.fillMaxWidth(),
                        color = color,
                        trackColor = color.copy(alpha = 0.2f)
                    )
                }
            }
        }
    }
}
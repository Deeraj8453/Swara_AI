package com.swara.ai.presentation.voiceidentity

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.util.Base64
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavController
import com.swara.ai.domain.voice.*
import com.swara.ai.presentation.util.ModifierExt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * VoiceEnrollmentScreen.kt
 *
 * Voice enrollment flow UI with step-by-step sample collection.
 * Records audio using AudioRecord (16kHz 16-bit PCM mono) for backend compatibility.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceEnrollmentScreen(
    navController: NavController,
    viewModel: VoiceIdentityViewModel = viewModel()
) {
    val enrollmentProgress by viewModel.enrollmentProgress.collectAsState()
    val enrollmentState by viewModel.enrollmentState.collectAsState()
    val context = LocalContext.current

    // Recording state
    var audioRecord by remember { mutableStateOf<AudioRecord?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordedAudio by remember { mutableStateOf<ByteArray?>(null) }
    val recordingScope = remember { CoroutineScope(Job() + Dispatchers.IO) }

    // Audio visualizer state
    var audioAmplitude by remember { mutableStateOf(0f) }
    var visualizerJob by remember { mutableStateOf<Job?>(null) }

    // Audio configuration matching backend requirements
    private val SAMPLE_RATE = 16000
    private val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

    // Handle enrollment progress updates
    LaunchedEffect(enrollmentProgress) {
        when (enrollmentProgress) {
            is EnrollmentProgress.Completed -> {
                // Navigate to success screen after brief delay
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    navController.navigate("voice_identity_success") {
                        popUpTo("voice_enrollment") { inclusive = true }
                    }
                }, 1500)
            }
            is EnrollmentProgress.Failed -> {
                // Show error, stay on screen
            }
        }
    }

    // Cleanup on leave
    DisposableEffect(Unit) {
        onDispose {
            stopRecording()
            visualizerJob?.cancel()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Text(
            text = "Voice Identity Enrollment",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "We'll record a few short samples of your voice to create your unique voice profile.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))

        // Progress indicator
        when (enrollmentProgress) {
            is EnrollmentProgress.Idle -> {
                EnrollmentStartCard(onStart = { viewModel.startEnrollment() })
            }
            is EnrollmentProgress.InProgress -> {
                EnrollmentProgressCard(
                    progress = enrollmentProgress,
                    isRecording = isRecording,
                    audioAmplitude = audioAmplitude,
                    onRecordClick = { startRecording() },
                    onStopClick = { stopAndSubmit() },
                    onCancelClick = { viewModel.cancelEnrollment() }
                )
            }
            is EnrollmentProgress.Completed -> {
                EnrollmentSuccessCard(status = enrollmentProgress.status)
            }
            is EnrollmentProgress.Failed -> {
                EnrollmentErrorCard(
                    message = enrollmentProgress.message,
                    onRetry = { viewModel.startEnrollment() }
                )
            }
            is EnrollmentProgress.Cancelled -> {
                EnrollmentStartCard(onStart = { viewModel.startEnrollment() })
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Privacy notice
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.Info,
                        contentDescription = "Info",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(crossAxisSize = androidx.compose.ui.layout.CrossAxisSize.Fill) {
                        Text("Privacy Notice", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "• Voice samples are processed to create a mathematical embedding\n" +
                                   "• Raw audio is NOT stored permanently\n" +
                                   "• Embeddings are encrypted on-device and in transit\n" +
                                   "• You can delete your voice identity at any time\n" +
                                   "• This feature is entirely optional",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // ─── Recording Functions ────────────────────────────────────────────────

    private fun startRecording() {
        if (isRecording) return

        recordingScope.launch(Dispatchers.IO) {
            try {
                val minBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT
                )
                val bufferSize = maxOf(minBufferSize, SAMPLE_RATE * 2 * 2) // 2 seconds buffer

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
                Log.d("VoiceEnrollment", "AudioRecord started")
            } catch (e: Exception) {
                Log.e("VoiceEnrollment", "Failed to start recording", e)
                isRecording = false
            }
        }
    }

    private fun stopAndSubmit() {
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

                // Use the recorded audio bytes directly
                val audioBytes = recordedAudio ?: return@launch
                recordedAudio = null

                // Convert to base64 and submit
                val audioBase64 = Base64.encodeToString(audioBytes, Base64.DEFAULT)

                // Submit on main thread
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    viewModel.submitEnrollmentSample(audioBase64)
                }
            } catch (e: Exception) {
                Log.e("VoiceEnrollment", "Failed to stop/submit recording", e)
                isRecording = false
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
                    Log.e("VoiceEnrollment", "Failed to stop recording", e)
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
                        // Calculate RMS for visualizer
                        var sumSquares = 0L
                        for (i in 0 until read) {
                            val sample = buffer[i].toLong()
                            sumSquares += sample * sample
                        }
                        val rms = Math.sqrt(sumSquares.toDouble() / read)
                        // Normalize (rough approximation)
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

    // Capture audio data in background
    private fun captureAudioData() {
        recordingScope.launch(Dispatchers.IO) {
            val recorder = audioRecord ?: return@launch
            val buffer = ByteArray(SAMPLE_RATE * 2 * 10) // 10 seconds max
            var totalRead = 0

            while (isRecording && totalRead < buffer.size) {
                val remaining = buffer.size - totalRead
                val read = recorder.read(buffer, totalRead, remaining.coerceAtMost(4096))
                if (read > 0) {
                    totalRead += read
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e("VoiceEnrollment", "AudioRecord read error: $read")
                    break
                }
            }

            if (totalRead > 0) {
                recordedAudio = buffer.copyOf(totalRead)
            }
        }
    }
}

// ─── Sub-Composables ────────────────────────────────────────────────────────

@Composable
fun EnrollmentStartCard(onStart: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Mic,
                contentDescription = "Microphone",
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text("Ready to Enroll", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "We'll record 3-5 short voice samples.\nSpeak naturally in a quiet environment.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text("Start Enrollment", fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun EnrollmentProgressCard(
    progress: EnrollmentProgress.InProgress,
    isRecording: Boolean,
    audioAmplitude: Float,
    onRecordClick: () -> Unit,
    onStopClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(24.dp)) {
            // Progress indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Sample ${progress.samplesCollected + 1} of ${progress.samplesRequired}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${progress.samplesCollected}/${progress.samplesRequired}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = progress.samplesCollected.toFloat() / progress.samplesRequired,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(24.dp))

            // Audio visualizer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                // Simple amplitude bar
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
                        text = if (isRecording) "Recording... Speak now" else "Tap to record sample ${progress.samplesCollected + 1}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))

            // Quality indicator
            progress.currentQuality?.let { quality ->
                QualityIndicator(quality = quality)
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onCancelClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                if (isRecording) {
                    Button(
                        onClick = onStopClick,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Stop & Submit")
                    }
                } else {
                    Button(
                        onClick = onRecordClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Record Sample")
                    }
                }
            }
        }
    }
}

@Composable
fun QualityIndicator(quality: Float) {
    val (color, label) = when {
        quality >= 0.7f -> Pair(MaterialTheme.colorScheme.tertiary, "Excellent")
        quality >= 0.5f -> Pair(MaterialTheme.colorScheme.primary, "Good")
        quality >= 0.3f -> Pair(MaterialTheme.colorScheme.secondary, "Fair")
        else -> Pair(MaterialTheme.colorScheme.error, "Poor - try again")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Quality: ", style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator(
            progress = quality,
            modifier = Modifier.width(120.dp),
            color = color
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
fun EnrollmentSuccessCard(status: VoiceIdentityStatus.Enrolled) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.CheckCircle,
                contentDescription = "Success",
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.tertiary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text("Enrollment Complete!", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Your voice identity has been created with ${status.sampleCount} samples.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Quality: ${String.format("%.0f%%", (status.qualityScore ?: 0f) * 100)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun EnrollmentErrorCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Error,
                contentDescription = "Error",
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text("Enrollment Failed", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onRetry) {
                Text("Try Again")
            }
        }
    }
}
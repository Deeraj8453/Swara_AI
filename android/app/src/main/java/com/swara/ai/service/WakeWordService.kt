package com.swara.ai.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.swara.ai.MainActivity
import com.swara.ai.R
import com.swara.ai.domain.voice.WakeWordDetector
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.domain.voice.VoiceState
import com.swara.ai.domain.voice.AudioSessionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * WakeWordService.kt
 */
class WakeWordService : Service() {

    companion object {
        private const val TAG = "WakeWordService"
        const val CHANNEL_ID = "wake_word_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.swara.ai.STOP_WAKE_WORD"

        /** Call this to start the service from any context. */
        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        /** Call this to stop the service. */
        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }
    }

    private val wakeWordDetector: WakeWordDetector by inject()
    private val voiceEngine: VoiceEngine by inject()
    private val audioSessionCoordinator: AudioSessionCoordinator by inject()

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var audioRecord: AudioRecord? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isRecording = false
    private var isPausedByVoiceEngine = false

    // -------------------------------------------------------------------------
    // Service lifecycle
    // -------------------------------------------------------------------------

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireWakeLock()
        
        serviceScope.launch {
            voiceEngine.state.collect { state ->
                when (state) {
                    VoiceState.IDLE, VoiceState.CANCELLED, VoiceState.ERROR -> {
                        isPausedByVoiceEngine = false
                        if (!isRecording) {
                            startAudioRecording()
                        }
                    }
                    else -> {
                        isPausedByVoiceEngine = true
                        if (isRecording) {
                            stopAudioRecording()
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())
        if (!isRecording && !isPausedByVoiceEngine) {
            startAudioRecording()
        }
        // START_STICKY: if killed, re-start with null intent — we re-init AudioRecord
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        stopAudioRecording()
        releaseWakeLock()
        wakeWordDetector.destroy()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // -------------------------------------------------------------------------
    // Audio recording loop
    // -------------------------------------------------------------------------

    private fun startAudioRecording() {
        isRecording = true
        serviceScope.launch {
            var retryCount = 0
            while (isActive) {
                try {
                    runAudioLoop()
                } catch (e: Exception) {
                    Log.e(TAG, "AudioRecord error (retry $retryCount): ${e.message}")
                    audioRecord?.release()
                    audioRecord = null
                    retryCount++
                    kotlinx.coroutines.delay(2_000L.coerceAtMost(retryCount * 500L))
                }
            }
        }
    }

    private suspend fun runAudioLoop() {
        val minBufferSize = AudioRecord.getMinBufferSize(
            WakeWordDetector.SAMPLE_RATE,
            WakeWordDetector.CHANNEL_CONFIG,
            WakeWordDetector.AUDIO_FORMAT
        )
        val bufferSize = maxOf(minBufferSize, WakeWordDetector.FRAME_SIZE_SAMPLES * 2)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            WakeWordDetector.SAMPLE_RATE,
            WakeWordDetector.CHANNEL_CONFIG,
            WakeWordDetector.AUDIO_FORMAT,
            bufferSize
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("AudioRecord failed to initialise")
        }

        if (!audioSessionCoordinator.requestMicrophone(this)) {
            record.release()
            Log.w(TAG, "AudioSessionCoordinator denied microphone access")
            kotlinx.coroutines.delay(1000)
            return
        }

        audioRecord = record
        record.startRecording()
        Log.d(TAG, "AudioRecord started (bufferSize=$bufferSize)")

        val frameBuffer = ShortArray(WakeWordDetector.FRAME_SIZE_SAMPLES)

        while (currentCoroutineContext().isActive && isRecording) {
            val read = record.read(frameBuffer, 0, frameBuffer.size)
            if (read > 0) {
                val detected = wakeWordDetector.processFrame(frameBuffer)
                if (detected) {
                    onWakeWordDetected()
                }
            } else if (read == AudioRecord.ERROR_INVALID_OPERATION ||
                read == AudioRecord.ERROR_BAD_VALUE) {
                throw IllegalStateException("AudioRecord read error: $read")
            }
        }

        record.stop()
        record.release()
        audioRecord = null
    }

    private fun stopAudioRecording() {
        isRecording = false
        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null
        audioSessionCoordinator.releaseMicrophone(this)
    }

    // -------------------------------------------------------------------------
    // Wake word detected — launch the main activity into voice mode
    // -------------------------------------------------------------------------

    private fun onWakeWordDetected() {
        Log.i(TAG, "Wake word detected — launching MainActivity")
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_WAKE_WORD_TRIGGERED, true)
        }
        startActivity(launchIntent)
        wakeWordDetector.acknowledgeDetection()
    }

    // -------------------------------------------------------------------------
    // Notification & WakeLock
    // -------------------------------------------------------------------------

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Wake Word Detection",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Swara listening for the wake word in the background"
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this, 0,
            Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Swara is listening")
            .setContentText("Say \"Hey Swara\" to start")
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_delete, "Stop", stopIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SwaraAI:WakeWordWakeLock"
        ).apply { acquire(10 * 60 * 1000L /*10 min*/) }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }
}

package com.swara.ai.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.swara.ai.MainActivity
import com.swara.ai.data.local.SettingsRepositoryImpl
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Phase 53 — Android 14/15 Compliant WakeWordReceiver.
 *
 * IMPORTANT: Android 14+ (API 34) blocks starting microphone-type foreground
 * services from the background (e.g., from BOOT_COMPLETED). Attempting to call
 * startForegroundService() for a microphone service from a BroadcastReceiver
 * silently fails on API 34+ with ForegroundServiceStartNotAllowedException.
 *
 * Compliant approach per Android documentation:
 *   • After BOOT_COMPLETED: Show a notification prompting the user to
 *     re-enable wake word from within the app (via user interaction).
 *   • The user taps the notification → opens MainActivity → service
 *     starts from foreground (compliant).
 *
 * On MY_PACKAGE_REPLACED (app update): same strategy.
 *
 * Alternative (not implemented here): Register Swara as a VoiceInteractionService,
 * which has a system-granted exemption from this restriction.
 */
@AndroidEntryPoint
class WakeWordReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "WakeWordReceiver"
        private const val CHANNEL_ID = "swara_wake_word_reactivation"
        private const val NOTIFICATION_ID = 9001
    }

    @Inject lateinit var settingsRepository: SettingsRepositoryImpl

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TAG, "Received broadcast: $action")

        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            scope.launch {
                val wakeWordEnabled = settingsRepository.getWakeWordEnabled().first()
                if (!wakeWordEnabled) return@launch

                Log.i(TAG, "Wake word was enabled before $action — showing reactivation notification")

                // Android 14+: We cannot start a microphone foreground service from background.
                // Instead, show a persistent notification that lets the user tap to re-enable.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    showReactivationNotification(context)
                } else {
                    // Pre-Android 14: direct start is still allowed
                    WakeWordService.start(context)
                }
            }
        }
    }

    private fun showReactivationNotification(context: Context) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Create notification channel (no-op if already exists)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Wake Word Reactivation",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Prompts you to re-enable Swara's wake word after device reboot."
            }
            notificationManager.createNotificationChannel(channel)
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("action", "enable_wake_word")
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Swara Wake Word")
            .setContentText("Tap to re-enable \"Hey Swara\" after device restart.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}

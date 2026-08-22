package com.swara.ai.domain.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext

class SwaraNotificationManager (
    @ApplicationContext private val context: Context
) {
    companion object {
        const val PROACTIVE_CHANNEL_ID = "swara_proactive"
        const val NOTIFICATION_ID = 1001
        
        // Actions
        const val ACTION_ACCEPT_SUGGESTION = "com.swara.ai.ACTION_ACCEPT_SUGGESTION"
        const val EXTRA_SUGGESTION_INTENT = "extra_suggestion_intent"
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Proactive Suggestions"
            val descriptionText = "Intelligent suggestions from Swara based on your routine"
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel(PROACTIVE_CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    /**
     * Posts a proactive suggestion notification.
     */
    fun showProactiveSuggestion(title: String, message: String, intentAction: String) {
        // Main tap intent (just opens the app for now)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, launchIntent, 
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Action button intent (we'd use a BroadcastReceiver in a full implementation)
        val acceptIntent = Intent(ACTION_ACCEPT_SUGGESTION).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_SUGGESTION_INTENT, intentAction)
        }
        val acceptPendingIntent = PendingIntent.getBroadcast(
            context, 1, acceptIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, PROACTIVE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // Fallback icon
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_media_play, "Yes, do it", acceptPendingIntent)

        try {
            with(NotificationManagerCompat.from(context)) {
                // Ignore missing permission on Android 13+ for this demo phase
                notify(NOTIFICATION_ID, builder.build())
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }
}

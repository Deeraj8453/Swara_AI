package com.swara.ai.domain.productivity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import com.swara.ai.MainActivity

/**
 * Receives [AlarmRepository.ACTION_ALARM] broadcasts and posts a heads-up notification.
 * Must be registered in AndroidManifest.
 */
class AlarmBroadcastReceiver : BroadcastReceiver() {
    companion object {
        private const val CHANNEL_ID = "alarm_channel"
        private const val NOTIFICATION_BASE_ID = 2000
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmRepository.ACTION_ALARM) return

        val alarmId = intent.getIntExtra(AlarmRepository.EXTRA_ALARM_ID, 0)
        val label = intent.getStringExtra(AlarmRepository.EXTRA_ALARM_LABEL) ?: "Alarm"

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Swara AI alarm notifications"
            }
        )

        val openIntent = PendingIntent.getActivity(
            context, alarmId,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Alarm")
            .setContentText(label)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()

        nm.notify(NOTIFICATION_BASE_ID + alarmId, notification)
    }
}

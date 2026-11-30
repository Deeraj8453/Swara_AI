package com.swara.ai.domain.productivity

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.swara.ai.data.local.ReminderDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Fires notifications for scheduled SWARA AI alarms and voice/local reminders,
 * updating reminder status cleanly in Room.
 */
class AlarmBroadcastReceiver : BroadcastReceiver(), KoinComponent {

    private val reminderDao: ReminderDao by inject()

    companion object {
        private const val ALARM_CHANNEL_ID = "alarm_channel"
        private const val REMINDER_CHANNEL_ID = "swara_reminders"
        private const val NOTIFICATION_BASE_ID = 2000

        fun showReminderNotification(
            context: Context,
            reminderId: String,
            title: String,
            message: String
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        REMINDER_CHANNEL_ID,
                        "Swara Reminders",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Voice and scheduled reminders from SWARA AI"
                    }
                )
            }

            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
            val openIntent = PendingIntent.getActivity(
                context,
                reminderId.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title.ifBlank { "SWARA Reminder" })
                .setContentText(message.ifBlank { title })
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.ifBlank { title }))
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()

            nm.notify(NOTIFICATION_BASE_ID + (reminderId.hashCode() and 0x7FFF), notification)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AndroidReminderScheduler.ACTION_REMINDER_FIRE -> {
                val reminderId = intent.getStringExtra(AndroidReminderScheduler.EXTRA_REMINDER_ID) ?: return
                val title = intent.getStringExtra(AndroidReminderScheduler.EXTRA_REMINDER_TITLE) ?: "Reminder"
                val message = intent.getStringExtra(AndroidReminderScheduler.EXTRA_REMINDER_MESSAGE) ?: title
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val existing = reminderDao.getById(reminderId)
                        if (existing == null || (!existing.isCompleted && existing.status == "PENDING")) {
                            showReminderNotification(context, reminderId, title, message)
                            reminderDao.updateStatus(reminderId, "FIRED", false)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            AlarmRepository.ACTION_ALARM -> {
                val alarmId = intent.getIntExtra(AlarmRepository.EXTRA_ALARM_ID, 0)
                val label = intent.getStringExtra(AlarmRepository.EXTRA_ALARM_LABEL) ?: "Alarm"
                showLegacyAlarmNotification(context, alarmId, label)
            }
        }
    }

    private fun showLegacyAlarmNotification(context: Context, alarmId: Int, label: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(ALARM_CHANNEL_ID, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Swara AI alarm notifications"
                }
            )
        }
        val openIntent = PendingIntent.getActivity(
            context,
            alarmId,
            context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("SWARA Alarm")
            .setContentText(label)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()

        nm.notify(NOTIFICATION_BASE_ID + alarmId, notification)
    }
}

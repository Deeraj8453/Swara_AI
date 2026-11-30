package com.swara.ai.domain.productivity

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.swara.ai.data.local.ReminderDao
import com.swara.ai.data.local.SwaraDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Schedules reliable local reminder notifications using AlarmManager + WorkManager fallback,
 * and supports exact-alarm permission checks cleanly.
 */
class AndroidReminderScheduler(
    private val context: Context,
    private val reminderDao: ReminderDao
) : ReminderAlarmCoordinator {

    companion object {
        private const val TAG = "ReminderScheduler"
        const val ACTION_REMINDER_FIRE = "com.swara.ai.REMINDER_FIRE"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_REMINDER_TITLE = "reminder_title"
        const val EXTRA_REMINDER_MESSAGE = "reminder_message"
    }

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override suspend fun scheduleReminder(
        reminderId: String,
        title: String,
        message: String,
        triggerAtUtcMs: Long
    ) {
        withContext(Dispatchers.IO) {
            val delayMs = (triggerAtUtcMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
            val pendingIntent = buildPendingIntent(reminderId, title, message)

            // 1. Primary AlarmManager scheduling (exact when allowed, inexact fallback when not)
            try {
                val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alarmManager.canScheduleExactAlarms()
                } else {
                    true
                }
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtUtcMs, pendingIntent)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtUtcMs, pendingIntent)
                }
                Log.i(TAG, "Scheduled reminder alarm '$title' in ${delayMs / 1000}s")
            } catch (e: SecurityException) {
                Log.w(TAG, "Exact alarm denied, relying on inexact/WorkManager: ${e.message}")
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtUtcMs, pendingIntent)
            }

            // 2. WorkManager safety backup in case OEM kills alarms
            val data = Data.Builder()
                .putString(EXTRA_REMINDER_ID, reminderId)
                .putString(EXTRA_REMINDER_TITLE, title)
                .putString(EXTRA_REMINDER_MESSAGE, message)
                .build()

            val work = OneTimeWorkRequestBuilder<ReminderFallbackWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(data)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork("reminder_$reminderId", ExistingWorkPolicy.REPLACE, work)
        }
    }

    override suspend fun cancelReminder(reminderId: String) {
        withContext(Dispatchers.IO) {
            val pending = buildPendingIntent(reminderId, "", "")
            alarmManager.cancel(pending)
            pending.cancel()
            WorkManager.getInstance(context).cancelUniqueWork("reminder_$reminderId")
        }
    }

    override suspend fun rescheduleAllPending() {
        withContext(Dispatchers.IO) {
            val pendingList = reminderDao.getPending()
            val now = System.currentTimeMillis()
            for (reminder in pendingList) {
                val targetMs = if (reminder.triggerAtUtcMs > now) reminder.triggerAtUtcMs else now + 2_000L
                scheduleReminder(reminder.id, reminder.title, reminder.message, targetMs)
            }
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun buildPendingIntent(reminderId: String, title: String, message: String): PendingIntent {
        val intent = Intent(context, AlarmBroadcastReceiver::class.java).apply {
            action = ACTION_REMINDER_FIRE
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_REMINDER_TITLE, title)
            putExtra(EXTRA_REMINDER_MESSAGE, message)
        }
        val rc = reminderId.hashCode()
        return PendingIntent.getBroadcast(
            context,
            rc,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ReminderFallbackWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val reminderDao = SwaraDatabase.getInstance(applicationContext).reminderDao()
        val reminderId = inputData.getString(AndroidReminderScheduler.EXTRA_REMINDER_ID) ?: return Result.success()
        val existing = reminderDao.getById(reminderId) ?: return Result.success()
        if (existing.isCompleted || existing.status == "FIRED" || existing.status == "DISMISSED") {
            return Result.success()
        }
        val title = inputData.getString(AndroidReminderScheduler.EXTRA_REMINDER_TITLE) ?: existing.title
        val msg = inputData.getString(AndroidReminderScheduler.EXTRA_REMINDER_MESSAGE) ?: existing.message
        AlarmBroadcastReceiver.showReminderNotification(applicationContext, reminderId, title, msg)
        reminderDao.updateStatus(reminderId, "FIRED", false)
        return Result.success()
    }
}

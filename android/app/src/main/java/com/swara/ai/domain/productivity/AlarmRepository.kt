package com.swara.ai.domain.productivity

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.swara.ai.data.local.AlarmEntity
import com.swara.ai.data.local.UserDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages alarm scheduling via [AlarmManager] (Phase 17).
 *
 * Uses setExactAndAllowWhileIdle for battery-optimised precise alarms.
 * Each alarm fires a broadcast to [AlarmBroadcastReceiver] which posts a notification.
 */
@Singleton
class AlarmRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "AlarmRepository"
        const val ACTION_ALARM = "com.swara.ai.ALARM_FIRE"
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EXTRA_ALARM_LABEL = "alarm_label"
    }

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /** Schedule an alarm at [triggerAtMillis] with the given [label]. Returns a request code. */
    suspend fun scheduleAlarm(label: String, triggerAtMillis: Long): Int = withContext(Dispatchers.IO) {
        val requestCode = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val pendingIntent = buildPendingIntent(requestCode, label)

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
            Log.i(TAG, "Alarm '$label' scheduled for $triggerAtMillis (rc=$requestCode)")
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing SCHEDULE_EXACT_ALARM permission: ${e.message}")
            // Fallback to inexact alarm
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
        requestCode
    }

    /** Cancel a previously scheduled alarm by its request code. */
    fun cancelAlarm(requestCode: Int, label: String = "") {
        val pendingIntent = buildPendingIntent(requestCode, label)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
        Log.i(TAG, "Alarm rc=$requestCode cancelled")
    }

    /** Schedule an alarm relative to now — convenience overload. */
    suspend fun scheduleAlarmInMinutes(label: String, minutes: Int): Int {
        val triggerAt = System.currentTimeMillis() + minutes * 60_000L
        return scheduleAlarm(label, triggerAt)
    }

    private fun buildPendingIntent(requestCode: Int, label: String): PendingIntent {
        val intent = Intent(ACTION_ALARM).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_ALARM_ID, requestCode)
            putExtra(EXTRA_ALARM_LABEL, label)
        }
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

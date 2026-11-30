package com.swara.ai.domain.productivity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.swara.ai.data.local.SwaraDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reschedules pending reminders after device reboot, time change, or timezone change.
 */
class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val scheduler = AndroidReminderScheduler(
                        context = context,
                        reminderDao = SwaraDatabase.getInstance(context).reminderDao()
                    )
                    scheduler.rescheduleAllPending()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

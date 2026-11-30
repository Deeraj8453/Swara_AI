package com.swara.ai.domain.productivity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Reschedules pending reminders after device reboot, time change, or timezone change.
 */
class ReminderBootReceiver : BroadcastReceiver(), KoinComponent {

    private val coordinator: ReminderAlarmCoordinator by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    coordinator.rescheduleAllPending()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

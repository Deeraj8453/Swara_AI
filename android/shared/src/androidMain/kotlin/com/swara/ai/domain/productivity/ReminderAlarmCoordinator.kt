package com.swara.ai.domain.productivity

/**
 * Abstraction for scheduling/cancelling device-local notifications for reminders.
 * Implemented on Android using AlarmManager + WorkManager fallback + BOOT_COMPLETED receiver.
 */
interface ReminderAlarmCoordinator {
    suspend fun scheduleReminder(reminderId: String, title: String, message: String, triggerAtUtcMs: Long)
    suspend fun cancelReminder(reminderId: String)
    suspend fun rescheduleAllPending()
}

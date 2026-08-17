package com.swara.ai.domain.productivity

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.util.Log

class DeviceActionHandler(private val context: Context) {

    fun handleAction(actionString: String) {
        try {
            val parts = actionString.replace("[", "").replace("]", "").split(":")
            if (parts.size < 3) return
            
            val actionType = parts[1]
            val actionValue = parts[2]
            
            when (actionType) {
                "SET_ALARM" -> setAlarm(actionValue)
                "SET_TIMER" -> setTimer(actionValue)
            }
        } catch (e: Exception) {
            Log.e("DeviceActionHandler", "Failed to parse action: $actionString", e)
        }
    }

    private fun setAlarm(timeStr: String) {
        try {
            // timeStr expected in HH:mm or HH:mm:ss
            val timeParts = timeStr.split(":")
            val hour = timeParts[0].toInt()
            val minute = timeParts[1].toInt()
            
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, "Swara Alarm")
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            Log.d("DeviceActionHandler", "Alarm set for $hour:$minute")
        } catch (e: Exception) {
            Log.e("DeviceActionHandler", "Failed to set alarm", e)
        }
    }

    private fun setTimer(secondsStr: String) {
        try {
            val seconds = secondsStr.toInt()
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, "Swara Timer")
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            Log.d("DeviceActionHandler", "Timer set for $seconds seconds")
        } catch (e: Exception) {
            Log.e("DeviceActionHandler", "Failed to set timer", e)
        }
    }
}

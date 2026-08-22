package com.swara.ai.domain.proactive

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.swara.ai.domain.system.CalendarRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.firstOrNull
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class ProactiveContext(
    val batteryLevel: Int,
    val isCharging: Boolean,
    val currentTime: String,
    val dayOfWeek: String,
    val upcomingEvents: List<String>
)

class ProactiveContextBuilder (
    @ApplicationContext private val context: Context,
    private val calendarRepository: CalendarRepository
) {
    suspend fun buildContext(): ProactiveContext {
        // Battery State
        val batteryStatus: Intent? = IntentFilter(Intent.ACTION_BATTERY_CHANGED).let { ifilter ->
            context.registerReceiver(null, ifilter)
        }
        val batteryPct: Int? = batteryStatus?.let { intent ->
            val level: Int = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale: Int = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            level * 100 / scale
        }
        val status: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging: Boolean = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                                  status == BatteryManager.BATTERY_STATUS_FULL

        // Time State
        val now = LocalDateTime.now()
        val formatter = DateTimeFormatter.ofPattern("hh:mm a")
        
        // Calendar State (next 12 hours)
        val events = calendarRepository.getUpcomingEvents(hours = 12).firstOrNull() ?: emptyList()
        val eventDescriptions = events.take(3).map { "${it.title} at ${it.startTime}" }

        return ProactiveContext(
            batteryLevel = batteryPct ?: -1,
            isCharging = isCharging,
            currentTime = now.format(formatter),
            dayOfWeek = now.dayOfWeek.name,
            upcomingEvents = eventDescriptions
        )
    }
}

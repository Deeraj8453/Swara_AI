package com.swara.ai.domain.system

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import dagger.hilt.android.qualifiers.ApplicationContext

class CalendarRepository (
    @ApplicationContext private val context: Context
) {
    /**
     * Launches the system calendar app pre-filled with an event.
     */
    fun launchCalendarInsert(title: String, description: String = "", location: String = "", beginTimeMs: Long? = null, endTimeMs: Long? = null) {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.Events.EVENT_LOCATION, location)
            
            beginTimeMs?.let { putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
            endTimeMs?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
            
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Gets upcoming events for the next [hours].
     * (Simplified mock implementation since READ_CALENDAR requires runtime permission).
     */
    fun getUpcomingEvents(hours: Int): kotlinx.coroutines.flow.Flow<List<CalendarEvent>> = kotlinx.coroutines.flow.flow {
        // In a real implementation, we would query CalendarContract.Events
        // But for this phase, if permission isn't guaranteed, we return empty to avoid crashes.
        emit(emptyList())
    }
}

data class CalendarEvent(
    val title: String,
    val startTime: String
)

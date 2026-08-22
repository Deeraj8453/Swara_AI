package com.swara.ai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "timers")
data class TimerEntity(
    @PrimaryKey
    val id: String,
    val durationSeconds: Int,
    val endTime: Long,
    val isRunning: Boolean
)

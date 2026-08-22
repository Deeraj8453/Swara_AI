package com.swara.ai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey
    val id: String,
    val time: String, // HH:mm
    val isEnabled: Boolean,
    val createdAt: Long
)

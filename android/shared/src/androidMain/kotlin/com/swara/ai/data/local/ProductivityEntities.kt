package com.swara.ai.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * ProductivityEntities.kt
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val color: String = "#FFFFFF",
    val remoteId: String? = null,
    val language: String = "en-US",
    val synced: Boolean = false
)

/** A to-do item. */
@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val dueDate: Long? = null,
    val priority: Int = 0, // 0=Normal, 1=High, 2=Urgent
    val timestamp: Long = System.currentTimeMillis(),
    val remoteId: String? = null,
    val language: String = "en-US",
    val synced: Boolean = false
)

/** A scheduled reminder backed by backend sync + local AlarmManager/WorkManager notification. */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val message: String,
    val triggerAtUtcMs: Long,
    val timezone: String = "Asia/Kolkata",
    val status: String = "PENDING", // PENDING, FIRED, DISMISSED
    val isCompleted: Boolean = false,
    val language: String = "en-US",
    val idempotencyKey: String? = null,
    val synced: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

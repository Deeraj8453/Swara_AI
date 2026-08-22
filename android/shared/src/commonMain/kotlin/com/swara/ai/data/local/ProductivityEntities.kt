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
    val color: String = "#FFFFFF"
)

/** A to-do item. */
@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val dueDate: Long? = null,
    val priority: Int = 0, // 0=Normal, 1=High, 2=Urgent
    val timestamp: Long = System.currentTimeMillis()
)

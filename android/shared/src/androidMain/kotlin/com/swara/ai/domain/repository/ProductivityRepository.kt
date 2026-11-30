package com.swara.ai.domain.repository

import com.swara.ai.data.local.NoteEntity
import com.swara.ai.data.local.ReminderEntity
import com.swara.ai.data.local.TodoEntity
import kotlinx.coroutines.flow.Flow

interface ProductivityRepository {
    // Notes
    fun observeNotes(): Flow<List<NoteEntity>>
    suspend fun refreshNotes(): Result<Unit>
    suspend fun createNote(title: String, content: String, language: String = "en-US"): Result<NoteEntity>
    suspend fun togglePinNote(note: NoteEntity): Result<Unit>
    suspend fun deleteNote(note: NoteEntity): Result<Unit>
    suspend fun searchNotes(query: String): List<NoteEntity>

    // Tasks
    fun observeTodos(): Flow<List<TodoEntity>>
    suspend fun refreshTodos(): Result<Unit>
    suspend fun createTodo(title: String, priority: Int = 0, dueDateMs: Long? = null, language: String = "en-US"): Result<TodoEntity>
    suspend fun toggleTodoDone(todo: TodoEntity): Result<Unit>
    suspend fun deleteTodo(todo: TodoEntity): Result<Unit>

    // Reminders
    fun observeReminders(): Flow<List<ReminderEntity>>
    suspend fun refreshReminders(): Result<Unit>
    suspend fun createReminder(
        title: String,
        triggerAtUtcMs: Long,
        timezone: String = "Asia/Kolkata",
        language: String = "en-US",
        message: String? = null
    ): Result<ReminderEntity>
    suspend fun scheduleLocalReminderFromAction(actionJson: String): ReminderEntity?
    suspend fun toggleReminderComplete(reminder: ReminderEntity): Result<Unit>
    suspend fun deleteReminder(reminder: ReminderEntity): Result<Unit>
}

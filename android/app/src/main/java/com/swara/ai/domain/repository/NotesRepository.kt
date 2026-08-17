package com.swara.ai.domain.repository

import com.swara.ai.data.local.NoteEntity
import com.swara.ai.data.local.TodoEntity
import kotlinx.coroutines.flow.Flow

interface NotesRepository {
    fun getAllNotes(): Flow<List<NoteEntity>>
    suspend fun createNote(title: String, content: String): Long
    suspend fun updateNote(note: NoteEntity)
    suspend fun deleteNote(note: NoteEntity)
    suspend fun searchNotes(query: String): List<NoteEntity>

    fun getAllTodos(): Flow<List<TodoEntity>>
    suspend fun createTodo(title: String, dueDate: Long? = null, priority: Int = 0): Long
    suspend fun setTodoDone(id: Long, done: Boolean)
    suspend fun deleteTodo(todo: TodoEntity)
}

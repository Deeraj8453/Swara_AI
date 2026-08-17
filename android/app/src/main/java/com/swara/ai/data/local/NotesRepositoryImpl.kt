package com.swara.ai.data.local

import com.swara.ai.domain.repository.NotesRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotesRepositoryImpl @Inject constructor(
    private val noteDao: NoteDao,
    private val todoDao: TodoDao
) : NotesRepository {

    override fun getAllNotes() = noteDao.getAll()
    override suspend fun createNote(title: String, content: String) =
        noteDao.insert(NoteEntity(title = title, content = content))
    override suspend fun updateNote(note: NoteEntity) = noteDao.update(note)
    override suspend fun deleteNote(note: NoteEntity) = noteDao.delete(note)
    override suspend fun searchNotes(query: String) = noteDao.search(query)

    override fun getAllTodos() = todoDao.getAll()
    override suspend fun createTodo(title: String, dueDate: Long?, priority: Int) =
        todoDao.insert(TodoEntity(title = title, dueDate = dueDate, priority = priority))
    override suspend fun setTodoDone(id: Long, done: Boolean) = todoDao.setDone(id, done)
    override suspend fun deleteTodo(todo: TodoEntity) = todoDao.delete(todo)
}

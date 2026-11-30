package com.swara.ai.presentation.productivity

import com.swara.ai.data.local.NoteEntity
import com.swara.ai.data.local.ReminderEntity
import com.swara.ai.data.local.TodoEntity
import com.swara.ai.domain.repository.ProductivityRepository
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProductivityViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val notesFlow = MutableStateFlow<List<NoteEntity>>(emptyList())
    private val todosFlow = MutableStateFlow<List<TodoEntity>>(emptyList())
    private val remindersFlow = MutableStateFlow<List<ReminderEntity>>(emptyList())

    private lateinit var repo: ProductivityRepository
    private lateinit var settings: SettingsRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repo = object : ProductivityRepository {
            override fun observeNotes(): Flow<List<NoteEntity>> = notesFlow
            override suspend fun refreshNotes() = Result.success(Unit)
            override suspend fun createNote(title: String, content: String, language: String): Result<NoteEntity> {
                val n = NoteEntity(id = 1L, title = title, content = content, language = language)
                notesFlow.value = listOf(n) + notesFlow.value
                return Result.success(n)
            }
            override suspend fun togglePinNote(note: NoteEntity) = Result.success(Unit)
            override suspend fun deleteNote(note: NoteEntity) = Result.success(Unit)
            override suspend fun searchNotes(query: String) = notesFlow.value.filter { it.title.contains(query, true) }

            override fun observeTodos(): Flow<List<TodoEntity>> = todosFlow
            override suspend fun refreshTodos() = Result.success(Unit)
            override suspend fun createTodo(title: String, priority: Int, dueDateMs: Long?, language: String): Result<TodoEntity> {
                val t = TodoEntity(id = 1L, title = title, priority = priority, dueDate = dueDateMs, language = language)
                todosFlow.value = listOf(t) + todosFlow.value
                return Result.success(t)
            }
            override suspend fun toggleTodoDone(todo: TodoEntity) = Result.success(Unit)
            override suspend fun deleteTodo(todo: TodoEntity) = Result.success(Unit)

            override fun observeReminders(): Flow<List<ReminderEntity>> = remindersFlow
            override suspend fun refreshReminders() = Result.success(Unit)
            override suspend fun createReminder(title: String, triggerAtUtcMs: Long, timezone: String, language: String, message: String?): Result<ReminderEntity> {
                val r = ReminderEntity(id = "r1", title = title, message = message ?: title, triggerAtUtcMs = triggerAtUtcMs, timezone = timezone, language = language)
                remindersFlow.value = listOf(r) + remindersFlow.value
                return Result.success(r)
            }
            override suspend fun scheduleLocalReminderFromAction(actionJson: String): ReminderEntity? = null
            override suspend fun toggleReminderComplete(reminder: ReminderEntity) = Result.success(Unit)
            override suspend fun deleteReminder(reminder: ReminderEntity) = Result.success(Unit)
        }

        settings = object : SettingsRepository {
            override fun getPreferredLanguage() = flowOf("kn-IN")
            override suspend fun setPreferredLanguage(language: String) {}
            override fun getAutoDetectLanguage() = flowOf(true)
            override suspend fun setAutoDetectLanguage(enabled: Boolean) {}
            override fun getSpeechRate() = flowOf(1.0f)
            override suspend fun setSpeechRate(rate: Float) {}
            override fun getVoicePitch() = flowOf(1.0f)
            override suspend fun setVoicePitch(pitch: Float) {}
            override fun getWakeWordEnabled() = flowOf(false)
            override suspend fun setWakeWordEnabled(enabled: Boolean) {}
            override fun getWakeWordSensitivity() = flowOf(0.75f)
            override suspend fun setWakeWordSensitivity(sensitivity: Float) {}
            override fun getWebSocketUrl() = flowOf("ws://10.0.2.2:8000/api/v1/chat/ws/stream")
            override suspend fun setWebSocketUrl(url: String) {}
            override fun getActivePersonaId() = flowOf("default")
            override suspend fun setActivePersonaId(id: String) {}
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `notes, tasks, and reminders view models create items with active language`() = runTest(testDispatcher) {
        val notesVm = NotesViewModel(repo, settings)
        val tasksVm = TasksViewModel(repo, settings)
        val remVm = RemindersViewModel(repo, settings)

        notesVm.createNote("Meeting Note", "Tomorrow at 7 AM")
        tasksVm.createTask("Buy groceries", priority = 2)
        remVm.createReminderInMinutes("Drink water", 15)
        advanceUntilIdle()

        assertEquals(1, notesFlow.value.size)
        assertEquals("kn-IN", notesFlow.value.first().language)
        assertEquals("Buy groceries", todosFlow.value.first().title)
        assertEquals("Drink water", remindersFlow.value.first().title)
    }
}

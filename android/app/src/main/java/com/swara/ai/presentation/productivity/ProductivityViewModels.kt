package com.swara.ai.presentation.productivity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.data.local.NoteEntity
import com.swara.ai.data.local.ReminderEntity
import com.swara.ai.data.local.TodoEntity
import com.swara.ai.domain.repository.ProductivityRepository
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

class NotesViewModel(
    private val productivityRepository: ProductivityRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    val notes: StateFlow<List<NoteEntity>> = combine(
        productivityRepository.observeNotes(),
        _searchQuery
    ) { list, q ->
        if (q.isBlank()) list
        else list.filter {
            it.title.contains(q, ignoreCase = true) || it.content.contains(q, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            productivityRepository.refreshNotes()
            _isRefreshing.value = false
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun createNote(title: String, content: String) {
        if (title.isBlank() && content.isBlank()) return
        viewModelScope.launch {
            val lang = settingsRepository.getPreferredLanguage().first()
            val body = content.ifBlank { title }
            val heading = title.ifBlank { body.take(50) }
            productivityRepository.createNote(heading, body, lang)
        }
    }

    fun togglePin(note: NoteEntity) {
        viewModelScope.launch { productivityRepository.togglePinNote(note) }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch { productivityRepository.deleteNote(note) }
    }
}

class TasksViewModel(
    private val productivityRepository: ProductivityRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _showCompleted = MutableStateFlow(true)
    val showCompleted: StateFlow<Boolean> = _showCompleted.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    val tasks: StateFlow<List<TodoEntity>> = combine(
        productivityRepository.observeTodos(),
        _showCompleted
    ) { list, showDone ->
        if (showDone) list else list.filter { !it.isDone }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            productivityRepository.refreshTodos()
            _isRefreshing.value = false
        }
    }

    fun toggleShowCompleted() {
        _showCompleted.value = !_showCompleted.value
    }

    fun createTask(title: String, priority: Int = 0) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val lang = settingsRepository.getPreferredLanguage().first()
            productivityRepository.createTodo(title.trim(), priority = priority, language = lang)
        }
    }

    fun toggleTask(todo: TodoEntity) {
        viewModelScope.launch { productivityRepository.toggleTodoDone(todo) }
    }

    fun deleteTask(todo: TodoEntity) {
        viewModelScope.launch { productivityRepository.deleteTodo(todo) }
    }
}

class RemindersViewModel(
    private val productivityRepository: ProductivityRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    val reminders: StateFlow<List<ReminderEntity>> = productivityRepository.observeReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            productivityRepository.refreshReminders()
            _isRefreshing.value = false
        }
    }

    fun createReminderInMinutes(title: String, minutesFromNow: Int) {
        if (title.isBlank()) return
        val triggerMs = System.currentTimeMillis() + minutesFromNow.coerceAtLeast(1) * 60_000L
        createReminderAt(title, triggerMs)
    }

    fun createTomorrowMorningReminder(title: String, hour24: Int = 7, minute: Int = 0) {
        if (title.isBlank()) return
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        createReminderAt(title, cal.timeInMillis)
    }

    fun createReminderAt(title: String, triggerAtUtcMs: Long) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val lang = settingsRepository.getPreferredLanguage().first()
            val tz = TimeZone.getDefault().id.ifBlank { "Asia/Kolkata" }
            productivityRepository.createReminder(
                title = title.trim(),
                triggerAtUtcMs = triggerAtUtcMs,
                timezone = tz,
                language = lang
            )
        }
    }

    fun toggleComplete(reminder: ReminderEntity) {
        viewModelScope.launch { productivityRepository.toggleReminderComplete(reminder) }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch { productivityRepository.deleteReminder(reminder) }
    }
}

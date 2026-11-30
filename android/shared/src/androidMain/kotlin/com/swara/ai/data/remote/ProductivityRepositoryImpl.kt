package com.swara.ai.data.remote

import android.util.Log
import com.swara.ai.data.local.NoteDao
import com.swara.ai.data.local.NoteEntity
import com.swara.ai.data.local.ReminderDao
import com.swara.ai.data.local.ReminderEntity
import com.swara.ai.data.local.TodoDao
import com.swara.ai.data.local.TodoEntity
import com.swara.ai.domain.productivity.ReminderAlarmCoordinator
import com.swara.ai.domain.repository.AuthRepository
import com.swara.ai.domain.repository.ProductivityRepository
import com.swara.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * Local-first + FastAPI-synced repository for Notes, Tasks, and Reminders.
 */
class ProductivityRepositoryImpl(
    private val noteDao: NoteDao,
    private val todoDao: TodoDao,
    private val reminderDao: ReminderDao,
    private val httpClient: OkHttpClient,
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository,
    private val alarmCoordinator: ReminderAlarmCoordinator? = null
) : ProductivityRepository {

    companion object {
        private const val TAG = "ProductivityRepo"
        private const val JSON_MEDIA = "application/json"
    }

    private fun baseUrl(): String = settingsRepository.getCurrentBackendBaseUrl().trimEnd('/')

    private suspend fun execute(
        method: String,
        endpoint: String,
        body: JSONObject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = authRepository.getAccessToken()
            ?: return@withContext Result.failure(Exception("Not authenticated"))

        val reqBody = when {
            method.equals("GET", true) || method.equals("DELETE", true) && body == null -> null
            else -> (body?.toString() ?: "{}").toRequestBody(JSON_MEDIA.toMediaType())
        }

        val req = Request.Builder()
            .url("${baseUrl()}$endpoint")
            .method(method, reqBody)
            .addHeader("Authorization", "Bearer $token")
            .build()

        try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${resp.code}: $raw"))
                }
                Result.success(raw)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Request $method $endpoint offline/failed: ${e.message}")
            Result.failure(e)
        }
    }

    // ── Notes ─────────────────────────────────────────────────────────────────

    override fun observeNotes(): Flow<List<NoteEntity>> = noteDao.getAll()

    override suspend fun refreshNotes(): Result<Unit> = withContext(Dispatchers.IO) {
        execute("GET", "/api/v1/productivity/notes").mapCatching { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val remoteId = obj.getString("id")
                val existing = noteDao.getByRemoteId(remoteId)
                val entity = NoteEntity(
                    id = existing?.id ?: 0L,
                    title = obj.getString("title"),
                    content = obj.getString("content"),
                    isPinned = obj.optBoolean("is_pinned", false),
                    language = obj.optString("language", "en-US"),
                    remoteId = remoteId,
                    synced = true,
                    timestamp = parseIsoMs(obj.optString("updated_at")) ?: existing?.timestamp ?: System.currentTimeMillis()
                )
                noteDao.insert(entity)
            }
        }
    }

    override suspend fun createNote(title: String, content: String, language: String): Result<NoteEntity> =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.trim().ifBlank { content.trim().take(50) }
            val localId = noteDao.insert(
                NoteEntity(title = cleanTitle, content = content.trim(), language = language, synced = false)
            )
            val savedLocal = noteDao.getById(localId) ?: NoteEntity(id = localId, title = cleanTitle, content = content.trim())

            val payload = JSONObject().apply {
                put("title", cleanTitle)
                put("content", content.trim())
                put("language", language)
            }
            val remote = execute("POST", "/api/v1/productivity/notes", payload)
            remote.onSuccess { raw ->
                val obj = JSONObject(raw)
                val synced = savedLocal.copy(remoteId = obj.optString("id"), synced = true)
                noteDao.update(synced)
                return@withContext Result.success(synced)
            }
            Result.success(savedLocal)
        }

    override suspend fun togglePinNote(note: NoteEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val updated = note.copy(isPinned = !note.isPinned)
        noteDao.update(updated)
        note.remoteId?.let { rid ->
            val payload = JSONObject().apply { put("is_pinned", updated.isPinned) }
            execute("PATCH", "/api/v1/productivity/notes/$rid", payload)
        }
        Result.success(Unit)
    }

    override suspend fun deleteNote(note: NoteEntity): Result<Unit> = withContext(Dispatchers.IO) {
        noteDao.delete(note)
        note.remoteId?.let { rid -> execute("DELETE", "/api/v1/productivity/notes/$rid") }
        Result.success(Unit)
    }

    override suspend fun searchNotes(query: String): List<NoteEntity> = withContext(Dispatchers.IO) {
        noteDao.search(query.trim())
    }

    // ── Tasks ─────────────────────────────────────────────────────────────────

    override fun observeTodos(): Flow<List<TodoEntity>> = todoDao.getAll()

    override suspend fun refreshTodos(): Result<Unit> = withContext(Dispatchers.IO) {
        execute("GET", "/api/v1/productivity/todos").mapCatching { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val remoteId = obj.getString("id")
                val existing = todoDao.getByRemoteId(remoteId)
                todoDao.insert(
                    TodoEntity(
                        id = existing?.id ?: 0L,
                        title = obj.getString("task"),
                        isDone = obj.optBoolean("is_completed", false),
                        priority = obj.optInt("priority", 0),
                        dueDate = parseIsoMs(obj.optString("due_at")),
                        language = obj.optString("language", "en-US"),
                        remoteId = remoteId,
                        synced = true,
                        timestamp = parseIsoMs(obj.optString("created_at")) ?: System.currentTimeMillis()
                    )
                )
            }
        }
    }

    override suspend fun createTodo(
        title: String,
        priority: Int,
        dueDateMs: Long?,
        language: String
    ): Result<TodoEntity> = withContext(Dispatchers.IO) {
        val localId = todoDao.insert(
            TodoEntity(title = title.trim(), priority = priority, dueDate = dueDateMs, language = language)
        )
        val local = todoDao.getById(localId) ?: TodoEntity(id = localId, title = title.trim(), priority = priority)

        val payload = JSONObject().apply {
            put("task", title.trim())
            put("priority", priority)
            put("language", language)
            dueDateMs?.let { put("due_at", Instant.ofEpochMilli(it).toString()) }
        }
        execute("POST", "/api/v1/productivity/todos", payload).onSuccess { raw ->
            val obj = JSONObject(raw)
            val synced = local.copy(remoteId = obj.optString("id"), synced = true)
            todoDao.update(synced)
            return@withContext Result.success(synced)
        }
        Result.success(local)
    }

    override suspend fun toggleTodoDone(todo: TodoEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val newDone = !todo.isDone
        todoDao.setDone(todo.id, newDone)
        todo.remoteId?.let { rid ->
            val payload = JSONObject().apply { put("is_completed", newDone) }
            execute("PATCH", "/api/v1/productivity/todos/$rid", payload)
        }
        Result.success(Unit)
    }

    override suspend fun deleteTodo(todo: TodoEntity): Result<Unit> = withContext(Dispatchers.IO) {
        todoDao.delete(todo)
        todo.remoteId?.let { rid -> execute("DELETE", "/api/v1/productivity/todos/$rid") }
        Result.success(Unit)
    }

    // ── Reminders ─────────────────────────────────────────────────────────────

    override fun observeReminders(): Flow<List<ReminderEntity>> = reminderDao.getAll()

    override suspend fun refreshReminders(): Result<Unit> = withContext(Dispatchers.IO) {
        execute("GET", "/api/v1/productivity/reminders").mapCatching { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val entity = parseReminder(obj)
                reminderDao.upsert(entity)
                if (!entity.isCompleted && entity.status == "PENDING" && entity.triggerAtUtcMs > System.currentTimeMillis()) {
                    alarmCoordinator?.scheduleReminder(entity.id, entity.title, entity.message, entity.triggerAtUtcMs)
                }
            }
        }
    }

    override suspend fun createReminder(
        title: String,
        triggerAtUtcMs: Long,
        timezone: String,
        language: String,
        message: String?
    ): Result<ReminderEntity> = withContext(Dispatchers.IO) {
        val localId = UUID.randomUUID().toString()
        val idemKey = "rem_${UUID.randomUUID()}"
        val cleanTitle = title.trim()
        val cleanMsg = (message ?: cleanTitle).trim()

        var entity = ReminderEntity(
            id = localId,
            title = cleanTitle,
            message = cleanMsg,
            triggerAtUtcMs = triggerAtUtcMs,
            timezone = timezone,
            status = "PENDING",
            isCompleted = false,
            language = language,
            idempotencyKey = idemKey,
            synced = false
        )
        reminderDao.upsert(entity)
        alarmCoordinator?.scheduleReminder(entity.id, entity.title, entity.message, entity.triggerAtUtcMs)

        val payload = JSONObject().apply {
            put("title", cleanTitle)
            put("message", cleanMsg)
            put("trigger_at", Instant.ofEpochMilli(triggerAtUtcMs).toString())
            put("timezone", timezone)
            put("language", language)
            put("idempotency_key", idemKey)
        }
        execute("POST", "/api/v1/productivity/reminders", payload).onSuccess { raw ->
            val serverEntity = parseReminder(JSONObject(raw))
            if (serverEntity.id != entity.id) {
                reminderDao.deleteById(entity.id)
                alarmCoordinator?.cancelReminder(entity.id)
            }
            entity = serverEntity
            reminderDao.upsert(entity)
            alarmCoordinator?.scheduleReminder(entity.id, entity.title, entity.message, entity.triggerAtUtcMs)
        }
        Result.success(entity)
    }

    override suspend fun scheduleLocalReminderFromAction(actionJson: String): ReminderEntity? =
        withContext(Dispatchers.IO) {
            try {
                val obj = JSONObject(actionJson)
                val actionType = obj.optString("type")
                if (actionType != "reminder_created" && actionType != "reminder_updated") return@withContext null
                val triggerMs = parseIsoMs(obj.optString("trigger_at")) ?: return@withContext null
                val entity = ReminderEntity(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    title = obj.optString("title", "Reminder"),
                    message = obj.optString("message", obj.optString("title", "Reminder")),
                    triggerAtUtcMs = triggerMs,
                    timezone = obj.optString("timezone", "Asia/Kolkata"),
                    status = "PENDING",
                    isCompleted = false,
                    language = obj.optString("language", "en-US"),
                    synced = true
                )
                reminderDao.upsert(entity)
                alarmCoordinator?.scheduleReminder(entity.id, entity.title, entity.message, entity.triggerAtUtcMs)
                entity
            } catch (e: Exception) {
                Log.w(TAG, "Failed parsing reminder action payload: ${e.message}")
                null
            }
        }

    override suspend fun toggleReminderComplete(reminder: ReminderEntity): Result<Unit> =
        withContext(Dispatchers.IO) {
            val done = !reminder.isCompleted
            val status = if (done) "DISMISSED" else "PENDING"
            reminderDao.updateStatus(reminder.id, status, done)
            if (done) {
                alarmCoordinator?.cancelReminder(reminder.id)
            } else if (reminder.triggerAtUtcMs > System.currentTimeMillis()) {
                alarmCoordinator?.scheduleReminder(reminder.id, reminder.title, reminder.message, reminder.triggerAtUtcMs)
            }
            val payload = JSONObject().apply {
                put("is_completed", done)
                put("status", status)
            }
            execute("PATCH", "/api/v1/productivity/reminders/${reminder.id}", payload)
            Result.success(Unit)
        }

    override suspend fun deleteReminder(reminder: ReminderEntity): Result<Unit> =
        withContext(Dispatchers.IO) {
            reminderDao.deleteById(reminder.id)
            alarmCoordinator?.cancelReminder(reminder.id)
            execute("DELETE", "/api/v1/productivity/reminders/${reminder.id}")
            Result.success(Unit)
        }

    private fun parseReminder(obj: JSONObject): ReminderEntity {
        val triggerMs = parseIsoMs(obj.optString("trigger_at")) ?: System.currentTimeMillis()
        return ReminderEntity(
            id = obj.getString("id"),
            title = obj.getString("title"),
            message = obj.optString("message", obj.getString("title")),
            triggerAtUtcMs = triggerMs,
            timezone = obj.optString("timezone", "Asia/Kolkata"),
            status = obj.optString("status", "PENDING"),
            isCompleted = obj.optBoolean("is_completed", false),
            language = obj.optString("language", "en-US"),
            idempotencyKey = obj.optString("idempotency_key").takeIf { it.isNotBlank() && it != "null" },
            synced = true,
            updatedAtMs = parseIsoMs(obj.optString("updated_at")) ?: System.currentTimeMillis()
        )
    }

    private fun parseIsoMs(raw: String?): Long? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            Instant.parse(if (raw.endsWith("Z") || raw.contains("+")) raw else "${raw}Z").toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}

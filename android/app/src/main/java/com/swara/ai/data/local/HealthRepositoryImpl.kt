package com.swara.ai.data.local

import com.swara.ai.domain.health.Habit
import com.swara.ai.domain.health.HealthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 39 — Room-backed implementation of [HealthRepository].
 *
 * Habit completions are stored as a JSON array of epoch-day strings
 * (e.g. ["2024-08-01", "2024-08-02"]) to allow streak calculation without
 * additional join tables.
 */
@Singleton
class HealthRepositoryImpl @Inject constructor(
    private val db: SwaraDatabase
) : HealthRepository {

    override fun getActiveHabits(): Flow<List<Habit>> =
        db.habitDao().getActiveHabits().map { list ->
            list.map { e ->
                Habit(
                    id = e.id, name = e.name, description = e.description,
                    category = e.category, targetPerDay = e.targetPerDay,
                    currentStreak = e.currentStreak, bestStreak = e.bestStreak,
                    active = e.active, createdAt = e.createdAt
                )
            }
        }

    override suspend fun createHabit(
        name: String, description: String, category: String,
        targetPerDay: Int, reminderTime: String?
    ): String {
        val id = UUID.randomUUID().toString()
        db.habitDao().insert(
            HabitEntity(
                id = id, name = name, description = description,
                category = category, targetPerDay = targetPerDay,
                reminderTime = reminderTime
            )
        )
        return id
    }

    override suspend fun completeHabit(habitId: String) {
        val habit = db.habitDao().getById(habitId) ?: return
        val today = java.time.LocalDate.now().toString()

        val completions = JSONArray(habit.completionsJson)
        // Avoid duplicate completion for today
        for (i in 0 until completions.length()) {
            if (completions.getString(i) == today) return
        }
        completions.put(today)

        // Recalculate streak
        val newStreak = habit.currentStreak + 1
        val bestStreak = maxOf(habit.bestStreak, newStreak)

        db.habitDao().update(
            habit.copy(
                completionsJson = completions.toString(),
                currentStreak = newStreak,
                bestStreak = bestStreak
            )
        )
    }

    override suspend fun archiveHabit(habitId: String) {
        db.habitDao().archive(habitId)
    }

    override suspend fun deleteHabit(habitId: String) {
        db.habitDao().delete(habitId)
    }
}

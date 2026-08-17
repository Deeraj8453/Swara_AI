package com.swara.ai.domain.health

import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Phase 39 — Health & Fitness domain models & repository interface
// ─────────────────────────────────────────────────────────────────────────────

data class WorkoutPlan(
    val name: String,
    val durationMinutes: Int,
    val exercises: List<Exercise>,
    val notes: String = ""
)

data class Exercise(
    val name: String,
    val sets: Int = 3,
    val reps: Int = 12,
    val durationSeconds: Int = 0,   // for timed exercises (plank, etc.)
    val restSeconds: Int = 60
)

data class Habit(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val targetPerDay: Int,
    val currentStreak: Int,
    val bestStreak: Int,
    val active: Boolean,
    val createdAt: Long
)

interface HealthRepository {
    fun getActiveHabits(): Flow<List<Habit>>
    suspend fun createHabit(name: String, description: String, category: String, targetPerDay: Int, reminderTime: String?): String
    suspend fun completeHabit(habitId: String)
    suspend fun archiveHabit(habitId: String)
    suspend fun deleteHabit(habitId: String)
}

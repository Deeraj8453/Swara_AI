package com.swara.ai.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.swara.ai.domain.ai.AiResponseCacheDao
import com.swara.ai.domain.ai.AiResponseCacheEntity
import com.swara.ai.domain.ai.AiUsageDao
import com.swara.ai.domain.ai.AiUsageEvent
import com.swara.ai.domain.audit.AuditEventDao
import com.swara.ai.domain.audit.AuditEventEntity

/**
 * Central Room database for Swara AI.
 *
 * Version history:
 *   v1 — Initial schema
 *   v2 — Added ConversationEntity, MemoryEntity, NoteEntity, TodoEntity
 *   v3 — Added AiUsageEvent for telemetry (Phase 30)
 *   v4 — Added MockInterviewSessionEntity, QuizSessionEntity, StudyPlanEntity (Phase 38)
 *        Added HabitEntity (Phase 39), TripPlanEntity, ExpenseEntity (Phase 40)
 *   v5 — Added AiResponseCacheEntity (Phase 49), AuditEventEntity (Phase 53)
 *
 * Migration strategy: destructive fallback during development.
 * Add explicit migrations before first production Play Store release.
 */
@Database(
    entities = [
        UserEntity::class,
        AlarmEntity::class,
        TimerEntity::class,
        ConversationEntity::class,
        MemoryEntity::class,
        NoteEntity::class,
        TodoEntity::class,
        AiUsageEvent::class,
        MockInterviewSessionEntity::class,
        QuizSessionEntity::class,
        StudyPlanEntity::class,
        HabitEntity::class,
        TripPlanEntity::class,
        ExpenseEntity::class,
        AiResponseCacheEntity::class,
        AuditEventEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class SwaraDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun conversationDao(): ConversationDao
    abstract fun memoryDao(): MemoryDao
    abstract fun noteDao(): NoteDao
    abstract fun todoDao(): TodoDao
    abstract fun aiUsageDao(): AiUsageDao
    abstract fun mockInterviewDao(): MockInterviewDao
    abstract fun quizSessionDao(): QuizSessionDao
    abstract fun studyPlanDao(): StudyPlanDao
    abstract fun habitDao(): HabitDao
    abstract fun tripPlanDao(): TripPlanDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun aiResponseCacheDao(): AiResponseCacheDao
    abstract fun auditEventDao(): AuditEventDao
}


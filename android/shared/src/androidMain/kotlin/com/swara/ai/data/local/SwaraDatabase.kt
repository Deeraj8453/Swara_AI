package com.swara.ai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.swara.ai.domain.ai.AiResponseCacheDao
import com.swara.ai.domain.ai.AiResponseCacheEntity
import com.swara.ai.domain.ai.AiUsageDao
import com.swara.ai.domain.ai.AiUsageEvent
import com.swara.ai.domain.audit.AuditEventDao
import com.swara.ai.domain.audit.AuditEventEntity

/**
 * SwaraDatabase.kt
 * Version 7: adds ReminderEntity + sync fields on NoteEntity/TodoEntity.
 */
@Database(
    entities = [
        UserEntity::class,
        AlarmEntity::class,
        TimerEntity::class,
        ConversationEntity::class,
        MemoryEntity::class,
        DeviceEntity::class,
        SyncQueueEntity::class,
        SyncMetadataEntity::class,
        NoteEntity::class,
        TodoEntity::class,
        ReminderEntity::class,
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
    version = 8,
    exportSchema = false
)
abstract class SwaraDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun conversationDao(): ConversationDao
    abstract fun memoryDao(): MemoryDao
    abstract fun deviceDao(): DeviceDao
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun syncMetadataDao(): SyncMetadataDao
    abstract fun noteDao(): NoteDao
    abstract fun todoDao(): TodoDao
    abstract fun reminderDao(): ReminderDao
    abstract fun aiUsageDao(): AiUsageDao
    abstract fun mockInterviewDao(): MockInterviewDao
    abstract fun quizSessionDao(): QuizSessionDao
    abstract fun studyPlanDao(): StudyPlanDao
    abstract fun habitDao(): HabitDao
    abstract fun tripPlanDao(): TripPlanDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun aiResponseCacheDao(): AiResponseCacheDao
    abstract fun auditEventDao(): AuditEventDao

    companion object {
        @Volatile
        private var INSTANCE: SwaraDatabase? = null

        fun getInstance(context: Context): SwaraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SwaraDatabase::class.java,
                    "swara.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}

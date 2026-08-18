package com.swara.ai.di

import android.content.Context
import androidx.room.Room
import com.swara.ai.data.local.ConversationDao
import com.swara.ai.data.local.ExpenseDao
import com.swara.ai.data.local.HabitDao
import com.swara.ai.data.local.MemoryDao
import com.swara.ai.data.local.MockInterviewDao
import com.swara.ai.data.local.NoteDao
import com.swara.ai.data.local.QuizSessionDao
import com.swara.ai.data.local.StudyPlanDao
import com.swara.ai.data.local.SwaraDatabase
import com.swara.ai.data.local.TodoDao
import com.swara.ai.data.local.TripPlanDao
import com.swara.ai.data.local.UserDao
import com.swara.ai.domain.ai.AiResponseCacheDao
import com.swara.ai.domain.ai.AiUsageDao
import com.swara.ai.domain.audit.AuditEventDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideSwaraDatabase(
        @ApplicationContext context: Context
    ): SwaraDatabase = Room.databaseBuilder(
        context,
        SwaraDatabase::class.java,
        "swara_database"
    )
        .fallbackToDestructiveMigration()
        .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .build()

    // ── Core DAOs ─────────────────────────────────────────────────────────────
    @Provides fun provideUserDao(db: SwaraDatabase): UserDao = db.userDao()
    @Provides fun provideConversationDao(db: SwaraDatabase): ConversationDao = db.conversationDao()
    @Provides fun provideMemoryDao(db: SwaraDatabase): MemoryDao = db.memoryDao()
    @Provides fun provideNoteDao(db: SwaraDatabase): NoteDao = db.noteDao()
    @Provides fun provideTodoDao(db: SwaraDatabase): TodoDao = db.todoDao()
    @Provides fun provideAiUsageDao(db: SwaraDatabase): AiUsageDao = db.aiUsageDao()

    // ── Phase 38 — Learning ───────────────────────────────────────────────────
    @Provides fun provideMockInterviewDao(db: SwaraDatabase): MockInterviewDao = db.mockInterviewDao()
    @Provides fun provideQuizSessionDao(db: SwaraDatabase): QuizSessionDao = db.quizSessionDao()
    @Provides fun provideStudyPlanDao(db: SwaraDatabase): StudyPlanDao = db.studyPlanDao()

    // ── Phase 39 — Health ─────────────────────────────────────────────────────
    @Provides fun provideHabitDao(db: SwaraDatabase): HabitDao = db.habitDao()

    // ── Phase 40 — Travel ─────────────────────────────────────────────────────
    @Provides fun provideTripPlanDao(db: SwaraDatabase): TripPlanDao = db.tripPlanDao()
    @Provides fun provideExpenseDao(db: SwaraDatabase): ExpenseDao = db.expenseDao()

    // ── Phase 49 — AI Response Cache ──────────────────────────────────────────
    @Provides fun provideAiResponseCacheDao(db: SwaraDatabase): AiResponseCacheDao = db.aiResponseCacheDao()

    // ── Phase 53 — Audit Log ──────────────────────────────────────────────────
    @Provides fun provideAuditEventDao(db: SwaraDatabase): AuditEventDao = db.auditEventDao()
}

package com.swara.ai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Phase 38 — Learning Assistant Room DAOs
// ─────────────────────────────────────────────────────────────────────────────

@Dao
interface MockInterviewDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: MockInterviewSessionEntity)

    @Update
    suspend fun update(session: MockInterviewSessionEntity)

    @Query("SELECT * FROM mock_interview_sessions ORDER BY created_at DESC")
    fun getAllSessions(): Flow<List<MockInterviewSessionEntity>>

    @Query("SELECT * FROM mock_interview_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MockInterviewSessionEntity?

    @Query("DELETE FROM mock_interview_sessions WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface QuizSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: QuizSessionEntity)

    @Update
    suspend fun update(session: QuizSessionEntity)

    @Query("SELECT * FROM quiz_sessions ORDER BY created_at DESC")
    fun getAllSessions(): Flow<List<QuizSessionEntity>>

    @Query("SELECT * FROM quiz_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): QuizSessionEntity?

    @Query("DELETE FROM quiz_sessions WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface StudyPlanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(plan: StudyPlanEntity)

    @Update
    suspend fun update(plan: StudyPlanEntity)

    @Query("SELECT * FROM study_plans ORDER BY created_at DESC")
    fun getAllPlans(): Flow<List<StudyPlanEntity>>

    @Query("SELECT * FROM study_plans WHERE active = 1 ORDER BY created_at DESC")
    fun getActivePlans(): Flow<List<StudyPlanEntity>>

    @Query("SELECT * FROM study_plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StudyPlanEntity?

    @Query("DELETE FROM study_plans WHERE id = :id")
    suspend fun delete(id: String)
}

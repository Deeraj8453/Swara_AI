package com.swara.ai.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

// ─────────────────────────────────────────────────────────────────────────────
// Phase 38 — Learning Assistant Room Entities
// ─────────────────────────────────────────────────────────────────────────────

/** Stores a mock interview session and its per-question transcript. */
@Entity(tableName = "mock_interview_sessions")
data class MockInterviewSessionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "topic") val topic: String,
    @ColumnInfo(name = "role") val role: String,
    @ColumnInfo(name = "difficulty") val difficulty: String = "medium",  // easy | medium | hard
    @ColumnInfo(name = "questions_json") val questionsJson: String = "[]",
    @ColumnInfo(name = "answers_json") val answersJson: String = "[]",
    @ColumnInfo(name = "feedback_json") val feedbackJson: String = "[]",
    @ColumnInfo(name = "score") val score: Int = 0,
    @ColumnInfo(name = "completed") val completed: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

/** Stores a quiz session. */
@Entity(tableName = "quiz_sessions")
data class QuizSessionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "subject") val subject: String,
    @ColumnInfo(name = "questions_json") val questionsJson: String = "[]",
    @ColumnInfo(name = "user_answers_json") val userAnswersJson: String = "[]",
    @ColumnInfo(name = "correct_count") val correctCount: Int = 0,
    @ColumnInfo(name = "total_questions") val totalQuestions: Int = 0,
    @ColumnInfo(name = "completed") val completed: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

/** Stores a study plan with multiple milestones. */
@Entity(tableName = "study_plans")
data class StudyPlanEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "topic") val topic: String,
    @ColumnInfo(name = "goal") val goal: String,
    @ColumnInfo(name = "duration_days") val durationDays: Int,
    @ColumnInfo(name = "milestones_json") val milestonesJson: String = "[]",
    @ColumnInfo(name = "progress_percent") val progressPercent: Int = 0,
    @ColumnInfo(name = "active") val active: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

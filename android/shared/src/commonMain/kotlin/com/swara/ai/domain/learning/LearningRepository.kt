package com.swara.ai.domain.learning

import kotlinx.coroutines.flow.Flow

// ─────────────────────────────────────────────────────────────────────────────
// Phase 38 — Learning Assistant domain models & repository interface
// ─────────────────────────────────────────────────────────────────────────────

data class QuizQuestion(
    val question: String,
    val options: List<String>,          // A, B, C, D
    val correctIndex: Int,
    val explanation: String = ""
)

data class InterviewQuestion(
    val question: String,
    val expectedPoints: List<String> = emptyList(),
    val difficulty: String = "medium"
)

data class StudyMilestone(
    val day: Int,
    val title: String,
    val description: String,
    val completed: Boolean = false
)

interface LearningRepository {

    // ── Mock Interview ────────────────────────────────────────────────────────
    suspend fun createInterviewSession(topic: String, role: String, difficulty: String): String
    suspend fun saveInterviewAnswer(sessionId: String, questionIndex: Int, answer: String, feedback: String, score: Int)
    suspend fun completeInterviewSession(sessionId: String, finalScore: Int)
    fun getAllInterviewSessions(): Flow<List<InterviewSessionSummary>>

    // ── Quiz ──────────────────────────────────────────────────────────────────
    suspend fun createQuizSession(subject: String, questions: List<QuizQuestion>): String
    suspend fun saveQuizAnswer(sessionId: String, questionIndex: Int, selectedOption: Int)
    suspend fun completeQuizSession(sessionId: String, correctCount: Int)
    fun getAllQuizSessions(): Flow<List<QuizSessionSummary>>

    // ── Study Plan ────────────────────────────────────────────────────────────
    suspend fun createStudyPlan(topic: String, goal: String, durationDays: Int, milestones: List<StudyMilestone>): String
    suspend fun updateMilestoneProgress(planId: String, milestoneDay: Int, completed: Boolean)
    fun getActivePlans(): Flow<List<StudyPlanSummary>>
    suspend fun deletePlan(planId: String)
}

// ── Summary data classes (for list views) ─────────────────────────────────────

data class InterviewSessionSummary(
    val id: String,
    val topic: String,
    val role: String,
    val difficulty: String,
    val score: Int,
    val completed: Boolean,
    val createdAt: Long
)

data class QuizSessionSummary(
    val id: String,
    val subject: String,
    val correctCount: Int,
    val totalQuestions: Int,
    val completed: Boolean,
    val createdAt: Long
)

data class StudyPlanSummary(
    val id: String,
    val topic: String,
    val goal: String,
    val durationDays: Int,
    val progressPercent: Int,
    val active: Boolean,
    val createdAt: Long
)

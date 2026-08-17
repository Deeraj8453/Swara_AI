package com.swara.ai.data.local

import com.swara.ai.domain.learning.InterviewSessionSummary
import com.swara.ai.domain.learning.LearningRepository
import com.swara.ai.domain.learning.QuizQuestion
import com.swara.ai.domain.learning.QuizSessionSummary
import com.swara.ai.domain.learning.StudyMilestone
import com.swara.ai.domain.learning.StudyPlanSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 38 — Room-backed implementation of [LearningRepository].
 *
 * Serialises complex nested data (questions, milestones) to JSON for
 * compact storage in a single Room column — avoiding over-normalisation
 * for data that is always read in full.
 */
@Singleton
class LearningRepositoryImpl @Inject constructor(
    private val db: SwaraDatabase
) : LearningRepository {

    // ── Mock Interview ─────────────────────────────────────────────────────────

    override suspend fun createInterviewSession(topic: String, role: String, difficulty: String): String {
        val id = UUID.randomUUID().toString()
        db.mockInterviewDao().insert(
            MockInterviewSessionEntity(id = id, topic = topic, role = role, difficulty = difficulty)
        )
        return id
    }

    override suspend fun saveInterviewAnswer(
        sessionId: String, questionIndex: Int, answer: String, feedback: String, score: Int
    ) {
        val session = db.mockInterviewDao().getById(sessionId) ?: return
        val answers = JSONArray(session.answersJson)
        while (answers.length() <= questionIndex) answers.put("")
        answers.put(questionIndex, answer)

        val feedbackArr = JSONArray(session.feedbackJson)
        while (feedbackArr.length() <= questionIndex) feedbackArr.put("")
        feedbackArr.put(questionIndex, feedback)

        db.mockInterviewDao().update(
            session.copy(answersJson = answers.toString(), feedbackJson = feedbackArr.toString())
        )
    }

    override suspend fun completeInterviewSession(sessionId: String, finalScore: Int) {
        val session = db.mockInterviewDao().getById(sessionId) ?: return
        db.mockInterviewDao().update(session.copy(score = finalScore, completed = true))
    }

    override fun getAllInterviewSessions(): Flow<List<InterviewSessionSummary>> =
        db.mockInterviewDao().getAllSessions().map { list ->
            list.map { e ->
                InterviewSessionSummary(
                    id = e.id, topic = e.topic, role = e.role,
                    difficulty = e.difficulty, score = e.score,
                    completed = e.completed, createdAt = e.createdAt
                )
            }
        }

    // ── Quiz ───────────────────────────────────────────────────────────────────

    override suspend fun createQuizSession(subject: String, questions: List<QuizQuestion>): String {
        val id = UUID.randomUUID().toString()
        val arr = JSONArray()
        questions.forEach { q ->
            arr.put(JSONObject().apply {
                put("question", q.question)
                put("options", JSONArray(q.options))
                put("correctIndex", q.correctIndex)
                put("explanation", q.explanation)
            })
        }
        db.quizSessionDao().insert(
            QuizSessionEntity(
                id = id, subject = subject,
                questionsJson = arr.toString(),
                totalQuestions = questions.size
            )
        )
        return id
    }

    override suspend fun saveQuizAnswer(sessionId: String, questionIndex: Int, selectedOption: Int) {
        val session = db.quizSessionDao().getById(sessionId) ?: return
        val answers = JSONArray(session.userAnswersJson)
        while (answers.length() <= questionIndex) answers.put(-1)
        answers.put(questionIndex, selectedOption)
        db.quizSessionDao().update(session.copy(userAnswersJson = answers.toString()))
    }

    override suspend fun completeQuizSession(sessionId: String, correctCount: Int) {
        val session = db.quizSessionDao().getById(sessionId) ?: return
        db.quizSessionDao().update(session.copy(correctCount = correctCount, completed = true))
    }

    override fun getAllQuizSessions(): Flow<List<QuizSessionSummary>> =
        db.quizSessionDao().getAllSessions().map { list ->
            list.map { e ->
                QuizSessionSummary(
                    id = e.id, subject = e.subject,
                    correctCount = e.correctCount, totalQuestions = e.totalQuestions,
                    completed = e.completed, createdAt = e.createdAt
                )
            }
        }

    // ── Study Plan ─────────────────────────────────────────────────────────────

    override suspend fun createStudyPlan(
        topic: String, goal: String, durationDays: Int, milestones: List<StudyMilestone>
    ): String {
        val id = UUID.randomUUID().toString()
        val arr = JSONArray()
        milestones.forEach { m ->
            arr.put(JSONObject().apply {
                put("day", m.day)
                put("title", m.title)
                put("description", m.description)
                put("completed", m.completed)
            })
        }
        db.studyPlanDao().insert(
            StudyPlanEntity(
                id = id, topic = topic, goal = goal,
                durationDays = durationDays, milestonesJson = arr.toString()
            )
        )
        return id
    }

    override suspend fun updateMilestoneProgress(planId: String, milestoneDay: Int, completed: Boolean) {
        val plan = db.studyPlanDao().getById(planId) ?: return
        val arr = JSONArray(plan.milestonesJson)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getInt("day") == milestoneDay) {
                obj.put("completed", completed)
                break
            }
        }
        // Recalculate overall progress
        val total = arr.length()
        var done = 0
        for (i in 0 until arr.length()) { if (arr.getJSONObject(i).getBoolean("completed")) done++ }
        val progress = if (total == 0) 0 else (done * 100) / total

        db.studyPlanDao().update(
            plan.copy(milestonesJson = arr.toString(), progressPercent = progress)
        )
    }

    override fun getActivePlans(): Flow<List<StudyPlanSummary>> =
        db.studyPlanDao().getActivePlans().map { list ->
            list.map { e ->
                StudyPlanSummary(
                    id = e.id, topic = e.topic, goal = e.goal,
                    durationDays = e.durationDays, progressPercent = e.progressPercent,
                    active = e.active, createdAt = e.createdAt
                )
            }
        }

    override suspend fun deletePlan(planId: String) {
        db.studyPlanDao().delete(planId)
    }
}

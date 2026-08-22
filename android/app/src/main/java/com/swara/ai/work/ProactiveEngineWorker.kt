package com.swara.ai.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.swara.ai.domain.agent.ProactiveAgent
import com.swara.ai.domain.proactive.ProactiveContextBuilder
import com.swara.ai.domain.system.SwaraNotificationManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Phase 56 — Proactive AI Background Worker.
 *
 * Runs periodically to evaluate the user's context and decide if Swara should
 * push an intelligent suggestion. Implements a rate-limiter to prevent notification spam.
 */
@HiltWorker
class ProactiveEngineWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val contextBuilder: ProactiveContextBuilder,
    private val proactiveAgent: ProactiveAgent,
    private val notificationManager: SwaraNotificationManager
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ProactiveWorker"
        const val WORK_NAME = "ProactiveEngineWork"
        
        // Simple shared preferences rate limiting
        private const val PREFS_NAME = "proactive_prefs"
        private const val KEY_NOTIFS_TODAY = "notifs_today"
        private const val KEY_LAST_NOTIF_DAY = "last_notif_day"
        private const val MAX_NOTIFS_PER_DAY = 2
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Running Proactive AI Engine...")
            
            if (isRateLimited()) {
                Log.d(TAG, "Rate limit reached. Skipping evaluation.")
                return@withContext Result.success()
            }

            val proactiveContext = contextBuilder.buildContext()
            Log.d(TAG, "Context gathered: \$proactiveContext")

            val decision = proactiveAgent.evaluateContext(proactiveContext)
            Log.d(TAG, "Decision: \$decision")

            if (decision.shouldNotify) {
                notificationManager.showProactiveSuggestion(
                    title = decision.suggestionTitle,
                    message = decision.suggestionMessage,
                    intentAction = decision.intentAction
                )
                incrementRateLimit()
            }

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Proactive engine failed", e)
            Result.retry()
        }
    }

    private fun isRateLimited(): Boolean {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = java.time.LocalDate.now().toString()
        val lastDay = prefs.getString(KEY_LAST_NOTIF_DAY, "")
        
        if (lastDay != today) {
            // Reset for a new day
            prefs.edit()
                .putString(KEY_LAST_NOTIF_DAY, today)
                .putInt(KEY_NOTIFS_TODAY, 0)
                .apply()
            return false
        }
        
        val count = prefs.getInt(KEY_NOTIFS_TODAY, 0)
        return count >= MAX_NOTIFS_PER_DAY
    }

    private fun incrementRateLimit() {
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_NOTIFS_TODAY, 0)
        prefs.edit().putInt(KEY_NOTIFS_TODAY, count + 1).apply()
    }
}

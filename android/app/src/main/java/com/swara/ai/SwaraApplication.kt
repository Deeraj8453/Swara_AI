package com.swara.ai

import android.app.Application
import android.os.Build
import android.os.StrictMode
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Application class for Swara AI.
 *
 * Responsibilities:
 *   • Firebase / Crashlytics initialisation (Phase 22)
 *   • StrictMode in debug builds (Phase 20)
 */
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.swara.ai.work.ProactiveEngineWorker
import java.util.concurrent.TimeUnit

import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import com.swara.ai.di.appModule

class SwaraApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        
        // Initialize Koin DI
        startKoin {
            androidLogger()
            androidContext(this@SwaraApplication)
            modules(appModule)
        }

        // Phase 22 — Firebase (requires google-services.json in app/)
        // If the file is absent, FirebaseApp.initializeApp returns null gracefully.
        try {
            FirebaseApp.initializeApp(this)
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)
            Log.d("SwaraApplication", "Firebase initialised")
        } catch (e: Exception) {
            Log.w("SwaraApplication", "Firebase init skipped: \${e.message}")
        }

        // Phase 56 — Proactive AI worker scheduling
        val proactiveWorkRequest = PeriodicWorkRequestBuilder<ProactiveEngineWorker>(4, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            ProactiveEngineWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            proactiveWorkRequest
        )

        // Phase 20 — StrictMode: detect disk/network on main thread in debug
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (isDebugBuild()) {
                StrictMode.setThreadPolicy(
                    StrictMode.ThreadPolicy.Builder()
                        .detectDiskReads()
                        .detectDiskWrites()
                        .detectNetwork()
                        .penaltyLog()
                        .build()
                )
                StrictMode.setVmPolicy(
                    StrictMode.VmPolicy.Builder()
                        .detectLeakedSqlLiteObjects()
                        .detectLeakedClosableObjects()
                        .detectActivityLeaks()
                        .penaltyLog()
                        .build()
                )
            }
        }
    }

    private fun isDebugBuild(): Boolean =
        try { Class.forName("com.swara.ai.BuildConfig")
            .getField("DEBUG").getBoolean(null) } catch (_: Exception) { false }
}

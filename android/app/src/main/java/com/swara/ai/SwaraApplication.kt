package com.swara.ai

import android.app.Application
import android.os.Build
import android.os.StrictMode
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.HiltAndroidApp

/**
 * Application class for Swara AI.
 *
 * Responsibilities:
 *   • Hilt code generation trigger
 *   • Firebase / Crashlytics initialisation (Phase 22)
 *   • StrictMode in debug builds (Phase 20)
 */
@HiltAndroidApp
class SwaraApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // Phase 22 — Firebase (requires google-services.json in app/)
        // If the file is absent, FirebaseApp.initializeApp returns null gracefully.
        try {
            FirebaseApp.initializeApp(this)
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)
            Log.d("SwaraApplication", "Firebase initialised")
        } catch (e: Exception) {
            Log.w("SwaraApplication", "Firebase init skipped: ${e.message}")
        }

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

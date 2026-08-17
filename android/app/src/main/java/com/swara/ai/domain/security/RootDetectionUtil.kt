package com.swara.ai.domain.security

import android.content.Context
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 21 — Root Detection Utility.
 *
 * Checks multiple signals for a potentially compromised device.
 * No single check is definitive — a combination of signals is used.
 *
 * On detection, the app should:
 *   1. Show a warning to the user.
 *   2. Disable sensitive features (biometrics, clipboard auto-paste).
 *   3. Optionally block session creation (per business policy).
 *
 * Note: Root detection can be circumvented by sophisticated users — it raises
 * the bar but is not a hard security boundary. Combine with Play Integrity API
 * for production hardening.
 */
@Singleton
class RootDetectionUtil @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "RootDetection"

        private val SU_PATHS = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/system/su", "/system/bin/.ext/su", "/system/usr/we-need-root/su-backup",
            "/data/local/su", "/data/local/bin/su", "/data/local/xbin/su",
            "/su/bin/su", "/magisk/.core/bin/su"
        )

        private val KNOWN_ROOT_PACKAGES = listOf(
            "com.noshufou.android.su",
            "com.thirdparty.superuser",
            "eu.chainfire.supersu",
            "com.koushikdutta.superuser",
            "com.zachspong.temprootremovejb",
            "com.ramdroid.appquarantine",
            "com.topjohnwu.magisk"
        )
    }

    /** Returns true if any root indicator is detected. */
    fun isRooted(): Boolean {
        val checks = listOf(
            ::checkSuBinaries,
            ::checkTestKeys,
            ::checkRootPackages,
            ::checkWritableSystem,
            ::checkMagisk
        )
        return checks.any { check ->
            try { check().also { if (it) Log.w(TAG, "${check.name} detected root") } }
            catch (e: Exception) { false }
        }
    }

    private fun checkSuBinaries(): Boolean =
        SU_PATHS.any { File(it).exists() }

    private fun checkTestKeys(): Boolean =
        Build.TAGS?.contains("test-keys") == true

    private fun checkRootPackages(): Boolean {
        val pm = context.packageManager
        return KNOWN_ROOT_PACKAGES.any { pkg ->
            try { pm.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
        }
    }

    private fun checkWritableSystem(): Boolean = try {
        val mount = File("/proc/mounts").readText()
        mount.contains("/system rw") || mount.contains("/system ext4 rw")
    } catch (_: Exception) { false }

    private fun checkMagisk(): Boolean =
        File("/sbin/.magisk").exists() || File("/data/adb/magisk").exists()
}

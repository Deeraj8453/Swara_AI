package com.swara.ai.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.swara.ai.data.local.SettingsRepositoryImpl
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Restarts [WakeWordService] after device reboot and after the service is
 * killed by the system. Registered for:
 *   • android.intent.action.BOOT_COMPLETED
 *   • android.intent.action.MY_PACKAGE_REPLACED  (app update)
 *
 * Only restarts the service if the user had wake word enabled.
 */
@AndroidEntryPoint
class WakeWordReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "WakeWordReceiver"
    }

    @Inject lateinit var settingsRepository: SettingsRepositoryImpl

    // Use a background scope since onReceive must return immediately
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TAG, "Received broadcast: $action")

        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            scope.launch {
                val wakeWordEnabled = settingsRepository.getWakeWordEnabled().first()
                if (wakeWordEnabled) {
                    Log.i(TAG, "Auto-restarting WakeWordService after $action")
                    WakeWordService.start(context)
                }
            }
        }
    }
}

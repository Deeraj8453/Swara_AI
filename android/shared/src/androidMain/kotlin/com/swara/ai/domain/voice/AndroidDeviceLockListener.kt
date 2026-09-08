package com.swara.ai.domain.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log

/**
 * AndroidDeviceLockListener.kt
 *
 * Listens for device lock/screen off events to invalidate verification sessions.
 */
actual class AndroidDeviceLockListener actual constructor(
    private val context: Context
) : DeviceLockListener {

    companion object {
        private const val TAG = "DeviceLockListener"
    }

    private var receiver: BroadcastReceiver? = null
    private var lockCallback: ((String) -> Unit)? = null

    override fun onDeviceLock(callback: (String) -> Unit) {
        lockCallback = callback
        registerReceiver()
    }

    private fun registerReceiver() {
        if (receiver != null) return

        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val action = intent.action
                when (action) {
                    Intent.ACTION_SCREEN_OFF,
                    Intent.ACTION_SCREEN_ON -> {
                        // Screen off doesn't necessarily mean locked, but we treat it as potential lock
                        // The KEYGUARD_LOCKED intent is more reliable but only available on some versions
                        val reason = when (action) {
                            Intent.ACTION_SCREEN_OFF -> "Screen turned off"
                            Intent.ACTION_SCREEN_ON -> "Screen turned on (re-verification recommended)"
                            else -> "Device state changed"
                        }
                        Log.d(TAG, "Device lock event: $reason")
                        lockCallback?.invoke(reason)
                    }
                    "android.intent.action.USER_PRESENT" -> {
                        // User unlocked device
                        Log.d(TAG, "User present - device unlocked")
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction("android.intent.action.USER_PRESENT")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Register for foreground service if needed
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver!!, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver!!, filter)
            }
            Log.d(TAG, "Device lock listener registered")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register device lock listener", e)
        }
    }

    fun unregister() {
        receiver?.let {
            try {
                context.unregisterReceiver(it)
                Log.d(TAG, "Device lock listener unregistered")
            } catch (e: Exception) {
                Log.w(TAG, "Error unregistering receiver", e)
            }
            receiver = null
        }
    }
}
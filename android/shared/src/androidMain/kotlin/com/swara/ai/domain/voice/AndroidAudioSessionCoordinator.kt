package com.swara.ai.domain.voice

import android.util.Log

/**
 * AndroidAudioSessionCoordinator.kt
 */
class AndroidAudioSessionCoordinator : AudioSessionCoordinator {

    companion object {
        private const val TAG = "AudioSessionCoordinator"
    }

    private var currentOwner: Any? = null
    private val lock = Any()

    override fun requestMicrophone(requester: Any): Boolean {
        synchronized(lock) {
            if (currentOwner == requester) return true
            
            if (currentOwner != null) {
                Log.w(TAG, "Microphone requested by $requester but currently owned by $currentOwner. Denied.")
                return false
            }

            Log.i(TAG, "Microphone ownership granted to $requester")
            currentOwner = requester
            return true
        }
    }

    override fun releaseMicrophone(requester: Any) {
        synchronized(lock) {
            if (currentOwner == requester) {
                Log.i(TAG, "Microphone ownership released by $requester")
                currentOwner = null
            } else {
                Log.w(TAG, "$requester tried to release microphone, but it is owned by $currentOwner")
            }
        }
    }

    override fun ownsMicrophone(requester: Any): Boolean {
        synchronized(lock) {
            return currentOwner == requester
        }
    }
}

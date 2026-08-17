package com.swara.ai.domain.vision

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ScreenshotDetector(private val context: Context) {

    private val _latestScreenshotUri = MutableStateFlow<Uri?>(null)
    val latestScreenshotUri: StateFlow<Uri?> = _latestScreenshotUri.asStateFlow()

    private var contentObserver: ContentObserver? = null

    fun start() {
        contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                super.onChange(selfChange, uri)
                if (uri != null && uri.toString().contains("media")) {
                    detectScreenshot(uri)
                }
            }
        }
        
        context.contentResolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            contentObserver!!
        )
    }

    fun stop() {
        contentObserver?.let {
            context.contentResolver.unregisterContentObserver(it)
        }
    }

    private fun detectScreenshot(uri: Uri) {
        try {
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.DATA),
                null,
                null,
                null
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val path = it.getString(it.getColumnIndexOrThrow(MediaStore.Images.Media.DATA))
                    if (path.lowercase().contains("screenshot")) {
                        Log.d("ScreenshotDetector", "Detected screenshot at: $path")
                        _latestScreenshotUri.value = uri
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("ScreenshotDetector", "Failed to query media store", e)
        }
    }
}

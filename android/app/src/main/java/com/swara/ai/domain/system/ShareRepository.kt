package com.swara.ai.domain.system

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext

class ShareRepository (
    @ApplicationContext private val context: Context
) {
    /**
     * Launches the system Share Sheet.
     */
    fun shareText(text: String, title: String = "Share via") {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        val shareIntent = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(shareIntent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

package com.swara.ai.domain.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClipboardRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    /**
     * Copies text to the system clipboard.
     */
    fun copyToClipboard(label: String, text: String) {
        val clip = ClipData.newPlainText(label, text)
        clipboardManager.setPrimaryClip(clip)
    }

    /**
     * Reads the current text from the system clipboard, if available.
     */
    fun readFromClipboard(): String? {
        if (clipboardManager.hasPrimaryClip() && clipboardManager.primaryClipDescription?.hasMimeType(
                android.content.ClipDescription.MIMETYPE_TEXT_PLAIN
            ) == true
        ) {
            val item = clipboardManager.primaryClip?.getItemAt(0)
            return item?.text?.toString()
        }
        return null
    }
}

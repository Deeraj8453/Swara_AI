package com.swara.ai.domain.system

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract


class ContactsRepository (
    private val context: Context
) {
    /**
 * ContactsRepository.kt
 */
    fun launchContactPicker() {
        val intent = Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

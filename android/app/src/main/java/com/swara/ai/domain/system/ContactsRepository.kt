package com.swara.ai.domain.system

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import dagger.hilt.android.qualifiers.ApplicationContext

class ContactsRepository (
    @ApplicationContext private val context: Context
) {
    /**
     * Launches the system Contact Picker.
     * Does not require READ_CONTACTS permission since we are using the system picker.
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

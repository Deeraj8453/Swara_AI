package com.swara.ai.domain.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppLauncherTool @Inject constructor(
    @ApplicationContext private val context: Context
) : SwaraTool {

    override val name = "launch_app"
    override val description = "Launch an installed app on the device by name (e.g. 'YouTube', 'Settings', 'WhatsApp')."
    
    override fun schema(): Map<String, Any> = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "appName" to mapOf(
                    "type" to "string",
                    "description" to "The exact or partial name of the app to launch."
                )
            ),
            "required" to listOf("appName")
        )
    )

    override suspend fun execute(args: Map<String, String>): String = withContext(Dispatchers.IO) {
        val appName = args["appName"] ?: return@withContext "Error: Missing appName."
        try {
            val pm = context.packageManager
            val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            
            // Find the best match
            val targetApp = packages.find { appInfo ->
                val label = pm.getApplicationLabel(appInfo).toString()
                label.equals(appName, ignoreCase = true)
            } ?: packages.find { appInfo ->
                val label = pm.getApplicationLabel(appInfo).toString()
                label.contains(appName, ignoreCase = true)
            }

            if (targetApp != null) {
                val launchIntent = pm.getLaunchIntentForPackage(targetApp.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    "Successfully launched ${pm.getApplicationLabel(targetApp)}."
                } else {
                    "Cannot launch $appName (no launch intent available)."
                }
            } else {
                "App '$appName' not found on device."
            }
        } catch (e: Exception) {
            "Error launching app: ${e.message}"
        }
    }
}

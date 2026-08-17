package com.swara.ai

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.swara.ai.presentation.chat.ChatViewModel
import com.swara.ai.presentation.navigation.NavGraph
import com.swara.ai.presentation.theme.SwaraTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        /** Extra set by WakeWordService when it wakes the user into chat. */
        const val EXTRA_WAKE_WORD_TRIGGERED = "extra_wake_word_triggered"
    }

    // Obtain a reference to ChatViewModel so we can relay wake word triggers.
    // Using activityViewModels ensures the same instance as ChatScreen.
    private val chatViewModel: ChatViewModel by viewModels()

    @Inject lateinit var billingRepository: BillingRepository
    @Inject lateinit var systemIntentsRepository: SystemIntentsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Phase 21 — Security: prevent screenshots / screen recording
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        handleWakeWordIntent(intent)

        setContent {
            SwaraTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NavGraph(
                        billingRepository = billingRepository,
                        systemIntentsRepository = systemIntentsRepository
                    )
                }
            }
        }
    }

    /** Called when the activity is re-launched (e.g. from the notification) via singleTop. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleWakeWordIntent(intent)
    }

    private fun handleWakeWordIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_WAKE_WORD_TRIGGERED, false) == true) {
            // Relay to ChatViewModel so it opens the mic immediately
            chatViewModel.onWakeWordTriggered()
        }
    }
}

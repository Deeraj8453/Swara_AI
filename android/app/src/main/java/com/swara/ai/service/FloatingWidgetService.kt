package com.swara.ai.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.swara.ai.domain.agent.AgentEvent
import com.swara.ai.domain.agent.AgentOrchestrator
import com.swara.ai.domain.voice.VoiceEngine
import com.swara.ai.presentation.theme.SwaraTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class FloatingWidgetService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    @Inject lateinit var voiceEngine: VoiceEngine
    @Inject lateinit var agentOrchestrator: AgentOrchestrator

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        setupFloatingWidget()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingWidget() {
        composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingWidgetService)
            setViewTreeSavedStateRegistryOwner(this@FloatingWidgetService)
            setContent {
                SwaraTheme(dynamicColor = true) {
                    FloatingWidgetUI()
                }
            }
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 200
        }

        windowManager.addView(composeView, layoutParams)
    }

    @Composable
    private fun FloatingWidgetUI() {
        var isExpanded by remember { mutableStateOf(false) }
        var isListening by remember { mutableStateOf(false) }
        var aiResponse by remember { mutableStateOf("") }
        var currentTaskId by remember { mutableStateOf<String?>(null) }
        
        // Observe voice engine
        LaunchedEffect(Unit) {
            launch {
                voiceEngine.isListening.collect { listening ->
                    isListening = listening
                }
            }
            launch {
                voiceEngine.finalText.collect { text ->
                    if (text.isNotBlank() && isListening) {
                        isListening = false
                        aiResponse = "Thinking..."
                        currentTaskId = agentOrchestrator.submit(text)
                    }
                }
            }
            launch {
                agentOrchestrator.events.collect { event ->
                    when (event) {
                        is AgentEvent.TaskCompleted -> {
                            if (event.task.id == currentTaskId) {
                                aiResponse = event.task.finalResult ?: "Done"
                                voiceEngine.speak(aiResponse)
                            }
                        }
                        is AgentEvent.TaskFailed -> {
                            if (event.task.id == currentTaskId) {
                                aiResponse = "Failed: ${event.reason}"
                            }
                        }
                        is AgentEvent.AiToken -> {
                            if (event.taskId == currentTaskId) {
                                if (aiResponse == "Thinking...") aiResponse = ""
                                aiResponse += event.token
                            }
                        }
                        else -> {}
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .padding(8.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        layoutParams?.let { params ->
                            params.x += dragAmount.x.roundToInt()
                            params.y += dragAmount.y.roundToInt()
                            windowManager.updateViewLayout(composeView, params)
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Main FAB
            FloatingActionButton(
                onClick = { 
                    if (isExpanded && isListening) {
                        voiceEngine.stopListening()
                    } else {
                        isExpanded = true
                        aiResponse = "Listening..."
                        voiceEngine.startListening()
                    }
                },
                containerColor = if (isListening) MaterialTheme.colorScheme.error 
                                 else MaterialTheme.colorScheme.primary,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Mic, contentDescription = "Voice Input", tint = Color.White)
            }

            // Expanded Response Panel
            AnimatedVisibility(visible = isExpanded) {
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                        .widthIn(min = 100.dp, max = 250.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = aiResponse,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { 
                            isExpanded = false
                            voiceEngine.stopListening()
                            voiceEngine.speak("") // interrupt
                            currentTaskId?.let { serviceScope.launch { agentOrchestrator.cancel(it) } }
                        },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceScope.cancel()
        if (composeView != null) {
            windowManager.removeView(composeView)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
}

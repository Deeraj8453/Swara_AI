package com.swara.ai.domain.tools

import com.swara.ai.domain.voice.ActionSensitivity
import com.swara.ai.domain.voice.IdentityPolicyDecision
import com.swara.ai.domain.voice.OwnerIdentityState
import kotlinx.coroutines.flow.StateFlow

/**
 * ToolAuthorizationLayer.kt
 *
 * Security layer that all tool invocations must pass through.
 * Enforces identity-based authorization for tool execution.
 * 
 * This is the central point where tool requests are authorized based on
 * the current owner identity state.
 */
interface ToolAuthorizationLayer {

    /**
     * Check if a tool can be invoked given current identity state.
     * 
     * @param toolId The tool identifier
     * @param toolActionDescription Human-readable description of what the tool does
     * @return Authorization decision
     */
    fun authorizeTool(
        toolId: String,
        toolActionDescription: String
    ): ToolAuthorizationDecision

    /** Current owner identity state for reactive authorization. */
    val ownerIdentityState: StateFlow<OwnerIdentityState>
}

// ─── Tool Authorization Decision ──────────────────────────────────────────────

sealed interface ToolAuthorizationDecision {
    /** Tool execution allowed */
    data class Allow(val reason: String = "Authorized") : ToolAuthorizationDecision
    
    /** Tool execution allowed but with limited scope/result */
    data class AllowLimited(val reason: String, val limitations: List<String>) : ToolAuthorizationDecision
    
    /** Step-up authentication required before tool execution */
    data class RequireStepUp(
        val action: String,
        val sessionId: String,
        val reason: String
    ) : ToolAuthorizationDecision
    
    /** Tool execution denied */
    data class Deny(val reason: String) : ToolAuthorizationDecision
}

// ─── Risk Classifier ──────────────────────────────────────────────────────────

/**
 * Classifies tools by their risk/sensitivity level.
 * Can be extended with custom rules.
 */
interface RiskClassifier {

    /** Get the sensitivity level for a tool. */
    fun classify(toolId: String, actionDescription: String): ActionSensitivity

    /** Register a tool's sensitivity (for dynamic configuration). */
    fun registerToolSensitivity(toolId: String, sensitivity: ActionSensitivity)
}

// ─── Default Risk Classifier ──────────────────────────────────────────────────

class DefaultRiskClassifier : RiskClassifier {

    private val toolSensitivities = mutableMapOf<String, ActionSensitivity>()

    init {
        // Default classifications
        registerToolSensitivity("web_search", ActionSensitivity.PUBLIC)
        registerToolSensitivity("calculator", ActionSensitivity.PUBLIC)
        registerToolSensitivity("weather", ActionSensitivity.PUBLIC)
        registerToolSensitivity("news", ActionSensitivity.PUBLIC)
        
        registerToolSensitivity("calendar_read", ActionSensitivity.PERSONAL)
        registerToolSensitivity("calendar_write", ActionSensitivity.SENSITIVE)
        registerToolSensitivity("contacts_read", ActionSensitivity.PERSONAL)
        registerToolSensitivity("contacts_write", ActionSensitivity.SENSITIVE)
        registerToolSensitivity("email_read", ActionSensitivity.PERSONAL)
        registerToolSensitivity("email_send", ActionSensitivity.SENSITIVE)
        registerToolSensitivity("sms_send", ActionSensitivity.SENSITIVE)
        registerToolSensitivity("call_make", ActionSensitivity.SENSITIVE)
        
        registerToolSensitivity("memory_read", ActionSensitivity.PERSONAL)
        registerToolSensitivity("memory_write", ActionSensitivity.SENSITIVE)
        registerToolSensitivity("memory_delete", ActionSensitivity.CRITICAL)
        registerToolSensitivity("conversation_read", ActionSensitivity.PERSONAL)
        registerToolSensitivity("conversation_delete", ActionSensitivity.CRITICAL)
        
        registerToolSensitivity("settings_read", ActionSensitivity.PERSONAL)
        registerToolSensitivity("settings_write", ActionSensitivity.SENSITIVE)
        registerToolSensitivity("voice_identity_manage", ActionSensitivity.CRITICAL)
        registerToolSensitivity("account_delete", ActionSensitivity.CRITICAL)
        registerToolSensitivity("payment", ActionSensitivity.CRITICAL)
        registerToolSensitivity("financial", ActionSensitivity.CRITICAL)
    }

    override fun classify(toolId: String, actionDescription: String): ActionSensitivity {
        return toolSensitivities[toolId] ?: classifyByDescription(actionDescription)
    }

    override fun registerToolSensitivity(toolId: String, sensitivity: ActionSensitivity) {
        toolSensitivities[toolId] = sensitivity
    }

    private fun classifyByDescription(description: String): ActionSensitivity {
        val lower = description.lowercase()
        
        if (lower.contains("delete") || lower.contains("remove") || lower.contains("payment") ||
            lower.contains("financial") || lower.contains("password") || lower.contains("account")) {
            return ActionSensitivity.CRITICAL
        }
        if (lower.contains("send") || lower.contains("write") || lower.contains("create") ||
            lower.contains("modify") || lower.contains("update") || lower.contains("call") ||
            lower.contains("message") || lower.contains("email")) {
            return ActionSensitivity.SENSITIVE
        }
        if (lower.contains("read") || lower.contains("view") || lower.contains("get") ||
            lower.contains("list") || lower.contains("search") || lower.contains("personal") ||
            lower.contains("my ") || lower.contains("mine")) {
            return ActionSensitivity.PERSONAL
        }
        return ActionSensitivity.PUBLIC
    }
}

// ─── Default Tool Authorization Layer ─────────────────────────────────────────

class DefaultToolAuthorizationLayer(
    private val riskClassifier: RiskClassifier,
    private val identityPolicyEngine: com.swara.ai.domain.voice.IdentityPolicyEngine,
    private val voiceIdentityRepository: com.swara.ai.domain.voice.VoiceIdentityRepository
) : ToolAuthorizationLayer {

    override val ownerIdentityState: StateFlow<OwnerIdentityState> = voiceIdentityRepository.ownerIdentityState

    override fun authorizeTool(toolId: String, toolActionDescription: String): ToolAuthorizationDecision {
        val sensitivity = riskClassifier.classify(toolId, toolActionDescription)
        val currentState = voiceIdentityRepository.ownerIdentityState.value
        val policyDecision = identityPolicyEngine.checkAccess(currentState, sensitivity, toolId)

        return when (policyDecision) {
            is IdentityPolicyDecision.Allow -> ToolAuthorizationDecision.Allow("Tool '$toolId' authorized")
            is IdentityPolicyDecision.AllowLimited -> ToolAuthorizationDecision.AllowLimited(
                reason = policyDecision.reason,
                limitations = listOf("No personal data access", "Generic responses only")
            )
            is IdentityPolicyDecision.RequireStepUp -> ToolAuthorizationDecision.RequireStepUp(
                action = policyDecision.action,
                sessionId = policyDecision.sessionId,
                reason = policyDecision.reason
            )
            is IdentityPolicyDecision.Deny -> ToolAuthorizationDecision.Deny(policyDecision.reason)
        }
    }
}
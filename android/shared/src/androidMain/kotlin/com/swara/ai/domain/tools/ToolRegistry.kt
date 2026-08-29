package com.swara.ai.domain.tools

import android.util.Log
import org.json.JSONObject

/**
 * ToolRegistry.kt
 */
class ToolRegistry (
    private val clipboardTool: ClipboardTool,
    private val shareTool: ShareTool,
    private val appLauncherTool: AppLauncherTool,
    private val knowledgeVaultTool: KnowledgeVaultTool,
    private val gmailTool: GmailTool,
    private val spotifyTool: SpotifyTool
) {

    companion object {
        private const val TAG = "ToolRegistry"
        // TODO: Inject OPENWEATHERMAP_API_KEY via BuildConfig or secure prefs
        private const val WEATHER_API_KEY = ""
    }

    private val tools: MutableMap<String, SwaraTool> = mutableMapOf()

    init {
        register(CalculatorTool())
        register(UnitConverterTool())
        register(WeatherTool(WEATHER_API_KEY))
        register(WikipediaTool())
        register(DictionaryTool())
        register(CurrencyTool())
        register(knowledgeVaultTool)
        register(gmailTool)
        register(spotifyTool)
        register(WebSearchTool())
        register(SmartHomeTool())
        register(DocumentReadTool())
        
        // Android native tools injected via Hilt
        register(clipboardTool)
        register(shareTool)
        register(appLauncherTool)
    }



    fun register(SwaraTool: SwaraTool) {
        tools[SwaraTool.name] = SwaraTool
        Log.d(TAG, "Registered SwaraTool: ${SwaraTool.name}")
    }

    fun getTool(name: String): SwaraTool? = tools[name]

    fun allTools(): List<SwaraTool> = tools.values.toList()

    /** Full schema list for LLM function-calling context injection. */
    fun allSchemas(): List<Map<String, Any>> = tools.values.map { it.schema() }
}

/**
 * Parses the AI token stream for [TOOL_CALL:{...}] blocks and executes them.
 *
 * all SwaraTool calls now flow through [ToolRiskEngine] and [ToolAuthorizationLayer] before
 * execution. HIGH/CRITICAL risk tools suspend until the user confirms.
 * Identity-based authorization is enforced for all personal/sensitive tools.
 *
 * Returns the same tokens with any TOOL_CALL blocks replaced by their results,
 * so the final conversation text reads naturally.
 */
class ToolDispatcherImpl (
    private val registry: ToolRegistry,
    private val riskEngine: ToolRiskEngine,
    private val auditLogger: com.swara.ai.domain.audit.AuditLogger,
    private val authorizationLayer: ToolAuthorizationLayer
) : ToolDispatcher {
    companion object {
        private const val TAG = "ToolDispatcher"
        private val TOOL_CALL_REGEX = Regex("""\\[TOOL_CALL:(\{.*?})]""", RegexOption.DOT_MATCHES_ALL)
    }

    /**
     * Process an accumulated AI response string.
     * Finds all TOOL_CALL blocks, evaluates risk and identity authorization, executes if permitted,
     * and substitutes results inline.
     */
    override suspend fun processResponse(response: String): String {
        var result = response
        val matches = TOOL_CALL_REGEX.findAll(response).toList()
        if (matches.isEmpty()) return response

        for (match in matches) {
            try {
                val json = org.json.JSONObject(match.groupValues[1])
                val name = json.getString("name")
                val argsJson = json.optJSONObject("args") ?: org.json.JSONObject()
                val args = mutableMapOf<String, String>()
                argsJson.keys().forEach { k -> args[k] = argsJson.getString(k) }

                val toolResult = execute(name, args)
                result = result.replace(match.value, toolResult)
            } catch (e: Exception) {
                Log.e(TAG, "SwaraTool execution error: ${e.message}")
                result = result.replace(match.value, "SwaraTool error: ${e.localizedMessage}")
            }
        }
        return result
    }

    /**
     * Directly execute a SwaraTool by name (used by Agent Framework).
     * All calls flow through [ToolRiskEngine] and [ToolAuthorizationLayer] for authorization.
     */
    override suspend fun execute(name: String, args: Map<String, String>): String {
        val SwaraTool = registry.getTool(name)
            ?: return "Unknown SwaraTool: $name".also { Log.w(TAG, "SwaraTool not found: $name") }

        val description = "Execute SwaraTool '$name' with args: ${args.entries.take(3).joinToString { "${it.key}=${it.value.take(50)}" }}"

        // First check identity-based authorization
        val authDecision = authorizationLayer.authorizeTool(name, description)
        when (authDecision) {
            is ToolAuthorizationDecision.Deny -> {
                Log.i(TAG, "SwaraTool '$name' denied by identity policy: ${authDecision.reason}")
                auditLogger.log(
                    action = description,
                    toolName = name,
                    riskLevel = SwaraTool.riskLevel,
                    confirmed = false,
                    outcome = com.swara.ai.domain.audit.AuditOutcome.DENIED,
                    failureReason = authDecision.reason
                )
                return "Access denied: ${authDecision.reason}"
            }
            is ToolAuthorizationDecision.RequireStepUp -> {
                Log.i(TAG, "SwaraTool '$name' requires step-up: ${authDecision.reason}")
                // The UI layer should handle step-up auth and retry
                return "Step-up authentication required: ${authDecision.reason}"
            }
            is ToolAuthorizationDecision.AllowLimited -> {
                Log.w(TAG, "SwaraTool '$name' allowed with limitations: ${authDecision.reason}")
                // Execute but note limitations in audit
                auditLogger.log(
                    action = description,
                    toolName = name,
                    riskLevel = SwaraTool.riskLevel,
                    confirmed = false,
                    outcome = com.swara.ai.domain.audit.AuditOutcome.SUCCESS,
                    failureReason = "Limited access: ${authDecision.limitations.joinToString(", ")}"
                )
                // Continue to risk engine check
            }
            is ToolAuthorizationDecision.Allow -> {
                // Continue to risk engine check
            }
        }

        // Then check risk-based authorization
        return when (val decision = riskEngine.evaluate(SwaraTool, args, description)) {
            is ExecutionDecision.Allow -> {
                Log.d(TAG, "Executing SwaraTool: $name")
                try {
                    val result = SwaraTool.execute(args)
                    if (SwaraTool.riskLevel.requiresAuditLog) {
                        auditLogger.log(
                            action = description,
                            toolName = name,
                            riskLevel = SwaraTool.riskLevel,
                            confirmed = SwaraTool.riskLevel.requiresConfirmation,
                            outcome = com.swara.ai.domain.audit.AuditOutcome.SUCCESS
                        )
                    }
                    result
                } catch (e: Exception) {
                    auditLogger.log(
                        action = description,
                        toolName = name,
                        riskLevel = SwaraTool.riskLevel,
                        confirmed = false,
                        outcome = com.swara.ai.domain.audit.AuditOutcome.FAILURE,
                        failureReason = e.message
                    )
                    "SwaraTool '$name' failed: ${e.localizedMessage}"
                }
            }
            is ExecutionDecision.Deny -> {
                Log.i(TAG, "SwaraTool '$name' denied by risk engine: ${decision.reason}")
                "Action cancelled: ${decision.reason}"
            }
        }
    }
}


package com.swara.ai.domain.tools

import android.util.Log
import org.json.JSONObject

/**
 * Phase 19 — Plugin Registry.
 *
 * Central registry for all [SwaraTool] implementations.
 * Tools are registered at startup. The [ToolDispatcher] calls this to
 * look up and execute tools when the AI stream contains a TOOL_CALL block.
 *
 * Tool call format in the AI stream:
 *   [TOOL_CALL:{"name":"calculator","args":{"expression":"2+2"}}]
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



    fun register(tool: SwaraTool) {
        tools[tool.name] = tool
        Log.d(TAG, "Registered tool: ${tool.name}")
    }

    fun getTool(name: String): SwaraTool? = tools[name]

    fun allTools(): List<SwaraTool> = tools.values.toList()

    /** Full schema list for LLM function-calling context injection. */
    fun allSchemas(): List<Map<String, Any>> = tools.values.map { it.schema() }
}

/**
 * Parses the AI token stream for [TOOL_CALL:{...}] blocks and executes them.
 *
 * Phase 53 upgrade: all tool calls now flow through [ToolRiskEngine] before
 * execution. HIGH/CRITICAL risk tools suspend until the user confirms.
 *
 * Returns the same tokens with any TOOL_CALL blocks replaced by their results,
 * so the final conversation text reads naturally.
 */
class ToolDispatcher (
    private val registry: ToolRegistry,
    private val riskEngine: ToolRiskEngine,
    private val auditLogger: com.swara.ai.domain.audit.AuditLogger
) {
    companion object {
        private const val TAG = "ToolDispatcher"
        private val TOOL_CALL_REGEX = Regex("""\\[TOOL_CALL:(\{.*?})]""", RegexOption.DOT_MATCHES_ALL)
    }

    /**
     * Process an accumulated AI response string.
     * Finds all TOOL_CALL blocks, evaluates risk, executes if permitted,
     * and substitutes results inline.
     */
    suspend fun processResponse(response: String): String {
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
                Log.e(TAG, "Tool execution error: ${e.message}")
                result = result.replace(match.value, "Tool error: ${e.localizedMessage}")
            }
        }
        return result
    }

    /**
     * Directly execute a tool by name (used by Agent Framework).
     * All calls flow through [ToolRiskEngine] for authorization.
     */
    suspend fun execute(name: String, args: Map<String, String>): String {
        val tool = registry.getTool(name)
            ?: return "Unknown tool: $name".also { Log.w(TAG, "Tool not found: $name") }

        val description = "Execute tool '$name' with args: ${args.entries.take(3).joinToString { "${it.key}=${it.value.take(50)}" }}"

        return when (val decision = riskEngine.evaluate(tool, args, description)) {
            is ExecutionDecision.Allow -> {
                Log.d(TAG, "Executing tool: $name")
                try {
                    val result = tool.execute(args)
                    if (tool.riskLevel.requiresAuditLog) {
                        auditLogger.log(
                            action = description,
                            toolName = name,
                            riskLevel = tool.riskLevel,
                            confirmed = tool.riskLevel.requiresConfirmation,
                            outcome = com.swara.ai.domain.audit.AuditOutcome.SUCCESS
                        )
                    }
                    result
                } catch (e: Exception) {
                    auditLogger.log(
                        action = description,
                        toolName = name,
                        riskLevel = tool.riskLevel,
                        confirmed = false,
                        outcome = com.swara.ai.domain.audit.AuditOutcome.FAILURE,
                        failureReason = e.message
                    )
                    "Tool '$name' failed: ${e.localizedMessage}"
                }
            }
            is ExecutionDecision.Deny -> {
                Log.i(TAG, "Tool '$name' denied: ${decision.reason}")
                "Action cancelled: ${decision.reason}"
            }
        }
    }
}


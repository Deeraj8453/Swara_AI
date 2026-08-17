package com.swara.ai.domain.tools

import android.util.Log
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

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
@Singleton
class ToolRegistry @Inject constructor(
    private val clipboardTool: ClipboardTool,
    private val shareTool: ShareTool,
    private val appLauncherTool: AppLauncherTool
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
 * Returns the same tokens with any TOOL_CALL blocks replaced by their results,
 * so the final conversation text reads naturally.
 */
@Singleton
class ToolDispatcher @Inject constructor(
    private val registry: ToolRegistry
) {
    companion object {
        private const val TAG = "ToolDispatcher"
        private val TOOL_CALL_REGEX = Regex("""\[TOOL_CALL:(\{.*?})]""", RegexOption.DOT_MATCHES_ALL)
    }

    /**
     * Process an accumulated AI response string.
     * Finds all TOOL_CALL blocks, executes them, and substitutes results inline.
     */
    suspend fun processResponse(response: String): String {
        var result = response
        val matches = TOOL_CALL_REGEX.findAll(response).toList()
        if (matches.isEmpty()) return response

        for (match in matches) {
            try {
                val json = JSONObject(match.groupValues[1])
                val name = json.getString("name")
                val argsJson = json.optJSONObject("args") ?: JSONObject()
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
     */
    suspend fun execute(name: String, args: Map<String, String>): String {
        val tool = registry.getTool(name)
        return if (tool != null) {
            Log.d(TAG, "Executing tool: $name with $args")
            tool.execute(args)
        } else {
            "Unknown tool: $name"
        }
    }
}

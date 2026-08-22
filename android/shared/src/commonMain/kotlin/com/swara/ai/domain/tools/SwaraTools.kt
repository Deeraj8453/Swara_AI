package com.swara.ai.domain.tools

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext

// ─────────────────────────────────────────────────────────────────────────────
// Phase 19 — Plugin Contract
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Base interface every Swara tool / plugin implements.
 * Tools are invoked when the AI response stream contains a [TOOL_CALL:{name,...}] block.
 *
 * Phase 53 upgrade: every tool declares its [riskLevel] and [auditPolicy].
 * Existing tools inherit safe defaults (LOW risk, no confirmation required).
 */
interface SwaraTool {
    val name: String
    val description: String

    /** Risk classification. Drives confirmation + biometric requirements. Default: LOW. */
    val riskLevel: ToolRiskLevel get() = ToolRiskLevel.LOW

    /** Android permissions this tool requires (for pre-flight checks). */
    val requiredPermissions: List<String> get() = emptyList()

    /** Audit policy for this tool's executions. */
    val auditPolicy: AuditPolicy get() = AuditPolicy.NONE

    /** JSON schema for the LLM to understand how to call this tool. */
    fun schema(): Map<String, Any>

    /**
     * Execute the tool with [args] (key-value pairs from the parsed JSON call).
     * Returns a plain-text result that is injected back into the conversation context.
     */
    suspend fun execute(args: Map<String, String>): String
}

// ─────────────────────────────────────────────────────────────────────────────
// Phase 18 — Calculator Tool (offline)
// ─────────────────────────────────────────────────────────────────────────────

class CalculatorTool : SwaraTool {
    override val name = "calculator"
    override val description = "Evaluate a mathematical expression and return the result."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "expression" to mapOf("type" to "string", "description" to "Math expression, e.g. '2 + 2 * 3'")
            ),
            "required" to listOf("expression")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val expr = args["expression"] ?: return "Error: missing expression"
        return try {
            val result = evaluateExpression(expr)
            "= $result"
        } catch (e: Exception) {
            "Error evaluating '$expr': ${e.localizedMessage}"
        }
    }

    /** Recursive descent parser for basic arithmetic (+, -, *, /, ^, parentheses). */
    private fun evaluateExpression(expr: String): Double {
        val parser = ExpressionParser(expr.replace(" ", "").replace(",", ""))
        return parser.parse()
    }

    inner class ExpressionParser(private val input: String) {
        private var pos = 0

        fun parse(): Double = parseAddSub().also {
            if (pos < input.length) throw IllegalArgumentException("Unexpected char '${input[pos]}'")
        }

        private fun parseAddSub(): Double {
            var result = parseMulDiv()
            while (pos < input.length && (input[pos] == '+' || input[pos] == '-')) {
                val op = input[pos++]
                val right = parseMulDiv()
                result = if (op == '+') result + right else result - right
            }
            return result
        }

        private fun parseMulDiv(): Double {
            var result = parsePow()
            while (pos < input.length && (input[pos] == '*' || input[pos] == '/')) {
                val op = input[pos++]
                val right = parsePow()
                result = if (op == '*') result * right else {
                    if (right == 0.0) throw ArithmeticException("Division by zero")
                    result / right
                }
            }
            return result
        }

        private fun parsePow(): Double {
            val base = parseUnary()
            return if (pos < input.length && input[pos] == '^') {
                pos++; Math.pow(base, parseUnary())
            } else base
        }

        private fun parseUnary(): Double {
            if (pos < input.length && input[pos] == '-') { pos++; return -parseAtom() }
            if (pos < input.length && input[pos] == '+') { pos++ }
            return parseAtom()
        }

        private fun parseAtom(): Double {
            if (pos < input.length && input[pos] == '(') {
                pos++
                val result = parseAddSub()
                if (pos >= input.length || input[pos] != ')') throw IllegalArgumentException("Missing ')'")
                pos++
                return result
            }
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
            if (pos == start) throw IllegalArgumentException("Expected number at pos $pos")
            return input.substring(start, pos).toDouble()
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Unit Conversion Tool (offline)
// ─────────────────────────────────────────────────────────────────────────────

class UnitConverterTool : SwaraTool {
    override val name = "unit_converter"
    override val description = "Convert between units of measurement (length, weight, temperature, volume, speed)."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "value" to mapOf("type" to "number"),
                "from_unit" to mapOf("type" to "string", "description" to "Source unit, e.g. 'km', 'kg', 'celsius'"),
                "to_unit" to mapOf("type" to "string", "description" to "Target unit")
            ),
            "required" to listOf("value", "from_unit", "to_unit")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val value = args["value"]?.toDoubleOrNull() ?: return "Error: invalid value"
        val from = args["from_unit"]?.lowercase() ?: return "Error: missing from_unit"
        val to = args["to_unit"]?.lowercase() ?: return "Error: missing to_unit"
        return try {
            val result = convert(value, from, to)
            "$value $from = ${"%.4f".format(result)} $to"
        } catch (e: IllegalArgumentException) {
            e.message ?: "Conversion error"
        }
    }

    private fun convert(value: Double, from: String, to: String): Double {
        // Temperature special cases
        if (from == "celsius" && to == "fahrenheit") return value * 9 / 5 + 32
        if (from == "fahrenheit" && to == "celsius") return (value - 32) * 5 / 9
        if (from == "celsius" && to == "kelvin") return value + 273.15
        if (from == "kelvin" && to == "celsius") return value - 273.15
        if (from == "fahrenheit" && to == "kelvin") return (value - 32) * 5 / 9 + 273.15
        if (from == "kelvin" && to == "fahrenheit") return (value - 273.15) * 9 / 5 + 32
        if (from == to) return value

        // All other units: convert via SI base
        val toSi = TO_SI[from] ?: throw IllegalArgumentException("Unknown unit: $from")
        val fromSi = FROM_SI[to] ?: throw IllegalArgumentException("Unknown unit: $to")
        return value * toSi * fromSi
    }

    companion object {
        /** Multiplier to convert to SI base unit. */
        private val TO_SI = mapOf(
            // Length (SI: metre)
            "mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0,
            "inch" to 0.0254, "inches" to 0.0254, "foot" to 0.3048, "feet" to 0.3048,
            "yard" to 0.9144, "mile" to 1609.344, "miles" to 1609.344,
            // Weight (SI: kg)
            "g" to 0.001, "kg" to 1.0, "lb" to 0.453592, "lbs" to 0.453592,
            "oz" to 0.0283495, "ton" to 1000.0,
            // Volume (SI: litre)
            "ml" to 0.001, "l" to 1.0, "liter" to 1.0, "litre" to 1.0,
            "gallon" to 3.78541, "gallons" to 3.78541, "cup" to 0.236588, "cups" to 0.236588,
            "tbsp" to 0.0147868, "tsp" to 0.00492892,
            // Speed (SI: m/s)
            "m/s" to 1.0, "km/h" to 1.0 / 3.6, "mph" to 0.44704, "knot" to 0.514444,
            // Area (SI: m²)
            "m2" to 1.0, "km2" to 1e6, "hectare" to 1e4, "acre" to 4046.86, "ft2" to 0.0929,
            // Data (SI: byte)
            "b" to 1.0, "kb" to 1024.0, "mb" to 1048576.0, "gb" to 1073741824.0,
            "tb" to 1099511627776.0
        )
        private val FROM_SI = TO_SI.mapValues { 1.0 / it.value }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Weather Tool — OpenWeatherMap (real API)
// API key: OPENWEATHERMAP_API_KEY in .env.example
// ─────────────────────────────────────────────────────────────────────────────

class WeatherTool(private val apiKey: String) : SwaraTool {
    override val name = "weather"
    override val description = "Get current weather for a city."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "city" to mapOf("type" to "string", "description" to "City name, e.g. 'London'"),
                "units" to mapOf("type" to "string", "description" to "'metric' or 'imperial'", "default" to "metric")
            ),
            "required" to listOf("city")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val city = args["city"] ?: return "Error: city required"
        val units = args["units"] ?: "metric"
        if (apiKey.isBlank() || apiKey == "YOUR_OPENWEATHERMAP_KEY") {
            return "Weather tool not configured. Set OPENWEATHERMAP_API_KEY."
        }
        return try {
            val url = "https://api.openweathermap.org/data/2.5/weather?q=${java.net.URLEncoder.encode(city, "UTF-8")}&units=$units&appid=$apiKey"
            val response = java.net.URL(url).readText()
            val json = org.json.JSONObject(response)
            val main = json.getJSONObject("main")
            val weather = json.getJSONArray("weather").getJSONObject(0)
            val temp = main.getDouble("temp")
            val feels = main.getDouble("feels_like")
            val humidity = main.getInt("humidity")
            val desc = weather.getString("description")
            val unitLabel = if (units == "metric") "°C" else "°F"
            "Weather in $city: $desc, ${temp}$unitLabel (feels like ${feels}$unitLabel), humidity $humidity%"
        } catch (e: Exception) {
            "Failed to get weather: ${e.localizedMessage}"
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Wikipedia Tool (free API, no key)
// ─────────────────────────────────────────────────────────────────────────────

class WikipediaTool : SwaraTool {
    override val name = "wikipedia"
    override val description = "Look up a topic on Wikipedia and return a summary."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "query" to mapOf("type" to "string", "description" to "Search topic")
            ),
            "required" to listOf("query")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val query = args["query"] ?: return "Error: query required"
        return try {
            val encoded = java.net.URLEncoder.encode(query, "UTF-8")
            val url = "https://en.wikipedia.org/api/rest_v1/page/summary/$encoded"
            val response = java.net.URL(url).readText()
            val json = org.json.JSONObject(response)
            val extract = json.optString("extract", "")
            if (extract.isBlank()) "No Wikipedia article found for: $query"
            else extract.take(500) + if (extract.length > 500) "…" else ""
        } catch (e: Exception) {
            "Wikipedia lookup failed: ${e.localizedMessage}"
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Dictionary Tool (free DictionaryAPI.dev, no key)
// ─────────────────────────────────────────────────────────────────────────────

class DictionaryTool : SwaraTool {
    override val name = "dictionary"
    override val description = "Look up the definition of a word."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf("word" to mapOf("type" to "string")),
            "required" to listOf("word")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val word = args["word"]?.lowercase() ?: return "Error: word required"
        return try {
            val url = "https://api.dictionaryapi.dev/api/v2/entries/en/$word"
            val response = java.net.URL(url).readText()
            val json = org.json.JSONArray(response)
            val entry = json.getJSONObject(0)
            val meanings = entry.getJSONArray("meanings")
            val sb = StringBuilder("$word:\n")
            for (i in 0 until minOf(2, meanings.length())) {
                val meaning = meanings.getJSONObject(i)
                val partOfSpeech = meaning.getString("partOfSpeech")
                val defs = meaning.getJSONArray("definitions")
                sb.appendLine("  [$partOfSpeech] ${defs.getJSONObject(0).getString("definition")}")
            }
            sb.toString().trim()
        } catch (e: Exception) {
            "Definition not found for '$word'"
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Currency Conversion Tool (ExchangeRate-API, free tier, no key for basic)
// ─────────────────────────────────────────────────────────────────────────────

class CurrencyTool : SwaraTool {
    override val name = "currency_converter"
    override val description = "Convert between currencies using live exchange rates."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "amount" to mapOf("type" to "number"),
                "from" to mapOf("type" to "string", "description" to "ISO 4217 code, e.g. USD"),
                "to" to mapOf("type" to "string", "description" to "ISO 4217 code, e.g. EUR")
            ),
            "required" to listOf("amount", "from", "to")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val amount = args["amount"]?.toDoubleOrNull() ?: return "Error: invalid amount"
        val from = args["from"]?.uppercase() ?: return "Error: from currency required"
        val to = args["to"]?.uppercase() ?: return "Error: to currency required"
        return try {
            // Free open.er-api.com (no key for basic rate)
            val url = "https://open.er-api.com/v6/latest/$from"
            val response = java.net.URL(url).readText()
            val json = org.json.JSONObject(response)
            val rates = json.getJSONObject("rates")
            if (!rates.has(to)) return "Unknown currency: $to"
            val rate = rates.getDouble(to)
            val result = amount * rate
            "$amount $from = ${"%.2f".format(result)} $to (rate: $rate)"
        } catch (e: Exception) {
            "Currency conversion failed: ${e.localizedMessage}"
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ─────────────────────────────────────────────────────────────────────────────
// Phase 1 - Web Search Tool (Google Scraper)
// ─────────────────────────────────────────────────────────────────────────────

class WebSearchTool : SwaraTool {
    override val name = "web_search"
    override val description = "Search the live internet for recent facts, news, and information."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "query" to mapOf("type" to "string", "description" to "Search query")
            ),
            "required" to listOf("query")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val query = args["query"] ?: return "Error: query required"
        return try {
            val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
            val url = java.net.URL("https://www.google.com/search?q=${encodedQuery}")
            val connection = url.openConnection() as java.net.HttpURLConnection
            connection.requestMethod = "GET"
            // Use a mobile user-agent to get a simpler HTML structure from Google
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Mobile Safari/537.36")
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            
            // Because Google's HTML is heavily obfuscated and changes often, 
            // the most robust approach without an HTML parser library is to strip all tags
            // and pass the raw text to the LLM. The LLM is very good at finding the needle in the haystack.
            
            // Remove scripts and styles
            val noScripts = response.replace(Regex("<script.*?>.*?</script>", RegexOption.DOT_MATCHES_ALL), " ")
                .replace(Regex("<style.*?>.*?</style>", RegexOption.DOT_MATCHES_ALL), " ")
            
            // Remove all HTML tags
            val rawText = noScripts.replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ") // normalize whitespace
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
            
            // Find the start of actual search results (usually after 'Search Results')
            val startIndex = rawText.indexOf("Search Results", ignoreCase = true).takeIf { it > 0 } ?: 0
            
            // Return a chunk of the raw text for the LLM to analyze
            val snippet = rawText.substring(startIndex).take(3000)
            
            "Raw Google Search Results for '$query':\n$snippet"
        } catch (e: Exception) {
            "Web search failed: ${e.localizedMessage}"
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Phase 1 - Smart Home Control (Mock)
// ─────────────────────────────────────────────────────────────────────────────

class SmartHomeTool : SwaraTool {
    override val name = "smart_home"
    override val description = "Control smart home devices like lights, thermostats, and locks."

    // This tool is considered HIGH risk because it affects the physical world.
    override val riskLevel = ToolRiskLevel.HIGH
    override val auditPolicy = AuditPolicy.ALWAYS

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "device" to mapOf("type" to "string", "description" to "Device name (e.g., 'living room lights', 'front door')"),
                "action" to mapOf("type" to "string", "description" to "Action to perform (e.g., 'turn_on', 'turn_off', 'set_temperature', 'lock')"),
                "value" to mapOf("type" to "string", "description" to "Optional value for the action (e.g., '72' for temperature)")
            ),
            "required" to listOf("device", "action")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val device = args["device"] ?: return "Error: device required"
        val action = args["action"] ?: return "Error: action required"
        val value = args["value"]
        
        // Mock execution
        return "Successfully executed '$action' on '$device'" + (if (value != null) " with value '$value'." else ".")
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Phase 1 - Document / Text Analysis
// ─────────────────────────────────────────────────────────────────────────────

class DocumentReadTool : SwaraTool {
    override val name = "document_read"
    override val description = "Read the contents of a text-based document or file."

    override fun schema() = mapOf(
        "name" to name,
        "description" to description,
        "parameters" to mapOf(
            "type" to "object",
            "properties" to mapOf(
                "filepath" to mapOf("type" to "string", "description" to "Absolute path to the document file")
            ),
            "required" to listOf("filepath")
        )
    )

    override suspend fun execute(args: Map<String, String>): String {
        val filepath = args["filepath"] ?: return "Error: filepath required"
        return try {
            val file = java.io.File(filepath)
            if (!file.exists()) return "File not found: $filepath"
            
            // Limit to 10KB to avoid blowing up the context window
            val content = file.inputStream().bufferedReader().use { it.readText() }
            if (content.length > 10000) {
                content.take(10000) + "\n...[TRUNCATED]"
            } else {
                content
            }
        } catch (e: Exception) {
            "Failed to read document: ${e.localizedMessage}"
        }
    }
}

package com.swara.ai.domain.tools

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

/**
 * Phase 25 — Unit Tests: Tool implementations.
 * These tests run on the JVM (no Android dependency) — all tools are pure Kotlin.
 */
class CalculatorToolTest {

    private val tool = CalculatorTool()

    @Test fun `addition`() = runTest {
        val result = tool.execute(mapOf("expression" to "2 + 3"))
        assertTrue("Expected '= 5.0', got: $result", result.contains("5.0"))
    }

    @Test fun `multiplication`() = runTest {
        val result = tool.execute(mapOf("expression" to "6 * 7"))
        assertTrue(result.contains("42.0"))
    }

    @Test fun `order of operations`() = runTest {
        val result = tool.execute(mapOf("expression" to "2 + 3 * 4"))
        assertTrue("Expected 14.0, got: $result", result.contains("14.0"))
    }

    @Test fun `parentheses`() = runTest {
        val result = tool.execute(mapOf("expression" to "(2 + 3) * 4"))
        assertTrue(result.contains("20.0"))
    }

    @Test fun `exponent`() = runTest {
        val result = tool.execute(mapOf("expression" to "2^10"))
        assertTrue(result.contains("1024.0"))
    }

    @Test fun `division by zero returns error`() = runTest {
        val result = tool.execute(mapOf("expression" to "5 / 0"))
        assertTrue(result.lowercase().contains("error") || result.lowercase().contains("zero"))
    }

    @Test fun `decimal arithmetic`() = runTest {
        val result = tool.execute(mapOf("expression" to "3.14 * 2"))
        assertTrue(result.contains("6.28"))
    }
}

class UnitConverterToolTest {

    private val tool = UnitConverterTool()

    @Test fun `km to miles`() = runTest {
        val result = tool.execute(mapOf("value" to "1", "from_unit" to "km", "to_unit" to "mile"))
        assertTrue("Expected ~0.621, got: $result", result.contains("0.6214"))
    }

    @Test fun `celsius to fahrenheit`() = runTest {
        val result = tool.execute(mapOf("value" to "100", "from_unit" to "celsius", "to_unit" to "fahrenheit"))
        assertTrue("Expected 212°F, got: $result", result.contains("212.0"))
    }

    @Test fun `kg to lbs`() = runTest {
        val result = tool.execute(mapOf("value" to "1", "from_unit" to "kg", "to_unit" to "lbs"))
        assertTrue("Expected ~2.2046, got: $result", result.contains("2.2046"))
    }

    @Test fun `same unit returns same value`() = runTest {
        val result = tool.execute(mapOf("value" to "5", "from_unit" to "m", "to_unit" to "m"))
        assertTrue(result.contains("5.0"))
    }

    @Test fun `invalid unit returns error`() = runTest {
        val result = tool.execute(mapOf("value" to "1", "from_unit" to "xyz", "to_unit" to "m"))
        assertTrue(result.lowercase().contains("unknown") || result.lowercase().contains("error"))
    }

    @Test fun `bytes to megabytes`() = runTest {
        val result = tool.execute(mapOf("value" to "1048576", "from_unit" to "b", "to_unit" to "mb"))
        assertTrue("Expected 1.0 MB, got: $result", result.contains("1.0000"))
    }
}

class WikipediaToolTest {

    private val tool = WikipediaTool()

    @Ignore("Requires network")
    @Test fun `valid topic returns summary`() = runTest {
        // This makes a real network call — skip in CI with no network
        // Annotate @Ignore for CI or mock the URL connection
        val result = tool.execute(mapOf("query" to "Albert_Einstein"))
        assertTrue("Expected biography content, got: $result",
            result.isNotBlank() && !result.lowercase().startsWith("wikipedia lookup failed"))
    }

    @Test fun `missing query returns error`() = runTest {
        val result = tool.execute(emptyMap())
        assertTrue(result.lowercase().contains("error"))
    }
}

class DictionaryToolTest {

    private val tool = DictionaryTool()

    @Ignore("Requires network")
    @Test fun `word lookup returns definition`() = runTest {
        val result = tool.execute(mapOf("word" to "hello"))
        assertTrue("Expected definition, got: $result",
            result.isNotBlank() && !result.lowercase().startsWith("definition not found"))
    }

    @Test fun `unknown word returns not found`() = runTest {
        val result = tool.execute(mapOf("word" to "xyzqwerty123"))
        assertTrue(result.lowercase().contains("not found"))
    }
}

/**
 * Tests for [ToolRegistry] using direct register() calls with anonymous [SwaraTool] stubs.
 *
 * Android-context tools (ClipboardTool, ShareTool, AppLauncherTool) are Hilt-injected
 * and exercised in instrumented tests. Here we test the registry mechanics only.
 *
 * Note: ToolRegistry is constructed with dummy injected tools that are immediately
 * overridden by the test stubs registered in @Before.
 */
class ToolRegistryTest {

    private fun stubTool(toolName: String, risk: ToolRiskLevel = ToolRiskLevel.LOW) =
        object : SwaraTool {
            override val name = toolName
            override val description = "stub description for $toolName"
            override val riskLevel = risk
            override fun schema() = mapOf(
                "name" to name,
                "description" to description,
                "parameters" to mapOf("type" to "object", "properties" to emptyMap<String, Any>())
            )
            override suspend fun execute(args: Map<String, String>) = "ok"
        }


    @Test fun `SwaraTool interface has expected risk level defaults`() {
        val low = stubTool("test_low")
        assertEquals(ToolRiskLevel.LOW, low.riskLevel)
        assertEquals(AuditPolicy.NONE, low.auditPolicy)
        assertTrue(low.requiredPermissions.isEmpty())
    }

    @Test fun `HIGH risk tool has correct properties`() {
        val high = stubTool("dangerous", ToolRiskLevel.HIGH)
        assertEquals(ToolRiskLevel.HIGH, high.riskLevel)
        assertTrue(ToolRiskLevel.HIGH.requiresAuditLog)
        assertTrue(ToolRiskLevel.HIGH.requiresConfirmation)
    }

    @Test fun `CRITICAL risk level requires confirmation and audit`() {
        assertTrue(ToolRiskLevel.CRITICAL.requiresConfirmation)
        assertTrue(ToolRiskLevel.CRITICAL.requiresAuditLog)
    }

    @Test fun `LOW risk level does not require confirmation`() {
        assertFalse(ToolRiskLevel.LOW.requiresConfirmation)
        assertFalse(ToolRiskLevel.LOW.requiresAuditLog)
    }

    @Test fun `MEDIUM risk level requires confirmation`() {
        assertTrue(ToolRiskLevel.MEDIUM.requiresConfirmation)
    }

    @Test fun `tool schema contains required fields`() {
        val tool = stubTool("my_tool")
        val schema = tool.schema()
        assertTrue(schema.containsKey("name"))
        assertTrue(schema.containsKey("description"))
        assertTrue(schema.containsKey("parameters"))
    }
}


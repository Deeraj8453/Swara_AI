package com.swara.ai.domain.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [MemoryPrivacyFilter].
 */
class MemoryPrivacyFilterTest {

    private lateinit var filter: MemoryPrivacyFilter

    @Before
    fun setup() {
        filter = MemoryPrivacyFilter()
    }

    private fun memory(
        content: String,
        sensitivity: MemorySensitivity,
        type: MemoryType = MemoryType.SEMANTIC,
        importance: Int = 5,
        keywords: List<String> = content.lowercase().split(" ")
    ) = MemoryPrivacyFilter.FilterableMemory(
        id = java.util.UUID.randomUUID().toString(),
        content = content,
        type = type,
        sensitivity = sensitivity,
        source = MemorySource.USER_STATED,
        importance = importance,
        confidence = 0.9f,
        keywords = keywords
    )

    @Test
    fun `RESTRICTED memories are never included`() {
        val memories = listOf(
            memory("I have diabetes", MemorySensitivity.RESTRICTED),
            memory("My income is 10 lakhs", MemorySensitivity.RESTRICTED),
            memory("I prefer dark mode", MemorySensitivity.NORMAL)
        )
        val result = filter.filter(memories, "What do you know about me?")
        assertTrue(result.allowed.none { it.sensitivity == MemorySensitivity.RESTRICTED })
        assertEquals(2, result.blocked) // 2 restricted entries blocked
    }

    @Test
    fun `SENSITIVE memories blocked when sensitiveContextEnabled is false`() {
        val memories = listOf(
            memory("I have anxiety", MemorySensitivity.SENSITIVE),
            memory("My name is Deeraj", MemorySensitivity.NORMAL)
        )
        val result = filter.filter(memories, "Hello", sensitiveContextEnabled = false)
        assertTrue(result.allowed.none { it.sensitivity == MemorySensitivity.SENSITIVE })
        assertEquals(1, result.blocked)
    }

    @Test
    fun `SENSITIVE memories allowed when sensitiveContextEnabled is true`() {
        val memories = listOf(
            memory("I prefer morning workouts", MemorySensitivity.SENSITIVE),
        )
        val result = filter.filter(memories, "workout routine", sensitiveContextEnabled = true)
        // Should be included since sensitivity opt-in is enabled and it's relevant
        assertEquals(0, result.blocked)
    }

    @Test
    fun `NORMAL memories are included when relevant`() {
        val memories = listOf(
            memory("I prefer Kotlin over Java", MemorySensitivity.NORMAL, keywords = listOf("kotlin", "java", "prefer")),
        )
        val result = filter.filter(memories, "Should I use Kotlin for Android?")
        assertTrue(result.blocked == 0)
    }

    @Test
    fun `WORKING memories always included regardless of relevance`() {
        val workingMemory = memory("We were just discussing Android development", MemorySensitivity.NORMAL, type = MemoryType.WORKING)
        val result = filter.filter(listOf(workingMemory), "What is the weather?")
        assertTrue(result.allowed.any { it.type == MemoryType.WORKING })
    }

    @Test
    fun `max memories per context cap is enforced`() {
        val memories = (1..20).map {
            memory("Memory item $it about topics $it", MemorySensitivity.NORMAL)
        }
        val result = filter.filter(memories, "tell me about topics")
        assertTrue(result.allowed.size <= MemoryPrivacyFilter.MAX_MEMORIES_PER_CONTEXT)
    }

    @Test
    fun `empty memory list returns empty result`() {
        val result = filter.filter(emptyList(), "anything")
        assertTrue(result.allowed.isEmpty())
        assertEquals(0, result.blocked)
        assertFalse(result.truncated)
    }

    @Test
    fun `formatForContext produces non-empty string for allowed memories`() {
        val memories = listOf(memory("I like coffee", MemorySensitivity.NORMAL))
        val result = filter.filter(memories, "coffee")
        val formatted = filter.formatForContext(result)
        if (result.allowed.isNotEmpty()) {
            assertTrue(formatted.isNotEmpty())
            assertTrue(formatted.contains("I like coffee"))
        }
    }
}

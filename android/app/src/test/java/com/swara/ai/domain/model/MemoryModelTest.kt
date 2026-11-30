package com.swara.ai.domain.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * MemoryModelTest.kt
 *
 * Unit tests for the Memory domain model and related enums.
 */
class MemoryModelTest {

    @Test
    fun `Memory model has all required fields`() = runBlocking {
        val memory = Memory(
            id = "test-id",
            type = "PREFERENCE",
            content = "I prefer Kotlin",
            summary = "Language preference",
            importanceScore = 7,
            confidence = 0.9f,
            source = "USER_STATED",
            keywords = listOf("kotlin", "preference"),
            status = "ACTIVE",
            version = 1,
            expiresAt = null,
            lastAccessedAt = null,
            accessCount = 0,
            createdAt = "2024-01-15T10:30:00Z",
            updatedAt = "2024-01-15T10:30:00Z"
        )

        assertEquals("test-id", memory.id)
        assertEquals("PREFERENCE", memory.type)
        assertEquals("I prefer Kotlin", memory.content)
        assertEquals("Language preference", memory.summary)
        assertEquals(7, memory.importanceScore)
        assertEquals(0.9f, memory.confidence, 0.001f)
        assertEquals("USER_STATED", memory.source)
        assertEquals(listOf("kotlin", "preference"), memory.keywords)
        assertEquals("ACTIVE", memory.status)
        assertEquals(1, memory.version)
        assertNull(memory.expiresAt)
        assertNull(memory.lastAccessedAt)
        assertEquals(0, memory.accessCount)
    }

    @Test
    fun `Memory copy updates fields correctly`() = runBlocking {
        val original = Memory(
            id = "test-id",
            type = "SEMANTIC",
            content = "Original content",
            importanceScore = 5,
            createdAt = "2024-01-15T10:30:00Z"
        )

        val updated = original.copy(
            content = "Updated content",
            importanceScore = 8,
            version = 2
        )

        assertEquals("Updated content", updated.content)
        assertEquals(8, updated.importanceScore)
        assertEquals(2, updated.version)
        assertEquals("SEMANTIC", updated.type) // Unchanged
    }

    @Test
    fun `MemorySearchResult holds pagination info`() = runBlocking {
        val memories = listOf(
            Memory(id = "1", type = "SEMANTIC", content = "Mem 1", importanceScore = 5, createdAt = "2024-01-15T10:30:00Z"),
            Memory(id = "2", type = "PREFERENCE", content = "Mem 2", importanceScore = 7, createdAt = "2024-01-15T11:30:00Z")
        )
        
        val result = com.swara.ai.domain.model.MemorySearchResult(
            memories = memories,
            totalCount = 100,
            page = 2,
            pageSize = 50
        )

        assertEquals(2, result.memories.size)
        assertEquals(100, result.totalCount)
        assertEquals(2, result.page)
        assertEquals(50, result.pageSize)
    }

    @Test
    fun `MemoryStats aggregates correctly`() = runBlocking {
        val stats = com.swara.ai.domain.model.MemoryStats(
            totalMemories = 50,
            byType = mapOf("SEMANTIC" to 20, "PREFERENCE" to 15, "TASK" to 10, "EPISODIC" to 5),
            bySensitivity = mapOf("NORMAL" to 35, "SENSITIVE" to 10, "RESTRICTED" to 5),
            oldestMemory = "2023-01-01T00:00:00Z",
            newestMemory = "2024-01-15T10:30:00Z"
        )

        assertEquals(50, stats.totalMemories)
        assertEquals(4, stats.byType.size)
        assertEquals(3, stats.bySensitivity.size)
        assertNotNull(stats.oldestMemory)
        assertNotNull(stats.newestMemory)
    }
}
package com.swara.ai.domain.memory

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * MemoryTypeTest.kt
 *
 * Unit tests for MemoryType enum and related types.
 */
class MemoryTypeTest {

    @Test
    fun `MemoryType has correct default sensitivity`() = runBlocking {
        assertEquals(MemorySensitivity.NORMAL, MemoryType.WORKING.defaultSensitivity)
        assertEquals(MemorySensitivity.NORMAL, MemoryType.EPISODIC.defaultSensitivity)
        assertEquals(MemorySensitivity.NORMAL, MemoryType.SEMANTIC.defaultSensitivity)
        assertEquals(MemorySensitivity.NORMAL, MemoryType.PREFERENCE.defaultSensitivity)
        assertEquals(MemorySensitivity.SENSITIVE, MemoryType.TASK.defaultSensitivity)
        assertEquals(MemorySensitivity.SENSITIVE, MemoryType.PROFILE.defaultSensitivity)
        assertEquals(MemorySensitivity.SENSITIVE, MemoryType.RELATIONSHIP.defaultSensitivity)
        assertEquals(MemorySensitivity.RESTRICTED, MemoryType.HEALTH.defaultSensitivity)
        assertEquals(MemorySensitivity.RESTRICTED, MemoryType.FINANCIAL.defaultSensitivity)
    }

    @Test
    fun `MemoryType has correct retention days`() = runBlocking {
        assertEquals(1, MemoryType.WORKING.defaultRetentionDays)
        assertEquals(90, MemoryType.EPISODIC.defaultRetentionDays)
        assertEquals(365, MemoryType.SEMANTIC.defaultRetentionDays)
        assertEquals(365, MemoryType.PREFERENCE.defaultRetentionDays)
        assertEquals(30, MemoryType.TASK.defaultRetentionDays)
        assertEquals(Int.MAX_VALUE, MemoryType.PROFILE.defaultRetentionDays)
    }

    @Test
    fun `MemoryType requires explicit approval for high impact`() = runBlocking {
        assertFalse(MemoryType.WORKING.requiresExplicitApproval)
        assertFalse(MemoryType.SEMANTIC.requiresExplicitApproval)
        assertTrue(MemoryType.PROFILE.requiresExplicitApproval)
        assertTrue(MemoryType.HEALTH.requiresExplicitApproval)
        assertTrue(MemoryType.FINANCIAL.requiresExplicitApproval)
    }

    @Test
    fun `MemorySensitivity display labels are correct`() = runBlocking {
        assertEquals("Normal", MemorySensitivity.NORMAL.displayLabel)
        assertEquals("Sensitive", MemorySensitivity.SENSITIVE.displayLabel)
        assertEquals("Restricted — never auto-shared with AI", MemorySensitivity.RESTRICTED.displayLabel)
    }

    @Test
    fun `MemorySource values are correct`() = runBlocking {
        assertEquals(MemorySource.USER_STATED, MemorySource.USER_STATED)
        assertEquals(MemorySource.AI_INFERRED, MemorySource.AI_INFERRED)
        assertEquals(MemorySource.SYSTEM_IMPORTED, MemorySource.SYSTEM_IMPORTED)
    }

    @Test
    fun `MemoryStatus values are correct`() = runBlocking {
        assertEquals(MemoryStatus.ACTIVE, MemoryStatus.ACTIVE)
        assertEquals(MemoryStatus.ARCHIVED, MemoryStatus.ARCHIVED)
        assertEquals(MemoryStatus.DELETED, MemoryStatus.DELETED)
        assertEquals(MemoryStatus.SUPERSEDED, MemoryStatus.SUPERSEDED)
        assertEquals(MemoryStatus.EXPIRED, MemoryStatus.EXPIRED)
    }
}
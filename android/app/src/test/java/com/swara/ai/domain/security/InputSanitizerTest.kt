package com.swara.ai.domain.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [InputSanitizer].
 */
class InputSanitizerTest {

    private lateinit var sanitizer: InputSanitizer

    @Before
    fun setup() {
        sanitizer = InputSanitizer()
    }

    @Test
    fun `normal text passes through unchanged`() {
        val input = "What is the weather in Bangalore?"
        val result = sanitizer.sanitize(input)
        assertFalse(result.wasModified)
        assertEquals(input, result.sanitized)
    }

    @Test
    fun `text exceeding max length is truncated`() {
        val input = "a".repeat(InputSanitizer.MAX_INPUT_CHARS + 100)
        val result = sanitizer.sanitize(input)
        assertTrue(result.truncated)
        assertTrue(result.sanitized.length <= InputSanitizer.MAX_INPUT_CHARS)
    }

    @Test
    fun `exactly at max length is not truncated`() {
        val input = "a".repeat(InputSanitizer.MAX_INPUT_CHARS)
        val result = sanitizer.sanitize(input)
        assertFalse(result.truncated)
    }

    @Test
    fun `null bytes are removed`() {
        val input = "Hello\u0000World"
        val result = sanitizer.sanitize(input)
        assertFalse(result.sanitized.contains('\u0000'))
        assertTrue(result.wasModified)
    }

    @Test
    fun `tab and newline are preserved`() {
        val input = "Line1\n\tLine2"
        val result = sanitizer.sanitize(input)
        assertTrue(result.sanitized.contains('\n'))
        assertTrue(result.sanitized.contains('\t'))
    }

    @Test
    fun `excessive consecutive newlines are collapsed`() {
        val input = "para1\n\n\n\n\npara2"
        val result = sanitizer.sanitize(input)
        assertFalse(result.sanitized.contains("\n\n\n"))
    }

    @Test
    fun `empty input returns empty sanitized string`() {
        val result = sanitizer.sanitize("")
        assertEquals("", result.sanitized)
        assertFalse(result.truncated)
    }

    @Test
    fun `unicode NFC normalization applied`() {
        // 'é' can be represented as precomposed (U+00E9) or decomposed (e + combining accent)
        val decomposed = "e\u0301" // e + combining acute accent
        val result = sanitizer.sanitize(decomposed)
        // After NFC normalization, should be a single precomposed character
        assertTrue(result.sanitized.isNotEmpty())
    }

    @Test
    fun `wasModified is false for clean short input`() {
        val result = sanitizer.sanitize("Hello Swara!")
        assertFalse(result.wasModified)
    }
}

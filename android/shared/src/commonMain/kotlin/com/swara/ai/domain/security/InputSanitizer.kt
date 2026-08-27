package com.swara.ai.domain.security


/**
 * InputSanitizer.kt
 */
class InputSanitizer () {

    companion object {
        /** Hard cap on user input length. Anything beyond is truncated. */
        const val MAX_INPUT_CHARS = 4096

        /** Unicode categories that should never appear in user chat input. */
        private val BLOCKED_CATEGORIES = setOf(
            CharCategory.CONTROL,          // \x00-\x1f, \x7f-\x9f
            CharCategory.FORMAT,           // Zero-width joiners, RTL marks, etc.
            CharCategory.PRIVATE_USE,
            CharCategory.SURROGATE
        )
    }

    data class SanitizationResult(
        val sanitized: String,
        val wasModified: Boolean,
        val truncated: Boolean,
        val removedCategories: Set<String>
    )

    /**
     * Sanitizes [raw] input and returns a [SanitizationResult].
     *
     * Always safe to call — never throws.
     */
    fun sanitize(raw: String): SanitizationResult {
        var text = raw
        val removedCategories = mutableSetOf<String>()

        // 1. Normalize Unicode to NFC — prevents homoglyph attacks where
        //    visually identical characters have different code points.
        text = text.normalizeNfc()

        // 2. Strip null bytes and other dangerous control characters.
        val filtered = StringBuilder(text.length)
        for (ch in text) {
            val type = ch.category
            if (BLOCKED_CATEGORIES.contains(type)) {
                if (ch == '\t' || ch == '\n' || ch == '\r') {
                    // Safe whitespace, allow it
                } else {
                    removedCategories.add(type.name)
                    continue
                }
            }
            // Also strip ASCII control chars (< 0x20) except tab, newline, carriage return
            if (ch.code < 0x20 && ch != '\t' && ch != '\n' && ch != '\r') {
                removedCategories.add("ASCII_CONTROL")
                continue
            }
            filtered.append(ch)
        }
        text = filtered.toString()

        // 3. Collapse excessive whitespace runs (more than 3 consecutive newlines → 2)
        text = text.replace(Regex("\n{3,}"), "\n\n")
        text = text.replace(Regex("[ \t]{2,}"), " ")

        // 4. Truncate to max length
        val truncated = text.length > MAX_INPUT_CHARS
        if (truncated) {
            text = text.take(MAX_INPUT_CHARS)
        }

        val wasModified = text != raw || truncated

        return SanitizationResult(
            sanitized = text.trim(),
            wasModified = wasModified,
            truncated = truncated,
            removedCategories = removedCategories
        )
    }
}

/** Expect actual for Unicode NFC normalization */
expect fun String.normalizeNfc(): String

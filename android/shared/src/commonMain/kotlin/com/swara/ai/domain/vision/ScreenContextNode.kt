package com.swara.ai.domain.vision

/**
 * Phase 54 — Screen Understanding.
 *
 * Represents a single UI element on the screen (e.g. a button, text field).
 * Extracted via AccessibilityService.
 */
data class ScreenContextNode(
    val id: String?,
    val text: String?,
    val contentDescription: String?,
    val className: String?,
    val isClickable: Boolean,
    val isFocused: Boolean,
    val boundsInScreen: String, // format: "[left,top][right,bottom]"
    val children: List<ScreenContextNode> = emptyList()
) {
    /**
     * Serializes this node and its children into a compact textual representation
     * suitable for injection into an LLM prompt.
     */
    fun toLlmRepresentation(depth: Int = 0): String {
        val indent = "  ".repeat(depth)
        val sb = StringBuilder()
        
        val content = text?.takeIf { it.isNotBlank() } ?: contentDescription?.takeIf { it.isNotBlank() }
        
        if (content != null || isClickable) {
            sb.append(indent)
            sb.append("<Node")
            if (className != null) {
                val simpleName = className.substringAfterLast('.')
                sb.append(" type=\"$simpleName\"")
            }
            if (isClickable) sb.append(" clickable=\"true\"")
            if (isFocused) sb.append(" focused=\"true\"")
            sb.append(">")
            
            if (content != null) {
                sb.append(content)
            }
            sb.append("</Node>\n")
        }

        children.forEach {
            val childRep = it.toLlmRepresentation(depth + 1)
            if (childRep.isNotBlank()) {
                sb.append(childRep)
            }
        }
        
        return sb.toString()
    }
}

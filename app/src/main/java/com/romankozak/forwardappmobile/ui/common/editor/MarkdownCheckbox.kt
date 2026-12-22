package com.romankozak.forwardappmobile.ui.common.editor

internal data class MarkdownCheckbox(
    val indent: String,
    val checked: Boolean,
    val content: String,
) {
    companion object {
        private val pattern = Regex("""^(\s*)-\s+\[([xX\s])\](?:\s(.*))?$""")

        fun parse(line: String): MarkdownCheckbox? {
            val match = pattern.matchEntire(line) ?: return null
            val (indent, state, content) = match.destructured
            return MarkdownCheckbox(indent, state.equals("x", ignoreCase = true), content)
        }
    }
}

package com.example.utils

object TokenEstimator {
    private const val CHARS_PER_TOKEN = 4
    const val DEFAULT_FILE_TOKEN_BUDGET = 6000
    const val LARGE_FILE_LINE_THRESHOLD = 500
    const val HEAD_TAIL_LINES = 50

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        return (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
    }

    fun truncateToTokens(text: String, maxTokens: Int): String {
        if (maxTokens <= 0) return ""
        val maxChars = maxTokens * CHARS_PER_TOKEN
        if (text.length <= maxChars) return text
        val suffix = "\n... [truncated to fit context budget]"
        val keep = (maxChars - suffix.length).coerceAtLeast(0)
        return text.take(keep) + suffix
    }

    fun summarizeLargeFile(path: String, content: String): String {
        val lines = content.lines()
        if (lines.size <= LARGE_FILE_LINE_THRESHOLD) return content

        val head = lines.take(HEAD_TAIL_LINES).joinToString("\n")
        val tail = lines.takeLast(HEAD_TAIL_LINES).joinToString("\n")
        val signatures = lines.mapIndexedNotNull { index, raw ->
            val trimmed = raw.trim()
            val isSignature = when {
                path.endsWith(".py") -> trimmed.startsWith("class ") || trimmed.startsWith("def ") || trimmed.startsWith("async def ")
                path.endsWith(".dart") -> trimmed.startsWith("class ") || trimmed.startsWith("mixin ") || trimmed.startsWith("enum ") || trimmed.startsWith("abstract class ")
                path.endsWith(".kt") || path.endsWith(".kts") -> trimmed.startsWith("class ") || trimmed.startsWith("interface ") || trimmed.startsWith("fun ") || trimmed.startsWith("object ")
                else -> false
            }
            if (isSignature) "L${index + 1}: ${trimmed.take(90)}" else null
        }.take(40)

        return buildString {
            appendLine("[Large file summary: ${lines.size} lines total. Call read_file on \"$path\" for full contents.]")
            if (signatures.isNotEmpty()) {
                appendLine("Key symbols:")
                signatures.forEach { appendLine("  - $it") }
            }
            appendLine("--- First $HEAD_TAIL_LINES lines ---")
            appendLine(head)
            appendLine("--- ... (${lines.size - HEAD_TAIL_LINES * 2} lines omitted) ... ---")
            appendLine("--- Last $HEAD_TAIL_LINES lines ---")
            append(tail)
        }
    }
}

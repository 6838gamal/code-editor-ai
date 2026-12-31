package com.example.utils

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.SyntaxAnnotation
import com.example.ui.theme.SyntaxComment
import com.example.ui.theme.SyntaxFunction
import com.example.ui.theme.SyntaxKeyword
import com.example.ui.theme.SyntaxNumber
import com.example.ui.theme.SyntaxString
import com.example.ui.theme.SyntaxType

object SyntaxHighlighter {
    private val pythonKeywords = setOf(
        "def", "class", "import", "from", "return", "if", "elif", "else", "for", "while",
        "in", "not", "and", "or", "is", "None", "True", "False", "try", "except", "finally",
        "with", "as", "async", "await", "yield", "lambda", "pass", "break", "continue",
        "raise", "global", "nonlocal", "assert", "del", "match", "case"
    )

    private val dartKeywords = setOf(
        "import", "export", "library", "part", "class", "abstract", "extends", "implements",
        "with", "mixin", "enum", "typedef", "void", "var", "final", "const", "late", "dynamic",
        "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue",
        "return", "try", "catch", "finally", "throw", "rethrow", "async", "await", "yield",
        "new", "this", "super", "null", "true", "false", "required", "static", "get", "set",
        "factory", "override", "show", "hide"
    )

    private val kotlinKeywords = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "const",
        "data", "sealed", "enum", "open", "abstract", "override", "private", "protected",
        "public", "internal", "suspend", "inline", "reified", "if", "else", "when", "for",
        "while", "do", "return", "break", "continue", "try", "catch", "finally", "throw",
        "null", "true", "false", "this", "super", "is", "as", "in", "by", "companion"
    )

    private val generalKeywords = setOf(
        "function", "const", "let", "var", "return", "if", "else", "for", "while", "class",
        "import", "export", "from", "async", "await", "true", "false", "null", "new", "try",
        "catch", "finally", "echo", "fi", "then", "done", "esac"
    )

    private val tokenPattern = Regex(
        """(//[^\n]*|#[^\n]*|/\*[\s\S]*?\*/|\"\"\"[\s\S]*?\"\"\"|'''[\s\S]*?'''|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|@[A-Za-z_][A-Za-z0-9_]*|\b\d+(?:\.\d+)?\b|\b[A-Za-z_][A-Za-z0-9_]*\b(?=\s*\()|\b[A-Z][A-Za-z0-9_]*\b|\b[A-Za-z_][A-Za-z0-9_]*\b)"""
    )

    fun detectLanguageFromPath(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "py", "pyw" -> "python"
        "dart" -> "dart"
        "kt", "kts" -> "kotlin"
        "java" -> "java"
        "json" -> "json"
        "yaml", "yml" -> "yaml"
        "xml", "html", "svg" -> "xml"
        "md", "markdown" -> "markdown"
        "sh", "bash", "zsh" -> "bash"
        "js", "mjs" -> "javascript"
        "ts", "tsx" -> "typescript"
        "toml", "ini", "gradle" -> "toml"
        "sql" -> "sql"
        else -> "text"
    }

    fun highlight(code: String, language: String): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val lang = language.lowercase()
        val keywords = when (lang) {
            "python", "py" -> pythonKeywords
            "dart", "flutter" -> dartKeywords
            "kotlin", "kt", "kts", "java" -> kotlinKeywords
            "json", "yaml", "yml", "text", "txt", "markdown", "md" -> emptySet()
            else -> generalKeywords
        }

        val supportsHashComment = lang in setOf("python", "py", "bash", "sh", "yaml", "yml", "toml", "ini")
        val supportsSlashComment = lang in setOf("dart", "flutter", "kotlin", "kt", "kts", "java", "javascript", "js", "typescript", "ts", "c", "cpp")

        return buildAnnotatedString {
            append(code)
            addStyle(SpanStyle(color = InkPrimary), 0, code.length)

            tokenPattern.findAll(code).forEach { match ->
                val token = match.value
                val start = match.range.first
                val end = match.range.last + 1

                val style = when {
                    token.startsWith("//") && supportsSlashComment ->
                        SpanStyle(color = SyntaxComment)
                    token.startsWith("/*") && supportsSlashComment ->
                        SpanStyle(color = SyntaxComment)
                    token.startsWith("#") && supportsHashComment ->
                        SpanStyle(color = SyntaxComment)
                    token.startsWith("\"") || token.startsWith("'") ->
                        SpanStyle(color = SyntaxString)
                    token.startsWith("@") ->
                        SpanStyle(color = SyntaxAnnotation)
                    token.first().isDigit() ->
                        SpanStyle(color = SyntaxNumber)
                    token in keywords ->
                        SpanStyle(color = SyntaxKeyword, fontWeight = FontWeight.SemiBold)
                    token.first().isUpperCase() ->
                        SpanStyle(color = SyntaxType)
                    end < code.length && code[end] == '(' && token !in keywords ->
                        SpanStyle(color = SyntaxFunction)
                    else -> null
                }

                if (style != null) {
                    addStyle(style, start, end)
                }
            }
        }
    }
}

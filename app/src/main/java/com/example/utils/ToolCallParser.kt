package com.example.utils

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class ToolActionType(val wireName: String) {
    READ_FILE("read_file"),
    WRITE_FILE("write_file"),
    CREATE_FILE("create_file"),
    DELETE_FILE("delete_file"),
    RENAME_FILE("rename_file"),
    LIST_FILES("list_files"),
    SEARCH_FILES("search_files");

    val isMutating: Boolean
        get() = this in setOf(WRITE_FILE, CREATE_FILE, DELETE_FILE, RENAME_FILE)

    companion object {
        fun fromWire(value: String): ToolActionType? =
            entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
    }
}

@Serializable
data class RawToolCallPayload(
    val action: String = "",
    val path: String = "",
    val content: String? = null,
    val newPath: String? = null,
    val new_path: String? = null,
    val query: String? = null
)

data class ParsedToolCall(
    val action: ToolActionType,
    val path: String,
    val content: String? = null,
    val newPath: String? = null,
    val query: String? = null,
    val rawJson: String
)

object ToolCallParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        allowTrailingComma = true
    }

    private val toolBlockRegex = Regex(
        pattern = "```tool_call\\s*\\n([\\s\\S]*?)```",
        option = RegexOption.IGNORE_CASE
    )

    fun parse(markdown: String): List<ParsedToolCall> {
        if (!markdown.contains("tool_call", ignoreCase = true)) return emptyList()
        return toolBlockRegex.findAll(markdown).mapNotNull { match ->
            val raw = match.groupValues[1].trim()
            parseSingle(raw)
        }.toList()
    }

    private fun parseSingle(rawJson: String): ParsedToolCall? {
        val cleaned = rawJson.trim()
        val payload = runCatching {
            json.decodeFromString<RawToolCallPayload>(cleaned)
        }.getOrNull() ?: return null

        val action = ToolActionType.fromWire(payload.action) ?: return null
        val targetPath = payload.path.trim().trimStart('/')
        val resolvedNewPath = (payload.newPath ?: payload.new_path)?.trim()?.trimStart('/')

        return ParsedToolCall(
            action = action,
            path = targetPath,
            content = payload.content,
            newPath = resolvedNewPath,
            query = payload.query,
            rawJson = cleaned
        )
    }

    fun stripToolBlocks(markdown: String): String =
        toolBlockRegex.replace(markdown, "").trim()
}

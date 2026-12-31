package com.example.domain.model

import com.example.utils.ToolActionType

enum class MessageRole(val wireName: String) {
    USER("user"),
    ASSISTANT("assistant"),
    SYSTEM("system");

    companion object {
        fun fromWire(value: String): MessageRole =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: USER
    }
}

enum class EditStatus(val wireName: String) {
    PENDING("pending"),
    ACCEPTED("accepted"),
    REJECTED("rejected"),
    FAILED("failed");

    companion object {
        fun fromWire(value: String): EditStatus =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: PENDING
    }
}

data class FileNode(
    val name: String,
    val relativePath: String,
    val uriString: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val extension: String,
    val children: List<FileNode> = emptyList()
)

data class AttachedFile(
    val name: String,
    val relativePath: String,
    val uriString: String,
    val estimatedTokens: Int = 0
)

data class ChatMessage(
    val id: Long = 0L,
    val conversationId: Long,
    val role: MessageRole,
    val content: String,
    val attachedPaths: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val isError: Boolean = false
)

data class Conversation(
    val id: Long = 0L,
    val title: String,
    val projectUri: String?,
    val updatedAt: Long = System.currentTimeMillis()
)

data class PendingEdit(
    val id: Long = 0L,
    val conversationId: Long,
    val messageId: Long,
    val action: ToolActionType,
    val filePath: String,
    val newPath: String? = null,
    val originalContent: String = "",
    val proposedContent: String = "",
    val status: EditStatus = EditStatus.PENDING,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class AppSettings(
    val ollamaBaseUrl: String = DEFAULT_OLLAMA_URL,
    val selectedModel: String = DEFAULT_MODEL,
    val temperature: Float = 0.2f,
    val numCtx: Int = 8192,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val projectTreeUri: String? = null,
    val projectName: String = ""
) {
    companion object {
        const val DEFAULT_OLLAMA_URL = "http://10.0.2.2:11434"
        const val DEFAULT_MODEL = "qwen2.5-coder:7b"
        val DEFAULT_SYSTEM_PROMPT = """
            You are CodeEditorAI, an expert mobile software engineering assistant specializing in Python and Flutter/Dart projects.
            Give concise, accurate answers with clean code examples.

            When you need to inspect or modify files in the user's project, emit one or more fenced tool_call JSON blocks exactly like this:
            ```tool_call
            {"action":"write_file","path":"lib/main.dart","content":"<full file content>"}
            ```

            Supported actions:
            - read_file: {"action":"read_file","path":"path/to/file"}
            - write_file: {"action":"write_file","path":"path/to/file","content":"full updated content"}
            - create_file: {"action":"create_file","path":"path/to/new_file","content":"initial content"}
            - delete_file: {"action":"delete_file","path":"path/to/file"}
            - rename_file: {"action":"rename_file","path":"old/path","newPath":"new/path"}
            - list_files: {"action":"list_files","path":""}
            - search_files: {"action":"search_files","query":"search text"}

            Always provide the complete file content for write_file and create_file so the user can review an exact diff before applying.
        """.trimIndent()
    }
}

data class BuiltContext(
    val systemMessage: String,
    val projectTreeText: String,
    val includedFiles: List<String>,
    val estimatedFileTokens: Int,
    val estimatedTotalTokens: Int
)

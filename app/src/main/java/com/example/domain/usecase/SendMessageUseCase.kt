package com.example.domain.usecase

import com.example.data.repository.ChatRepository
import com.example.data.repository.FileRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.model.AttachedFile
import com.example.domain.model.BuiltContext
import com.example.domain.model.EditStatus
import com.example.domain.model.MessageRole
import com.example.domain.model.PendingEdit
import com.example.utils.ToolActionType
import com.example.utils.ToolCallParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed interface SendMessageEvent {
    data class ContextReady(val context: BuiltContext, val assistantMessageId: Long) : SendMessageEvent
    data class StreamingDelta(val fullText: String) : SendMessageEvent
    data class PendingEditCreated(val editId: Long, val filePath: String) : SendMessageEvent
    data class Completed(val messageId: Long, val finalContent: String) : SendMessageEvent
    data class Failed(val errorMessage: String) : SendMessageEvent
}

class SendMessageUseCase(
    private val chatRepository: ChatRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val buildContextUseCase: BuildContextUseCase
) {
    operator fun invoke(
        conversationId: Long,
        userText: String,
        attachedFiles: List<AttachedFile>
    ): Flow<SendMessageEvent> = flow {
        val settings = settingsRepository.getSettings()
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return@flow

        chatRepository.renameConversationIfDefault(conversationId, trimmed)
        chatRepository.insertMessage(
            conversationId = conversationId,
            role = MessageRole.USER,
            content = trimmed,
            attachedPaths = attachedFiles.map { it.relativePath },
            projectUri = settings.projectTreeUri
        )

        val context = buildContextUseCase(
            settings = settings,
            userPrompt = trimmed,
            attachedFiles = attachedFiles
        )
        val recentHistory = chatRepository.getRecentMessages(conversationId, limit = 10)

        val assistantId = chatRepository.insertMessage(
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = "",
            projectUri = settings.projectTreeUri
        )
        emit(SendMessageEvent.ContextReady(context, assistantId))

        val accumulator = StringBuilder()
        var streamError: String? = null

        chatRepository.streamOllamaChat(
            settings = settings,
            systemMessage = context.systemMessage,
            history = recentHistory
        ).collect { chunk ->
            if (chunk.error != null) {
                streamError = chunk.error
            }
            if (chunk.content.isNotEmpty()) {
                accumulator.append(chunk.content)
                val snapshot = accumulator.toString()
                chatRepository.updateMessageContent(assistantId, snapshot, isError = false)
                emit(SendMessageEvent.StreamingDelta(snapshot))
            }
        }

        val finalContent = accumulator.toString()
        if (streamError != null) {
            val message = if (finalContent.isBlank()) {
                streamError ?: "Streaming failed."
            } else {
                "$finalContent\n\n[Error: $streamError]"
            }
            chatRepository.updateMessageContent(assistantId, message, isError = finalContent.isBlank())
            emit(SendMessageEvent.Failed(streamError ?: "Unknown streaming error."))
            return@flow
        }

        val cleanedFinal = finalContent.ifBlank { "(Empty response from model)" }
        chatRepository.updateMessageContent(assistantId, cleanedFinal, isError = false)

        // Parse ```tool_call``` blocks
        val parsedCalls = ToolCallParser.parse(cleanedFinal)
        val treeUri = settings.projectTreeUri
        for (call in parsedCalls) {
            if (call.action.isMutating) {
                val original = if (!treeUri.isNullOrBlank() && call.action != ToolActionType.CREATE_FILE) {
                    fileRepository.readFile(treeUri, call.path).getOrNull().orEmpty()
                } else ""

                val editId = chatRepository.insertPendingEdit(
                    PendingEdit(
                        conversationId = conversationId,
                        messageId = assistantId,
                        action = call.action,
                        filePath = call.path,
                        newPath = call.newPath,
                        originalContent = original,
                        proposedContent = call.content ?: if (call.action == ToolActionType.DELETE_FILE) "" else original,
                        status = EditStatus.PENDING
                    )
                )
                emit(SendMessageEvent.PendingEditCreated(editId, call.path))
            } else if (!treeUri.isNullOrBlank()) {
                val toolOutput = executeReadOnlyTool(treeUri, call.action, call.path, call.query)
                chatRepository.insertMessage(
                    conversationId = conversationId,
                    role = MessageRole.USER,
                    content = toolOutput,
                    projectUri = treeUri
                )
            }
        }

        emit(SendMessageEvent.Completed(assistantId, cleanedFinal))
    }

    private suspend fun executeReadOnlyTool(
        treeUri: String,
        action: ToolActionType,
        path: String,
        query: String?
    ): String = when (action) {
        ToolActionType.READ_FILE -> {
            fileRepository.readFile(treeUri, path).let { res ->
                when (res) {
                    is com.example.utils.AppResult.Success ->
                        "[tool_result: read_file \"$path\"]\n```\n${res.data.take(12_000)}\n```"
                    is com.example.utils.AppResult.Error ->
                        "[tool_result: read_file \"$path\" FAILED] ${res.message}"
                }
            }
        }
        ToolActionType.LIST_FILES -> {
            val tree = fileRepository.loadProjectTree(treeUri).getOrNull().orEmpty()
            val flat = mutableListOf<String>()
            fun walk(nodes: List<com.example.domain.model.FileNode>) {
                for (n in nodes) {
                    flat.add(if (n.isDirectory) "${n.relativePath}/" else n.relativePath)
                    if (n.isDirectory) walk(n.children)
                }
            }
            walk(tree)
            "[tool_result: list_files]\n${flat.take(150).joinToString("\n")}"
        }
        ToolActionType.SEARCH_FILES -> {
            val q = query.orEmpty().trim()
            val tree = fileRepository.loadProjectTree(treeUri).getOrNull().orEmpty()
            val matches = mutableListOf<String>()
            fun walk(nodes: List<com.example.domain.model.FileNode>) {
                for (n in nodes) {
                    if (n.isDirectory) walk(n.children)
                    else if (n.relativePath.contains(q, ignoreCase = true) || n.name.contains(q, ignoreCase = true)) {
                        matches.add(n.relativePath)
                    }
                }
            }
            walk(tree)
            "[tool_result: search_files \"$q\"]\n${matches.ifEmpty { listOf("No matching files found.") }.joinToString("\n")}"
        }
        else -> "[tool_result] Unsupported read-only action."
    }
}

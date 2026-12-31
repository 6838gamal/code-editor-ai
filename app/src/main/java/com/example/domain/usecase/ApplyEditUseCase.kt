package com.example.domain.usecase

import com.example.data.repository.ChatRepository
import com.example.data.repository.FileRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.model.EditStatus
import com.example.domain.model.MessageRole
import com.example.domain.model.PendingEdit
import com.example.utils.AppResult
import com.example.utils.ToolActionType

class ApplyEditUseCase(
    private val chatRepository: ChatRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend fun accept(edit: PendingEdit, finalContentOverride: String? = null): AppResult<String> {
        val settings = settingsRepository.getSettings()
        val treeUri = settings.projectTreeUri
            ?: return AppResult.Error("No project folder selected. Open File Browser to pick a folder.")

        val proposed = finalContentOverride ?: edit.proposedContent
        val existedBefore = fileRepository.exists(treeUri, edit.filePath)
        val backupContent = if (existedBefore && edit.action != ToolActionType.CREATE_FILE) {
            fileRepository.readFile(treeUri, edit.filePath).getOrNull()
        } else null

        val operationResult: AppResult<Unit> = when (edit.action) {
            ToolActionType.WRITE_FILE ->
                fileRepository.writeFile(treeUri, edit.filePath, proposed, createIfMissing = true)
            ToolActionType.CREATE_FILE ->
                fileRepository.createEntry(treeUri, edit.filePath, isDirectory = false, initialContent = proposed)
                    .map { }
            ToolActionType.DELETE_FILE ->
                fileRepository.deleteEntry(treeUri, edit.filePath)
            ToolActionType.RENAME_FILE -> {
                val targetName = edit.newPath?.takeIf { it.isNotBlank() }
                    ?: return AppResult.Error("Missing destination name for rename_file.")
                fileRepository.renameEntry(treeUri, edit.filePath, targetName)
            }
            else -> AppResult.Error("Action ${edit.action.wireName} is not a file edit.")
        }

        return when (operationResult) {
            is AppResult.Success -> {
                chatRepository.updateProposedContent(edit.id, proposed)
                chatRepository.updatePendingEditStatus(edit.id, EditStatus.ACCEPTED, null)
                val summary = "[tool_result: ${edit.action.wireName} \"${edit.filePath}\" ACCEPTED and applied successfully.]"
                chatRepository.insertMessage(
                    conversationId = edit.conversationId,
                    role = MessageRole.USER,
                    content = summary,
                    projectUri = treeUri
                )
                AppResult.Success(summary)
            }
            is AppResult.Error -> {
                // Attempt rollback if previous file content existed
                val rolledBack = if (backupContent != null && edit.action == ToolActionType.WRITE_FILE) {
                    fileRepository.writeFile(treeUri, edit.filePath, backupContent, createIfMissing = true) is AppResult.Success
                } else false

                val fullError = buildString {
                    append(operationResult.message)
                    if (rolledBack) append(" (Rolled back to previous version.)")
                }
                chatRepository.updatePendingEditStatus(edit.id, EditStatus.FAILED, fullError)
                chatRepository.insertMessage(
                    conversationId = edit.conversationId,
                    role = MessageRole.USER,
                    content = "[tool_result: ${edit.action.wireName} \"${edit.filePath}\" FAILED] $fullError",
                    projectUri = treeUri
                )
                AppResult.Error(fullError, operationResult.cause)
            }
        }
    }

    suspend fun reject(edit: PendingEdit): AppResult<String> {
        val settings = settingsRepository.getSettings()
        chatRepository.updatePendingEditStatus(edit.id, EditStatus.REJECTED, null)
        val summary = "[tool_result: ${edit.action.wireName} \"${edit.filePath}\" REJECTED by user.]"
        chatRepository.insertMessage(
            conversationId = edit.conversationId,
            role = MessageRole.USER,
            content = summary,
            projectUri = settings.projectTreeUri
        )
        return AppResult.Success(summary)
    }
}

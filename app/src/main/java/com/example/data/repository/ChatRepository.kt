package com.example.data.repository

import com.example.data.local.db.ConversationDao
import com.example.data.local.db.ConversationEntity
import com.example.data.local.db.MessageDao
import com.example.data.local.db.MessageEntity
import com.example.data.local.db.PendingEditDao
import com.example.data.local.db.PendingEditEntity
import com.example.data.remote.ChatChunk
import com.example.data.remote.OllamaChatRequestDto
import com.example.data.remote.OllamaClient
import com.example.data.remote.OllamaMessageDto
import com.example.data.remote.OllamaOptionsDto
import com.example.domain.model.AppSettings
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.EditStatus
import com.example.domain.model.MessageRole
import com.example.domain.model.PendingEdit
import com.example.utils.ToolActionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val pendingEditDao: PendingEditDao,
    private val ollamaClient: OllamaClient
) {
    fun observeConversations(): Flow<List<Conversation>> =
        conversationDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getOrCreateActiveConversation(projectUri: String?): Conversation {
        val latest = conversationDao.getLatest()
        if (latest != null) return latest.toDomain()
        val id = conversationDao.insert(
            ConversationEntity(
                title = "New Coding Chat",
                projectUri = projectUri,
                updatedAt = System.currentTimeMillis()
            )
        )
        return Conversation(id = id, title = "New Coding Chat", projectUri = projectUri)
    }

    suspend fun createConversation(title: String, projectUri: String?): Conversation {
        val now = System.currentTimeMillis()
        val id = conversationDao.insert(
            ConversationEntity(title = title, projectUri = projectUri, updatedAt = now)
        )
        return Conversation(id = id, title = title, projectUri = projectUri, updatedAt = now)
    }

    suspend fun renameConversationIfDefault(conversationId: Long, firstPrompt: String) {
        val entity = conversationDao.getById(conversationId) ?: return
        if (entity.title == "New Coding Chat" || entity.title.isBlank()) {
            val cleaned = firstPrompt.replace('\n', ' ').trim().take(36)
            if (cleaned.isNotEmpty()) {
                conversationDao.updateTitle(conversationId, cleaned, System.currentTimeMillis())
            }
        }
    }

    suspend fun clearConversation(conversationId: Long) {
        messageDao.clearConversation(conversationId)
    }

    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messageDao.observeForConversation(conversationId).map { list -> list.map { it.toDomain() } }

    suspend fun getRecentMessages(conversationId: Long, limit: Int = 10): List<ChatMessage> =
        messageDao.getRecent(conversationId, limit).reversed().map { it.toDomain() }

    suspend fun insertMessage(
        conversationId: Long,
        role: MessageRole,
        content: String,
        attachedPaths: List<String> = emptyList(),
        isError: Boolean = false,
        projectUri: String? = null
    ): Long {
        val now = System.currentTimeMillis()
        conversationDao.touch(conversationId, now, projectUri)
        return messageDao.insert(
            MessageEntity(
                conversationId = conversationId,
                role = role.wireName,
                content = content,
                attachedPathsCsv = attachedPaths.joinToString("\n"),
                createdAt = now,
                isError = isError
            )
        )
    }

    suspend fun updateMessageContent(messageId: Long, content: String, isError: Boolean = false) {
        messageDao.updateContent(messageId, content, isError)
    }

    fun streamOllamaChat(
        settings: AppSettings,
        systemMessage: String,
        history: List<ChatMessage>
    ): Flow<ChatChunk> {
        val dtoMessages = buildList {
            if (systemMessage.isNotBlank()) {
                add(OllamaMessageDto(role = "system", content = systemMessage))
            }
            history.filter { !it.isError && it.content.isNotBlank() }.forEach { msg ->
                add(OllamaMessageDto(role = msg.role.wireName, content = msg.content))
            }
        }
        val request = OllamaChatRequestDto(
            model = settings.selectedModel,
            messages = dtoMessages,
            stream = true,
            options = OllamaOptionsDto(
                temperature = settings.temperature,
                numCtx = settings.numCtx
            )
        )
        return ollamaClient.streamChat(settings.ollamaBaseUrl, request)
    }

    fun observePendingEdits(conversationId: Long): Flow<List<PendingEdit>> =
        pendingEditDao.observeForConversation(conversationId).map { list -> list.map { it.toDomain() } }

    fun observeAllPendingEdits(): Flow<List<PendingEdit>> =
        pendingEditDao.observeAllPending().map { list -> list.map { it.toDomain() } }

    fun observePendingEditById(id: Long): Flow<PendingEdit?> =
        pendingEditDao.observeById(id).map { it?.toDomain() }

    suspend fun getPendingEditById(id: Long): PendingEdit? =
        pendingEditDao.getById(id)?.toDomain()

    suspend fun insertPendingEdit(edit: PendingEdit): Long =
        pendingEditDao.insert(edit.toEntity())

    suspend fun updatePendingEditStatus(id: Long, status: EditStatus, errorMessage: String? = null) =
        pendingEditDao.updateStatus(id, status.wireName, errorMessage)

    suspend fun updateProposedContent(id: Long, content: String) =
        pendingEditDao.updateProposedContent(id, content)

    private fun ConversationEntity.toDomain() = Conversation(
        id = id,
        title = title,
        projectUri = projectUri,
        updatedAt = updatedAt
    )

    private fun MessageEntity.toDomain() = ChatMessage(
        id = id,
        conversationId = conversationId,
        role = MessageRole.fromWire(role),
        content = content,
        attachedPaths = if (attachedPathsCsv.isBlank()) emptyList() else attachedPathsCsv.split('\n'),
        createdAt = createdAt,
        isError = isError
    )

    private fun PendingEditEntity.toDomain() = PendingEdit(
        id = id,
        conversationId = conversationId,
        messageId = messageId,
        action = ToolActionType.fromWire(action) ?: ToolActionType.WRITE_FILE,
        filePath = filePath,
        newPath = newPath,
        originalContent = originalContent,
        proposedContent = proposedContent,
        status = EditStatus.fromWire(status),
        errorMessage = errorMessage,
        createdAt = createdAt
    )

    private fun PendingEdit.toEntity() = PendingEditEntity(
        id = id,
        conversationId = conversationId,
        messageId = messageId,
        action = action.wireName,
        filePath = filePath,
        newPath = newPath,
        originalContent = originalContent,
        proposedContent = proposedContent,
        status = status.wireName,
        errorMessage = errorMessage,
        createdAt = createdAt
    )
}

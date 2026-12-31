package com.example.presentation.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ChatRepository
import com.example.data.repository.SettingsRepository
import com.example.di.AppContainer
import com.example.domain.model.AppSettings
import com.example.domain.model.AttachedFile
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.PendingEdit
import com.example.domain.usecase.SendMessageEvent
import com.example.domain.usecase.SendMessageUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi

data class ChatUiState(
    val activeConversation: Conversation? = null,
    val inputText: String = "",
    val isStreaming: Boolean = false,
    val streamingMessageId: Long? = null,
    val lastContextFileCount: Int = 0,
    val lastContextTokenEstimate: Int = 0,
    val errorBanner: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val sendMessageUseCase: SendMessageUseCase,
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val attachedFiles: StateFlow<List<AttachedFile>> = container.attachedFiles

    val conversations: StateFlow<List<Conversation>> = chatRepository.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val activeConversationId = MutableStateFlow<Long?>(null)

    val messages: StateFlow<List<ChatMessage>> = activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatRepository.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingEdits: StateFlow<List<PendingEdit>> = activeConversationId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatRepository.observePendingEdits(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _navigateToPreview = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val navigateToPreview: SharedFlow<Long> = _navigateToPreview.asSharedFlow()

    private var streamJob: Job? = null

    init {
        viewModelScope.launch {
            val currentSettings = settingsRepository.getSettings()
            val convo = chatRepository.getOrCreateActiveConversation(currentSettings.projectTreeUri)
            activeConversationId.value = convo.id
            _uiState.update { it.copy(activeConversation = convo) }
        }
    }

    fun onInputChange(value: String) {
        _uiState.update { it.copy(inputText = value) }
    }

    fun removeAttachment(relativePath: String) {
        container.removeAttachment(relativePath)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun sendMessage(overrideText: String? = null) {
        val text = (overrideText ?: _uiState.value.inputText).trim()
        val convoId = activeConversationId.value ?: return
        if (text.isEmpty() || _uiState.value.isStreaming) return

        val files = attachedFiles.value
        _uiState.update {
            it.copy(
                inputText = "",
                isStreaming = true,
                errorBanner = null
            )
        }

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            sendMessageUseCase(
                conversationId = convoId,
                userText = text,
                attachedFiles = files
            ).collect { event ->
                when (event) {
                    is SendMessageEvent.ContextReady -> {
                        _uiState.update {
                            it.copy(
                                streamingMessageId = event.assistantMessageId,
                                lastContextFileCount = event.context.includedFiles.size,
                                lastContextTokenEstimate = event.context.estimatedTotalTokens
                            )
                        }
                    }
                    is SendMessageEvent.StreamingDelta -> Unit // Room Flow pushes live updates
                    is SendMessageEvent.PendingEditCreated -> {
                        _navigateToPreview.tryEmit(event.editId)
                    }
                    is SendMessageEvent.Completed -> {
                        _uiState.update {
                            it.copy(
                                isStreaming = false,
                                streamingMessageId = null
                            )
                        }
                    }
                    is SendMessageEvent.Failed -> {
                        _uiState.update {
                            it.copy(
                                isStreaming = false,
                                streamingMessageId = null,
                                errorBanner = event.errorMessage
                            )
                        }
                    }
                }
            }
        }
    }

    fun stopGeneration() {
        streamJob?.cancel()
        streamJob = null
        _uiState.update { it.copy(isStreaming = false, streamingMessageId = null) }
    }

    fun startNewConversation() {
        stopGeneration()
        viewModelScope.launch {
            val convo = chatRepository.createConversation(
                title = "New Coding Chat",
                projectUri = settings.value.projectTreeUri
            )
            activeConversationId.value = convo.id
            _uiState.update { it.copy(activeConversation = convo, errorBanner = null) }
        }
    }

    fun clearCurrentConversation() {
        val id = activeConversationId.value ?: return
        stopGeneration()
        viewModelScope.launch {
            chatRepository.clearConversation(id)
            _uiState.update { it.copy(errorBanner = null) }
        }
    }
}

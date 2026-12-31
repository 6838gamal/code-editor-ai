package com.example.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.db.AppDatabase
import com.example.data.local.fs.FileSystemManager
import com.example.data.local.prefs.SettingsPreferences
import com.example.data.remote.OllamaClient
import com.example.data.repository.ChatRepository
import com.example.data.repository.FileRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.usecase.ApplyEditUseCase
import com.example.domain.usecase.BuildContextUseCase
import com.example.domain.usecase.LoadProjectUseCase
import com.example.domain.usecase.SendMessageUseCase
import com.example.presentation.chat.ChatViewModel
import com.example.presentation.files.FileBrowserViewModel
import com.example.presentation.preview.PreviewViewModel
import com.example.presentation.settings.SettingsViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.example.domain.model.AttachedFile

class AppContainer(context: Context) {
    private val database = AppDatabase.getInstance(context)
    private val ollamaClient = OllamaClient()
    private val settingsPreferences = SettingsPreferences(context)
    private val fileSystemManager = FileSystemManager(context)

    val chatRepository = ChatRepository(
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        pendingEditDao = database.pendingEditDao(),
        ollamaClient = ollamaClient
    )
    val fileRepository = FileRepository(fileSystemManager)
    val settingsRepository = SettingsRepository(settingsPreferences, ollamaClient)

    val buildContextUseCase = BuildContextUseCase(fileRepository)
    val sendMessageUseCase = SendMessageUseCase(
        chatRepository = chatRepository,
        fileRepository = fileRepository,
        settingsRepository = settingsRepository,
        buildContextUseCase = buildContextUseCase
    )
    val applyEditUseCase = ApplyEditUseCase(
        chatRepository = chatRepository,
        fileRepository = fileRepository,
        settingsRepository = settingsRepository
    )
    val loadProjectUseCase = LoadProjectUseCase(
        fileRepository = fileRepository,
        settingsRepository = settingsRepository
    )

    // Shared attached context files between FileBrowser and Chat
    private val _attachedFiles = MutableStateFlow<List<AttachedFile>>(emptyList())
    val attachedFiles: StateFlow<List<AttachedFile>> = _attachedFiles.asStateFlow()

    fun toggleAttachment(file: AttachedFile) {
        _attachedFiles.update { current ->
            if (current.any { it.relativePath == file.relativePath }) {
                current.filterNot { it.relativePath == file.relativePath }
            } else {
                current + file
            }
        }
    }

    fun removeAttachment(relativePath: String) {
        _attachedFiles.update { list -> list.filterNot { it.relativePath == relativePath } }
    }

    fun clearAttachments() {
        _attachedFiles.value = emptyList()
    }

    val viewModelFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
            modelClass.isAssignableFrom(ChatViewModel::class.java) -> ChatViewModel(
                chatRepository = chatRepository,
                settingsRepository = settingsRepository,
                sendMessageUseCase = sendMessageUseCase,
                container = this@AppContainer
            ) as T
            modelClass.isAssignableFrom(FileBrowserViewModel::class.java) -> FileBrowserViewModel(
                fileRepository = fileRepository,
                settingsRepository = settingsRepository,
                loadProjectUseCase = loadProjectUseCase,
                container = this@AppContainer
            ) as T
            modelClass.isAssignableFrom(PreviewViewModel::class.java) -> PreviewViewModel(
                chatRepository = chatRepository,
                fileRepository = fileRepository,
                settingsRepository = settingsRepository,
                applyEditUseCase = applyEditUseCase
            ) as T
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(
                settingsRepository = settingsRepository
            ) as T
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}

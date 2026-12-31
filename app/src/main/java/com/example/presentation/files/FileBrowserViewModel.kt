package com.example.presentation.files

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.FileRepository
import com.example.data.repository.SettingsRepository
import com.example.di.AppContainer
import com.example.domain.model.AppSettings
import com.example.domain.model.AttachedFile
import com.example.domain.model.FileNode
import com.example.domain.usecase.LoadProjectUseCase
import com.example.utils.AppResult
import com.example.utils.TokenEstimator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FileBrowserUiState(
    val tree: List<FileNode> = emptyList(),
    val expandedPaths: Set<String> = emptySet(),
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

class FileBrowserViewModel(
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val loadProjectUseCase: LoadProjectUseCase,
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(FileBrowserUiState())
    val uiState: StateFlow<FileBrowserUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val attachedFiles: StateFlow<List<AttachedFile>> = container.attachedFiles

    val visibleTree: StateFlow<List<FileNode>> = _uiState
        .map { state -> loadProjectUseCase.filterTree(state.tree, state.searchQuery) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { s ->
                val uri = s.projectTreeUri
                if (!uri.isNullOrBlank() && _uiState.value.tree.isEmpty() && !_uiState.value.isLoading) {
                    refresh(force = false, explicitUri = uri)
                }
            }
        }
    }

    fun onFolderSelected(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = loadProjectUseCase.selectProjectFolder(treeUri)) {
                is AppResult.Success -> refresh(force = true, explicitUri = treeUri.toString())
                is AppResult.Error -> _uiState.update {
                    it.copy(isLoading = false, error = res.message)
                }
            }
        }
    }

    fun refresh(force: Boolean = true, explicitUri: String? = null) {
        val uri = explicitUri ?: settings.value.projectTreeUri ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val res = loadProjectUseCase.loadTree(uri, forceRefresh = force)) {
                is AppResult.Success -> {
                    val autoExpand = if (_uiState.value.expandedPaths.isEmpty()) {
                        res.data.filter { it.isDirectory }.take(3).map { it.relativePath }.toSet()
                    } else {
                        _uiState.value.expandedPaths
                    }
                    _uiState.update {
                        it.copy(
                            tree = res.data,
                            expandedPaths = autoExpand,
                            isLoading = false
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, error = res.message) }
                }
            }
        }
    }

    fun onSearchChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleExpand(relativePath: String) {
        _uiState.update { state ->
            val next = if (relativePath in state.expandedPaths) {
                state.expandedPaths - relativePath
            } else {
                state.expandedPaths + relativePath
            }
            state.copy(expandedPaths = next)
        }
    }

    fun toggleAttachment(node: FileNode) {
        if (node.isDirectory) return
        val estimated = (node.sizeBytes / 4L).toInt().coerceAtLeast(1)
        container.toggleAttachment(
            AttachedFile(
                name = node.name,
                relativePath = node.relativePath,
                uriString = node.uriString,
                estimatedTokens = estimated
            )
        )
        val isNowAttached = container.attachedFiles.value.any { it.relativePath == node.relativePath }
        _uiState.update {
            it.copy(
                message = if (isNowAttached) "Attached ${node.name} to chat" else "Detached ${node.name}"
            )
        }
    }

    fun createEntry(relativePath: String, isDirectory: Boolean) {
        val uri = settings.value.projectTreeUri ?: return
        viewModelScope.launch {
            val initial = if (!isDirectory) "" else ""
            when (val res = fileRepository.createEntry(uri, relativePath, isDirectory, initial)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(message = "Created ${res.data.name}") }
                    refresh(force = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun renameEntry(node: FileNode, newName: String) {
        val uri = settings.value.projectTreeUri ?: return
        viewModelScope.launch {
            when (val res = fileRepository.renameEntry(uri, node.relativePath, newName)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(message = "Renamed to $newName") }
                    refresh(force = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun deleteEntry(node: FileNode) {
        val uri = settings.value.projectTreeUri ?: return
        viewModelScope.launch {
            when (val res = fileRepository.deleteEntry(uri, node.relativePath)) {
                is AppResult.Success -> {
                    container.removeAttachment(node.relativePath)
                    _uiState.update { it.copy(message = "Deleted ${node.name}") }
                    refresh(force = true)
                }
                is AppResult.Error -> _uiState.update { it.copy(error = res.message) }
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    fun estimateTokens(node: FileNode): Int = TokenEstimator.estimate("x".repeat(node.sizeBytes.toInt().coerceAtMost(50_000)))
}

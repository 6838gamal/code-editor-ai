package com.example.presentation.preview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ChatRepository
import com.example.data.repository.FileRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.model.EditStatus
import com.example.domain.model.PendingEdit
import com.example.domain.usecase.ApplyEditUseCase
import com.example.utils.AppResult
import com.example.utils.SyntaxHighlighter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PreviewUiState(
    val title: String = "",
    val filePath: String = "",
    val language: String = "text",
    val originalContent: String = "",
    val proposedContent: String = "",
    val isPendingEdit: Boolean = false,
    val pendingEdit: PendingEdit? = null,
    val isLoading: Boolean = false,
    val isProcessing: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val completedAction: Boolean = false
)

class PreviewViewModel(
    private val chatRepository: ChatRepository,
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository,
    private val applyEditUseCase: ApplyEditUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(PreviewUiState())
    val uiState: StateFlow<PreviewUiState> = _uiState.asStateFlow()

    fun loadPendingEdit(editId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null, completedAction = false) }
            val edit = chatRepository.getPendingEditById(editId)
            if (edit == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Pending edit not found.") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    title = edit.filePath.substringAfterLast('/'),
                    filePath = edit.filePath,
                    language = SyntaxHighlighter.detectLanguageFromPath(edit.filePath),
                    originalContent = edit.originalContent,
                    proposedContent = edit.proposedContent,
                    isPendingEdit = true,
                    pendingEdit = edit,
                    isLoading = false
                )
            }
        }
    }

    fun loadFile(relativePath: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null, completedAction = false) }
            val treeUri = settingsRepository.getSettings().projectTreeUri
            if (treeUri.isNullOrBlank()) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "No project folder selected.") }
                return@launch
            }
            when (val res = fileRepository.readFile(treeUri, relativePath)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            title = relativePath.substringAfterLast('/'),
                            filePath = relativePath,
                            language = SyntaxHighlighter.detectLanguageFromPath(relativePath),
                            originalContent = res.data,
                            proposedContent = res.data,
                            isPendingEdit = false,
                            pendingEdit = null,
                            isLoading = false
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun acceptEdit() {
        val edit = _uiState.value.pendingEdit ?: return
        if (edit.status != EditStatus.PENDING) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, errorMessage = null) }
            when (val res = applyEditUseCase.accept(edit)) {
                is AppResult.Success -> {
                    val updated = chatRepository.getPendingEditById(edit.id)
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            pendingEdit = updated,
                            statusMessage = "Applied changes to ${edit.filePath}",
                            completedAction = true
                        )
                    }
                }
                is AppResult.Error -> {
                    val updated = chatRepository.getPendingEditById(edit.id)
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            pendingEdit = updated,
                            errorMessage = res.message
                        )
                    }
                }
            }
        }
    }

    fun rejectEdit() {
        val edit = _uiState.value.pendingEdit ?: return
        if (edit.status != EditStatus.PENDING) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, errorMessage = null) }
            applyEditUseCase.reject(edit)
            val updated = chatRepository.getPendingEditById(edit.id)
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    pendingEdit = updated,
                    statusMessage = "Rejected changes to ${edit.filePath}",
                    completedAction = true
                )
            }
        }
    }
}

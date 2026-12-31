package com.example.domain.usecase

import android.net.Uri
import com.example.data.repository.FileRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.model.FileNode
import com.example.utils.AppResult

class LoadProjectUseCase(
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository
) {
    suspend fun selectProjectFolder(treeUri: Uri): AppResult<String> {
        return when (val perm = fileRepository.persistFolderPermission(treeUri)) {
            is AppResult.Success -> {
                settingsRepository.updateProject(treeUri.toString(), perm.data)
                AppResult.Success(perm.data)
            }
            is AppResult.Error -> perm
        }
    }

    suspend fun loadTree(treeUriString: String, forceRefresh: Boolean = false): AppResult<List<FileNode>> =
        fileRepository.loadProjectTree(treeUriString, forceRefresh)

    fun filterTree(nodes: List<FileNode>, query: String): List<FileNode> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return nodes
        return nodes.mapNotNull { node ->
            if (node.isDirectory) {
                val filteredChildren = filterTree(node.children, q)
                if (node.name.lowercase().contains(q) || filteredChildren.isNotEmpty()) {
                    node.copy(children = filteredChildren)
                } else null
            } else {
                if (node.name.lowercase().contains(q) || node.relativePath.lowercase().contains(q)) {
                    node
                } else null
            }
        }
    }
}

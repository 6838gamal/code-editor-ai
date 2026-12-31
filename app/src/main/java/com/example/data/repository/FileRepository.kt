package com.example.data.repository

import android.net.Uri
import com.example.data.local.fs.FileSystemManager
import com.example.domain.model.FileNode
import com.example.utils.AppResult

class FileRepository(
    private val fileSystemManager: FileSystemManager
) {
    suspend fun persistFolderPermission(uri: Uri): AppResult<String> =
        fileSystemManager.persistTreePermission(uri)

    suspend fun loadProjectTree(treeUriString: String, forceRefresh: Boolean = false): AppResult<List<FileNode>> =
        fileSystemManager.loadTree(treeUriString, forceRefresh)

    suspend fun readFile(treeUriString: String, relativePath: String): AppResult<String> =
        fileSystemManager.readFile(treeUriString, relativePath)

    suspend fun readFileByUri(uriString: String): AppResult<String> =
        fileSystemManager.readByUri(uriString)

    suspend fun writeFile(
        treeUriString: String,
        relativePath: String,
        content: String,
        createIfMissing: Boolean = true
    ): AppResult<Unit> = fileSystemManager.writeFile(treeUriString, relativePath, content, createIfMissing)

    suspend fun createEntry(
        treeUriString: String,
        relativePath: String,
        isDirectory: Boolean,
        initialContent: String = ""
    ): AppResult<FileNode> = fileSystemManager.createEntry(treeUriString, relativePath, isDirectory, initialContent)

    suspend fun deleteEntry(treeUriString: String, relativePath: String): AppResult<Unit> =
        fileSystemManager.deleteEntry(treeUriString, relativePath)

    suspend fun renameEntry(
        treeUriString: String,
        relativePath: String,
        newNameOrPath: String
    ): AppResult<Unit> = fileSystemManager.renameEntry(treeUriString, relativePath, newNameOrPath)

    suspend fun exists(treeUriString: String, relativePath: String): Boolean =
        fileSystemManager.exists(treeUriString, relativePath)

    suspend fun invalidateCache() = fileSystemManager.invalidateCache()
}

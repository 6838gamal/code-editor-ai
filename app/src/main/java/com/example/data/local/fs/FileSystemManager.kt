package com.example.data.local.fs

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.example.domain.model.FileNode
import com.example.utils.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Storage Access Framework (SAF) only file manager.
 * Never uses java.io.File; handles SecurityException and caches project trees with a 30s TTL.
 */
class FileSystemManager(private val context: Context) {
    private val cacheMutex = Mutex()
    private var cachedTreeUri: String? = null
    private var cachedNodes: List<FileNode> = emptyList()
    private var cacheTimestampMs: Long = 0L

    private val ignoredFolders = setOf(
        ".git", ".gradle", ".idea", ".dart_tool", "build", "node_modules", "__pycache__", ".venv", "venv"
    )

    companion object {
        private const val CACHE_TTL_MS = 30_000L
        private const val MAX_DEPTH = 8
        private const val MAX_NODES = 1200
    }

    suspend fun persistTreePermission(treeUri: Uri): AppResult<String> = withContext(Dispatchers.IO) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext AppResult.Error("Unable to open selected folder.")
            invalidateCache()
            AppResult.Success(rootDoc.name ?: "Project")
        } catch (e: SecurityException) {
            AppResult.Error("Permission denied for selected folder.", e)
        } catch (e: Exception) {
            AppResult.Error(e.message ?: "Failed to persist folder permission.", e)
        }
    }

    suspend fun invalidateCache() = cacheMutex.withLock {
        cachedTreeUri = null
        cachedNodes = emptyList()
        cacheTimestampMs = 0L
    }

    suspend fun loadTree(treeUriString: String, forceRefresh: Boolean = false): AppResult<List<FileNode>> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                cacheMutex.withLock {
                    if (cachedTreeUri == treeUriString && (now - cacheTimestampMs) < CACHE_TTL_MS) {
                        return@withContext AppResult.Success(cachedNodes)
                    }
                }
            }

            try {
                val uri = Uri.parse(treeUriString)
                val root = DocumentFile.fromTreeUri(context, uri)
                    ?: return@withContext AppResult.Error("Project folder is no longer accessible.")
                if (!root.canRead()) {
                    return@withContext AppResult.Error("Read permission missing. Please re-select the project folder.")
                }

                val counter = intArrayOf(0)
                val nodes = scanDirectory(root, prefix = "", depth = 0, counter = counter)
                cacheMutex.withLock {
                    cachedTreeUri = treeUriString
                    cachedNodes = nodes
                    cacheTimestampMs = System.currentTimeMillis()
                }
                AppResult.Success(nodes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                AppResult.Error("Folder access revoked. Please re-select the project folder.", e)
            } catch (e: Exception) {
                AppResult.Error(e.message ?: "Failed to read project folder.", e)
            }
        }

    private fun scanDirectory(
        dir: DocumentFile,
        prefix: String,
        depth: Int,
        counter: IntArray
    ): List<FileNode> {
        if (depth > MAX_DEPTH || counter[0] >= MAX_NODES) return emptyList()
        val entries = dir.listFiles()
        val sorted = entries.sortedWith(
            compareByDescending<DocumentFile> { it.isDirectory }
                .thenBy { (it.name ?: "").lowercase() }
        )

        val result = ArrayList<FileNode>(sorted.size)
        for (doc in sorted) {
            if (counter[0] >= MAX_NODES) break
            val name = doc.name ?: continue
            if (doc.isDirectory && name in ignoredFolders) continue

            val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
            counter[0]++

            if (doc.isDirectory) {
                val children = scanDirectory(doc, relPath, depth + 1, counter)
                result.add(
                    FileNode(
                        name = name,
                        relativePath = relPath,
                        uriString = doc.uri.toString(),
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModified = doc.lastModified(),
                        extension = "",
                        children = children
                    )
                )
            } else {
                result.add(
                    FileNode(
                        name = name,
                        relativePath = relPath,
                        uriString = doc.uri.toString(),
                        isDirectory = false,
                        sizeBytes = doc.length(),
                        lastModified = doc.lastModified(),
                        extension = name.substringAfterLast('.', "").lowercase()
                    )
                )
            }
        }
        return result
    }

    suspend fun readFile(treeUriString: String, relativePath: String): AppResult<String> =
        withContext(Dispatchers.IO) {
            try {
                val doc = findDocument(treeUriString, relativePath)
                    ?: return@withContext AppResult.Error("File not found: $relativePath")
                if (doc.isDirectory) {
                    return@withContext AppResult.Error("Path is a directory: $relativePath")
                }
                val content = readDocumentText(doc.uri)
                AppResult.Success(content)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                AppResult.Error("Read permission denied for $relativePath", e)
            } catch (e: IOException) {
                AppResult.Error("Failed to read $relativePath: ${e.message}", e)
            } catch (e: Exception) {
                AppResult.Error(e.message ?: "Unexpected error reading $relativePath", e)
            }
        }

    suspend fun readByUri(uriString: String): AppResult<String> = withContext(Dispatchers.IO) {
        try {
            val content = readDocumentText(Uri.parse(uriString))
            AppResult.Success(content)
        } catch (e: SecurityException) {
            AppResult.Error("Read permission denied for selected file.", e)
        } catch (e: Exception) {
            AppResult.Error(e.message ?: "Failed to read file.", e)
        }
    }

    suspend fun writeFile(
        treeUriString: String,
        relativePath: String,
        content: String,
        createIfMissing: Boolean = true
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val existing = findDocument(treeUriString, relativePath)
            val target = when {
                existing != null && !existing.isDirectory -> existing
                existing != null && existing.isDirectory ->
                    return@withContext AppResult.Error("Cannot overwrite directory: $relativePath")
                createIfMissing -> createDocument(treeUriString, relativePath)
                    ?: return@withContext AppResult.Error("Could not create file: $relativePath")
                else -> return@withContext AppResult.Error("File does not exist: $relativePath")
            }

            val output = context.contentResolver.openOutputStream(target.uri, "wt")
                ?: return@withContext AppResult.Error("Cannot open output stream for $relativePath")
            output.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            invalidateCache()
            AppResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            AppResult.Error("Write permission denied for $relativePath", e)
        } catch (e: Exception) {
            AppResult.Error(e.message ?: "Failed to write $relativePath", e)
        }
    }

    suspend fun createEntry(
        treeUriString: String,
        relativePath: String,
        isDirectory: Boolean,
        initialContent: String = ""
    ): AppResult<FileNode> = withContext(Dispatchers.IO) {
        try {
            val clean = relativePath.trim().trim('/')
            if (clean.isEmpty()) return@withContext AppResult.Error("Path cannot be empty.")

            val segments = clean.split('/').filter { it.isNotBlank() }
            val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString))
                ?: return@withContext AppResult.Error("Project folder is inaccessible.")

            var currentDir = root
            val parentCount = if (isDirectory) segments.size else segments.size - 1
            for (i in 0 until parentCount) {
                val seg = segments[i]
                val next = currentDir.findFile(seg) ?: currentDir.createDirectory(seg)
                    ?: return@withContext AppResult.Error("Could not create directory: $seg")
                currentDir = next
            }

            val created = if (isDirectory) {
                currentDir
            } else {
                val fileName = segments.last()
                val existing = currentDir.findFile(fileName)
                if (existing != null) {
                    return@withContext AppResult.Error("File already exists: $clean")
                }
                val mime = guessMimeType(fileName)
                val fileDoc = currentDir.createFile(mime, fileName)
                    ?: return@withContext AppResult.Error("Could not create file: $fileName")
                if (initialContent.isNotEmpty()) {
                    context.contentResolver.openOutputStream(fileDoc.uri, "wt")?.use { out ->
                        out.write(initialContent.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
                fileDoc
            }

            invalidateCache()
            val name = created.name ?: segments.last()
            AppResult.Success(
                FileNode(
                    name = name,
                    relativePath = clean,
                    uriString = created.uri.toString(),
                    isDirectory = isDirectory,
                    sizeBytes = if (isDirectory) 0L else created.length(),
                    lastModified = created.lastModified(),
                    extension = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
                )
            )
        } catch (e: SecurityException) {
            AppResult.Error("Permission denied creating $relativePath", e)
        } catch (e: Exception) {
            AppResult.Error(e.message ?: "Failed to create $relativePath", e)
        }
    }

    suspend fun deleteEntry(treeUriString: String, relativePath: String): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val doc = findDocument(treeUriString, relativePath)
                    ?: return@withContext AppResult.Error("Entry not found: $relativePath")
                if (!doc.delete()) {
                    return@withContext AppResult.Error("Could not delete: $relativePath")
                }
                invalidateCache()
                AppResult.Success(Unit)
            } catch (e: SecurityException) {
                AppResult.Error("Permission denied deleting $relativePath", e)
            } catch (e: Exception) {
                AppResult.Error(e.message ?: "Failed to delete $relativePath", e)
            }
        }

    suspend fun renameEntry(
        treeUriString: String,
        relativePath: String,
        newNameOrPath: String
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val doc = findDocument(treeUriString, relativePath)
                ?: return@withContext AppResult.Error("Entry not found: $relativePath")
            val newName = newNameOrPath.trim().trim('/').substringAfterLast('/')
            if (newName.isBlank()) {
                return@withContext AppResult.Error("New name cannot be empty.")
            }
            if (!doc.renameTo(newName)) {
                return@withContext AppResult.Error("Could not rename $relativePath to $newName")
            }
            invalidateCache()
            AppResult.Success(Unit)
        } catch (e: SecurityException) {
            AppResult.Error("Permission denied renaming $relativePath", e)
        } catch (e: Exception) {
            AppResult.Error(e.message ?: "Failed to rename $relativePath", e)
        }
    }

    suspend fun exists(treeUriString: String, relativePath: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching { findDocument(treeUriString, relativePath) != null }.getOrDefault(false)
        }

    private fun readDocumentText(uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open input stream.")
        return input.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun findDocument(treeUriString: String, relativePath: String): DocumentFile? {
        val clean = relativePath.trim().trim('/')
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return null
        if (clean.isEmpty()) return root
        var current: DocumentFile? = root
        for (segment in clean.split('/').filter { it.isNotBlank() }) {
            current = current?.findFile(segment) ?: return null
        }
        return current
    }

    private fun createDocument(treeUriString: String, relativePath: String): DocumentFile? {
        val clean = relativePath.trim().trim('/')
        val segments = clean.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return null
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriString)) ?: return null
        var currentDir = root
        for (i in 0 until segments.size - 1) {
            val seg = segments[i]
            currentDir = currentDir.findFile(seg) ?: currentDir.createDirectory(seg) ?: return null
        }
        val fileName = segments.last()
        return currentDir.findFile(fileName) ?: currentDir.createFile(guessMimeType(fileName), fileName)
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        return when {
            ext in setOf("py", "dart", "kt", "kts", "java", "md", "yaml", "yml", "toml", "json", "txt", "sh", "gradle") -> "text/plain"
            !mapped.isNullOrBlank() -> mapped
            else -> "application/octet-stream"
        }
    }
}

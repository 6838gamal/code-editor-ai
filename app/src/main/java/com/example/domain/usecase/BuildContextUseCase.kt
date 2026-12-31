package com.example.domain.usecase

import com.example.data.repository.FileRepository
import com.example.domain.model.AppSettings
import com.example.domain.model.AttachedFile
import com.example.domain.model.BuiltContext
import com.example.domain.model.FileNode
import com.example.utils.TokenEstimator

class BuildContextUseCase(
    private val fileRepository: FileRepository
) {
    private val pythonImportRegex = Regex("""^\s*(?:from\s+([\w.]+)\s+import|import\s+([\w.]+))""", RegexOption.MULTILINE)
    private val dartImportRegex = Regex("""^\s*import\s+['"]([^'"]+)['"]""", RegexOption.MULTILINE)

    private val codeExtensions = setOf(
        "py", "dart", "kt", "kts", "java", "yaml", "yml", "toml", "json", "md", "gradle", "xml", "sh"
    )

    suspend operator fun invoke(
        settings: AppSettings,
        userPrompt: String,
        attachedFiles: List<AttachedFile>,
        fileBudgetTokens: Int = TokenEstimator.DEFAULT_FILE_TOKEN_BUDGET
    ): BuiltContext {
        val treeUri = settings.projectTreeUri
        if (treeUri.isNullOrBlank()) {
            val sys = settings.systemPrompt
            return BuiltContext(
                systemMessage = sys,
                projectTreeText = "",
                includedFiles = emptyList(),
                estimatedFileTokens = 0,
                estimatedTotalTokens = TokenEstimator.estimate(sys) + TokenEstimator.estimate(userPrompt)
            )
        }

        val treeNodes = fileRepository.loadProjectTree(treeUri).getOrNull().orEmpty()
        val flatFiles = flattenFiles(treeNodes)
        val compressedTree = compressTree(treeNodes, maxLines = 120)

        var remainingTokens = fileBudgetTokens
        val treeBlock = if (compressedTree.isNotBlank()) {
            val rawTree = "PROJECT TREE (${settings.projectName.ifBlank { "project" }}):\n$compressedTree"
            val treeTokens = TokenEstimator.estimate(rawTree).coerceAtMost(900)
            remainingTokens = (remainingTokens - treeTokens).coerceAtLeast(1000)
            TokenEstimator.truncateToTokens(rawTree, treeTokens)
        } else ""

        val includedPaths = linkedSetOf<String>()
        val fileSections = mutableListOf<String>()
        val importedCandidates = linkedSetOf<String>()

        // 1. Always prioritize explicitly attached files
        for (attached in attachedFiles) {
            if (remainingTokens <= 120) break
            val content = fileRepository.readFile(treeUri, attached.relativePath).getOrNull()
                ?: fileRepository.readFileByUri(attached.uriString).getOrNull()
                ?: continue

            val prepared = prepareContent(attached.relativePath, content)
            val block = formatFileBlock(attached.relativePath, prepared)
            val tokens = TokenEstimator.estimate(block)

            val finalBlock = if (tokens <= remainingTokens) {
                block
            } else {
                TokenEstimator.truncateToTokens(block, remainingTokens)
            }
            fileSections.add(finalBlock)
            includedPaths.add(attached.relativePath)
            remainingTokens = (remainingTokens - TokenEstimator.estimate(finalBlock)).coerceAtLeast(0)

            importedCandidates.addAll(extractImports(attached.relativePath, content))
        }

        // 2. Smart selection via keyword match against prompt + Python/Dart import analysis
        val keywords = extractKeywords(userPrompt)
        val scored = flatFiles
            .filter { it.extension in codeExtensions && it.relativePath !in includedPaths }
            .map { node ->
                var score = 0
                val lowerName = node.name.lowercase()
                val lowerPath = node.relativePath.lowercase()
                keywords.forEach { kw ->
                    if (lowerName.contains(kw)) score += 6
                    else if (lowerPath.contains(kw)) score += 3
                }
                if (importedCandidates.any { imp -> matchesImport(node.relativePath, imp) }) {
                    score += 8
                }
                node to score
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(6)

        for ((node, _) in scored) {
            if (remainingTokens <= 200) break
            val content = fileRepository.readFile(treeUri, node.relativePath).getOrNull() ?: continue
            val prepared = prepareContent(node.relativePath, content)
            val block = formatFileBlock(node.relativePath, prepared)
            val tokens = TokenEstimator.estimate(block)
            if (tokens > remainingTokens) continue

            fileSections.add(block)
            includedPaths.add(node.relativePath)
            remainingTokens -= tokens
        }

        val usedFileTokens = fileBudgetTokens - remainingTokens
        val systemMessage = buildString {
            append(settings.systemPrompt.trim())
            if (treeBlock.isNotBlank()) {
                append("\n\n")
                append(treeBlock)
            }
            if (fileSections.isNotEmpty()) {
                append("\n\nRELEVANT PROJECT FILES:\n")
                append(fileSections.joinToString("\n\n"))
            }
        }

        return BuiltContext(
            systemMessage = systemMessage,
            projectTreeText = compressedTree,
            includedFiles = includedPaths.toList(),
            estimatedFileTokens = usedFileTokens,
            estimatedTotalTokens = TokenEstimator.estimate(systemMessage) + TokenEstimator.estimate(userPrompt)
        )
    }

    private fun prepareContent(path: String, content: String): String =
        if (content.lines().size > TokenEstimator.LARGE_FILE_LINE_THRESHOLD) {
            TokenEstimator.summarizeLargeFile(path, content)
        } else {
            content
        }

    private fun formatFileBlock(path: String, content: String): String =
        "### FILE: $path\n```\n$content\n```"

    private fun flattenFiles(nodes: List<FileNode>): List<FileNode> {
        val result = mutableListOf<FileNode>()
        fun walk(list: List<FileNode>) {
            for (node in list) {
                if (node.isDirectory) walk(node.children) else result.add(node)
            }
        }
        walk(nodes)
        return result
    }

    private fun compressTree(nodes: List<FileNode>, maxLines: Int): String {
        val lines = mutableListOf<String>()
        fun walk(list: List<FileNode>, indent: String) {
            for (node in list) {
                if (lines.size >= maxLines) return
                lines.add("$indent${node.name}${if (node.isDirectory) "/" else ""}")
                if (node.isDirectory) walk(node.children, "$indent  ")
            }
        }
        walk(nodes, "")
        if (lines.size >= maxLines) lines.add("... (tree truncated)")
        return lines.joinToString("\n")
    }

    private fun extractKeywords(prompt: String): Set<String> =
        prompt.lowercase()
            .split(Regex("[^a-z0-9_]+"))
            .filter { it.length >= 3 && it !in stopWords }
            .toSet()

    private fun extractImports(path: String, content: String): Set<String> {
        val found = linkedSetOf<String>()
        when {
            path.endsWith(".py") -> {
                pythonImportRegex.findAll(content).forEach { m ->
                    val mod = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim()
                    if (mod.isNotBlank()) found.add(mod.replace('.', '/'))
                }
            }
            path.endsWith(".dart") -> {
                dartImportRegex.findAll(content).forEach { m ->
                    val imp = m.groupValues[1].trim()
                    if (!imp.startsWith("dart:")) {
                        found.add(imp.removePrefix("package:").substringAfter('/').trim())
                    }
                }
            }
        }
        return found
    }

    private fun matchesImport(relativePath: String, imported: String): Boolean {
        val normPath = relativePath.lowercase().replace('\\', '/')
        val normImp = imported.lowercase().removeSuffix(".dart").removeSuffix(".py")
        if (normImp.isBlank()) return false
        return normPath.contains(normImp) || normPath.endsWith("$normImp.py") || normPath.endsWith("$normImp.dart")
    }

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "have", "what", "how",
        "can", "you", "add", "fix", "make", "code", "file", "files", "help", "use",
        "show", "please", "update", "change", "create", "error", "bug", "app", "line"
    )
}

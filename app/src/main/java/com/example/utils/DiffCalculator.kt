package com.example.utils

enum class DiffLineType {
    UNCHANGED,
    ADDED,
    REMOVED
}

data class DiffLine(
    val type: DiffLineType,
    val content: String,
    val oldLineNumber: Int? = null,
    val newLineNumber: Int? = null
)

data class DiffResult(
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
    val unchangedCount: Int
)

object DiffCalculator {
    private const val MAX_LCS_CELLS = 1_600_000

    /**
     * Computes a line-level diff using Longest Common Subsequence (LCS).
     * Trims identical prefix and suffix first so large files diff quickly.
     */
    fun calculate(oldText: String, newText: String): DiffResult {
        val oldLines = if (oldText.isEmpty()) emptyList() else oldText.split('\n')
        val newLines = if (newText.isEmpty()) emptyList() else newText.split('\n')

        if (oldLines == newLines) {
            val unchanged = oldLines.mapIndexed { idx, line ->
                DiffLine(DiffLineType.UNCHANGED, line, idx + 1, idx + 1)
            }
            return DiffResult(unchanged, 0, 0, unchanged.size)
        }

        var prefixLen = 0
        val minLen = minOf(oldLines.size, newLines.size)
        while (prefixLen < minLen && oldLines[prefixLen] == newLines[prefixLen]) {
            prefixLen++
        }

        var suffixLen = 0
        while (
            suffixLen < (minLen - prefixLen) &&
            oldLines[oldLines.size - 1 - suffixLen] == newLines[newLines.size - 1 - suffixLen]
        ) {
            suffixLen++
        }

        val midOld = oldLines.subList(prefixLen, oldLines.size - suffixLen)
        val midNew = newLines.subList(prefixLen, newLines.size - suffixLen)

        val result = ArrayList<DiffLine>(oldLines.size + newLines.size)
        var added = 0
        var removed = 0
        var unchanged = 0

        for (i in 0 until prefixLen) {
            result.add(DiffLine(DiffLineType.UNCHANGED, oldLines[i], i + 1, i + 1))
            unchanged++
        }

        val m = midOld.size
        val n = midNew.size

        if (m.toLong() * n.toLong() > MAX_LCS_CELLS) {
            // Fallback for massive diffs to prevent OOM
            midOld.forEachIndexed { i, line ->
                result.add(DiffLine(DiffLineType.REMOVED, line, prefixLen + i + 1, null))
                removed++
            }
            midNew.forEachIndexed { j, line ->
                result.add(DiffLine(DiffLineType.ADDED, line, null, prefixLen + j + 1))
                added++
            }
        } else {
            val dp = Array(m + 1) { IntArray(n + 1) }
            for (i in m - 1 downTo 0) {
                for (j in n - 1 downTo 0) {
                    dp[i][j] = if (midOld[i] == midNew[j]) {
                        dp[i + 1][j + 1] + 1
                    } else {
                        maxOf(dp[i + 1][j], dp[i][j + 1])
                    }
                }
            }

            var i = 0
            var j = 0
            while (i < m && j < n) {
                when {
                    midOld[i] == midNew[j] -> {
                        result.add(
                            DiffLine(
                                DiffLineType.UNCHANGED,
                                midOld[i],
                                prefixLen + i + 1,
                                prefixLen + j + 1
                            )
                        )
                        unchanged++
                        i++
                        j++
                    }
                    dp[i + 1][j] >= dp[i][j + 1] -> {
                        result.add(DiffLine(DiffLineType.REMOVED, midOld[i], prefixLen + i + 1, null))
                        removed++
                        i++
                    }
                    else -> {
                        result.add(DiffLine(DiffLineType.ADDED, midNew[j], null, prefixLen + j + 1))
                        added++
                        j++
                    }
                }
            }
            while (i < m) {
                result.add(DiffLine(DiffLineType.REMOVED, midOld[i], prefixLen + i + 1, null))
                removed++
                i++
            }
            while (j < n) {
                result.add(DiffLine(DiffLineType.ADDED, midNew[j], null, prefixLen + j + 1))
                added++
                j++
            }
        }

        val oldSuffixStart = oldLines.size - suffixLen
        val newSuffixStart = newLines.size - suffixLen
        for (k in 0 until suffixLen) {
            result.add(
                DiffLine(
                    DiffLineType.UNCHANGED,
                    oldLines[oldSuffixStart + k],
                    oldSuffixStart + k + 1,
                    newSuffixStart + k + 1
                )
            )
            unchanged++
        }

        return DiffResult(result, added, removed, unchanged)
    }
}

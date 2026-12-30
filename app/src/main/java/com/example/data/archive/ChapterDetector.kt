package com.example.data.archive

import com.example.data.model.ComicChapter
import com.example.domain.SmartSeriesEngine

object ChapterDetector {

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

    fun isImageEntry(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        if (normalized.endsWith("/")) return false
        val name = normalized.substringAfterLast('/')
        if (name.startsWith(".") || name.startsWith("__MACOSX") || normalized.contains("__MACOSX/")) {
            return false
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in IMAGE_EXTENSIONS
    }

    fun isComicInfoEntry(path: String): Boolean {
        val name = path.replace('\\', '/').substringAfterLast('/')
        return name.equals("ComicInfo.xml", ignoreCase = true)
    }

    fun sortEntries(entries: List<String>): List<String> {
        return entries.sortedWith { a, b -> SmartSeriesEngine.compareNaturalStrings(a, b) }
    }

    /**
     * Auto-detects internal chapter boundaries from archive subfolder paths.
     * Strips a single common root folder if every page sits inside it.
     */
    fun detectChapters(sortedImagePaths: List<String>): List<ComicChapter> {
        if (sortedImagePaths.isEmpty()) return emptyList()

        val parentDirs = sortedImagePaths.map { path ->
            val clean = path.replace('\\', '/').trim('/')
            if ('/' in clean) clean.substringBeforeLast('/') else ""
        }

        val uniqueDirs = parentDirs.distinct()
        if (uniqueDirs.size <= 1) return emptyList()

        // Find common prefix directory segment so "MyBook/Ch01/01.jpg" shows "Ch01"
        val splitDirs = uniqueDirs.filter { it.isNotEmpty() }.map { it.split('/') }
        var commonSegments = 0
        if (splitDirs.isNotEmpty()) {
            val minSegs = splitDirs.minOf { it.size }
            while (commonSegments < minSegs - 1) {
                val seg = splitDirs[0][commonSegments]
                if (splitDirs.all { it[commonSegments] == seg }) {
                    commonSegments++
                } else {
                    break
                }
            }
        }

        val chapters = mutableListOf<ComicChapter>()
        var currentDir = parentDirs[0]
        var startIndex = 0
        for (i in 1 until parentDirs.size) {
            if (parentDirs[i] != currentDir) {
                chapters.add(
                    ComicChapter(
                        title = formatChapterTitle(currentDir, commonSegments, chapters.size + 1),
                        startPageIndex = startIndex,
                        pageCount = i - startIndex
                    )
                )
                currentDir = parentDirs[i]
                startIndex = i
            }
        }
        chapters.add(
            ComicChapter(
                title = formatChapterTitle(currentDir, commonSegments, chapters.size + 1),
                startPageIndex = startIndex,
                pageCount = parentDirs.size - startIndex
            )
        )

        return if (chapters.size > 1) chapters else emptyList()
    }

    private fun formatChapterTitle(rawDir: String, commonSegments: Int, fallbackIndex: Int): String {
        if (rawDir.isBlank()) return "Chapter $fallbackIndex"
        val parts = rawDir.split('/')
        val trimmed = if (commonSegments < parts.size) {
            parts.drop(commonSegments).joinToString(" / ")
        } else {
            parts.last()
        }
        return SmartSeriesEngine.cleanDisplayTitle(trimmed).ifBlank { "Chapter $fallbackIndex" }
    }
}

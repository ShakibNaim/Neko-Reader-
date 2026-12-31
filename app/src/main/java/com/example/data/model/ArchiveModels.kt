package com.example.data.model

import androidx.compose.runtime.Immutable
import com.example.ui.theme.AppThemeMode

enum class BookFormat(val extensionLabel: String, val extensions: Set<String>) {
    CBZ("CBZ", setOf("cbz", "zip")),
    CBR("CBR", setOf("cbr", "rar")),
    CB7("CB7", setOf("cb7", "7z")),
    CBT("CBT", setOf("cbt", "tar")),
    PDF("PDF", setOf("pdf"));

    companion object {
        fun fromFileName(fileName: String): BookFormat? {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty()) return null
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}

enum class ReaderMode(val label: String) {
    VERTICAL("Vertical"),
    PAGED("Paged")
}

@Immutable
data class ComicChapter(
    val title: String,
    val startPageIndex: Int,
    val pageCount: Int
)

@Immutable
data class ComicMetadata(
    val series: String? = null,
    val number: String? = null,
    val volume: String? = null,
    val title: String? = null,
    val writer: String? = null,
    val isMangaRtl: Boolean? = null
)

@Immutable
data class ComicBook(
    val id: String,
    val uriString: String,
    val folderUriString: String,
    val fileName: String,
    val displayTitle: String,
    val format: BookFormat,
    val fileSizeBytes: Long,
    val lastModifiedMs: Long,
    val pageCount: Int = 0,
    val coverPath: String? = null,
    val seriesCluster: String = "",
    val seriesClusterDisplay: String = "",
    val isDerivative: Boolean = false,
    val derivativeTag: String? = null,
    val seriesTier: Int = 0,
    val sortKey: String = "",
    val yearHint: Int? = null,
    val sequenceNumbers: List<Double> = emptyList(),
    val metadataSeries: String? = null,
    val metadataNumber: String? = null,
    val metadataVolume: String? = null,
    val chapters: List<ComicChapter> = emptyList(),
    val currentPage: Int = 0,
    val lastReadAtMs: Long = 0L,
    val isMangaHint: Boolean = false
) {
    val progressFraction: Float
        get() = if (pageCount <= 1) {
            if (currentPage > 0) 1f else 0f
        } else {
            (currentPage.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
        }

    val isStarted: Boolean get() = currentPage > 0
    val isCompleted: Boolean get() = pageCount > 0 && currentPage >= pageCount - 1

    fun chapterForPage(pageIndex: Int): Pair<Int, Int>? {
        if (chapters.size <= 1) return null
        val idx = chapters.indexOfLast { pageIndex >= it.startPageIndex }.coerceAtLeast(0)
        return (idx + 1) to chapters.size
    }
}

@Immutable
data class LibraryFolder(
    val uriString: String,
    val displayName: String,
    val addedAtMs: Long,
    val bookCount: Int = 0
)

@Immutable
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val readerMode: ReaderMode = ReaderMode.VERTICAL,
    val mangaRtl: Boolean = false,
    val showThinProgressLine: Boolean = true,
    val smartSeriesSorting: Boolean = true,
    val ignoreLeadingArticles: Boolean = true,
    val sortAscending: Boolean = true,
    val gridColumns: Int = 2
)

@Immutable
data class ScanStatus(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val scannedCount: Int = 0,
    val totalCount: Int = 0
)

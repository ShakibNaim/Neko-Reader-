package com.example.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppSettings
import com.example.data.model.BookFormat
import com.example.data.model.ComicBook
import com.example.data.model.ComicChapter
import com.example.data.model.LibraryFolder
import com.example.data.model.ReaderMode
import com.example.data.model.ScanStatus
import com.example.data.storage.LibraryRepository
import com.example.data.storage.SettingsDataStore
import com.example.domain.SmartSeriesEngine
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val allBooks: List<ComicBook> = emptyList(),
    val visibleBooks: List<ComicBook> = emptyList(),
    val continueReadingBook: ComicBook? = null,
    val folders: List<LibraryFolder> = emptyList(),
    val availableFormats: List<BookFormat> = emptyList(),
    val searchQuery: String = "",
    val selectedFormat: BookFormat? = null,
    val settings: AppSettings = AppSettings(),
    val scanStatus: ScanStatus = ScanStatus(),
    val toastMessage: String? = null,
    val isInitialized: Boolean = false
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    val repository = LibraryRepository(application)
    private val settingsStore = SettingsDataStore(application)

    private val _searchQuery = MutableStateFlow("")
    private val _selectedFormat = MutableStateFlow<BookFormat?>(null)
    private val _toastMessage = MutableStateFlow<String?>(null)
    private val _isInitialized = MutableStateFlow(false)
    private val _activeBook = MutableStateFlow<ComicBook?>(null)

    val activeBook: StateFlow<ComicBook?> = _activeBook.asStateFlow()

    val uiState: StateFlow<LibraryUiState> = combine(
        combine(repository.books, repository.folders, repository.scanStatus) { books, folders, scan ->
            Triple(books, folders, scan)
        },
        combine(_searchQuery, _selectedFormat, _toastMessage, _isInitialized) { query, fmt, toast, init ->
            Quadruple(query, fmt, toast, init)
        },
        settingsStore.settingsFlow
    ) { (books, folders, scan), (query, format, toast, initialized), settings ->
        val ordered = if (settings.smartSeriesSorting) {
            SmartSeriesEngine.sortSmart(
                books = books,
                ignoreArticles = settings.ignoreLeadingArticles,
                ascending = settings.sortAscending
            )
        } else {
            SmartSeriesEngine.sortAlphaNatural(
                books = books,
                ignoreArticles = settings.ignoreLeadingArticles,
                ascending = settings.sortAscending
            )
        }

        val q = query.trim().lowercase()
        val filtered = ordered.filter { book ->
            val matchesFormat = format == null || book.format == format
            val matchesQuery = q.isEmpty() ||
                book.displayTitle.lowercase().contains(q) ||
                book.seriesCluster.lowercase().contains(q) ||
                book.seriesClusterDisplay.lowercase().contains(q) ||
                (book.derivativeTag?.lowercase()?.contains(q) == true)
            matchesFormat && matchesQuery
        }

        val continueBook = ordered
            .filter { it.isStarted && !it.isCompleted }
            .maxByOrNull { it.lastReadAtMs }

        val presentFormats = books.map { it.format }.distinct().sortedBy { it.ordinal }

        LibraryUiState(
            allBooks = ordered,
            visibleBooks = filtered,
            continueReadingBook = continueBook,
            folders = folders,
            availableFormats = presentFormats,
            searchQuery = query,
            selectedFormat = format,
            settings = settings,
            scanStatus = scan,
            toastMessage = toast,
            isInitialized = initialized
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            repository.loadCachedLibrary()
            _isInitialized.value = true
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFormatSelected(format: BookFormat?) {
        _selectedFormat.value = if (_selectedFormat.value == format) null else format
    }

    fun addFolder(treeUri: Uri) {
        viewModelScope.launch {
            val result = repository.addFolderAndScan(treeUri)
            result.onSuccess { count ->
                _toastMessage.value = "Indexed $count item${if (count == 1) "" else "s"}"
            }.onFailure { err ->
                _toastMessage.value = "Folder scan failed: ${err.localizedMessage ?: "unknown error"}"
            }
        }
    }

    fun removeFolder(folderUri: String) {
        viewModelScope.launch {
            repository.removeFolder(folderUri)
            _toastMessage.value = "Folder removed from library"
        }
    }

    fun rescanLibrary() {
        viewModelScope.launch {
            val count = repository.rescanAllFolders()
            _toastMessage.value = if (count > 0) "Shelf refreshed • $count items" else "No comic files found yet"
        }
    }

    fun clearCoverCache() {
        viewModelScope.launch {
            repository.clearCoverCacheAndRebuild()
            _toastMessage.value = "WebP cover cache rebuilt"
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setReaderMode(mode: ReaderMode) {
        viewModelScope.launch { settingsStore.setReaderMode(mode) }
    }

    fun setMangaRtl(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setMangaRtl(enabled) }
    }

    fun setThinProgressLine(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setShowThinProgressLine(enabled) }
    }

    fun setSmartSeriesSorting(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setSmartSeriesSorting(enabled) }
    }

    fun setIgnoreLeadingArticles(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setIgnoreLeadingArticles(enabled) }
    }

    fun setSortAscending(ascending: Boolean) {
        viewModelScope.launch { settingsStore.setSortAscending(ascending) }
    }

    fun setGridColumns(columns: Int) {
        viewModelScope.launch { settingsStore.setGridColumns(columns) }
    }

    fun openBook(book: ComicBook) {
        _activeBook.value = book
    }

    fun closeBook() {
        val closingId = _activeBook.value?.id
        _activeBook.value = null
        viewModelScope.launch {
            repository.syncProgressIntoBooks(closingId)
        }
    }

    fun saveBookProgress(bookId: String, pageIndex: Int, pageCount: Int, immediate: Boolean = false) {
        viewModelScope.launch {
            repository.updateReadingProgress(bookId, pageIndex, pageCount, immediate = immediate)
        }
    }

    fun updateBookMeta(
        bookId: String,
        pageCount: Int,
        chapters: List<ComicChapter>,
        metaSeries: String?,
        metaNumber: String?,
        metaVolume: String? = null,
        isMangaHint: Boolean
    ) {
        viewModelScope.launch {
            repository.updateBookChaptersAndMetadata(
                bookId = bookId,
                pageCount = pageCount,
                chapters = chapters,
                metaSeries = metaSeries,
                metaNumber = metaNumber,
                metaVolume = metaVolume,
                isMangaHint = isMangaHint
            )
            val current = _activeBook.value
            if (current != null && current.id == bookId) {
                _activeBook.value = current.copy(
                    pageCount = if (pageCount > 0) pageCount else current.pageCount,
                    chapters = if (chapters.isNotEmpty()) chapters else current.chapters,
                    metadataSeries = metaSeries ?: current.metadataSeries,
                    metadataNumber = metaNumber ?: current.metadataNumber,
                    metadataVolume = metaVolume ?: current.metadataVolume,
                    isMangaHint = isMangaHint || current.isMangaHint
                )
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}

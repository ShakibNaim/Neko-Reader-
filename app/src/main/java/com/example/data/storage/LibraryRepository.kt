package com.example.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.model.BookFormat
import com.example.data.model.ComicBook
import com.example.data.model.ComicChapter
import com.example.data.model.LibraryFolder
import com.example.data.model.ScanStatus
import com.example.domain.SmartSeriesEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Persists scanned library index, folders, and reading progress locally in lightweight JSON
 * so reopening the app is instantaneous, and scans SAF document trees recursively using
 * fast DocumentsContract batch cursor queries.
 */
class LibraryRepository(private val context: Context) {

    val coverCacheManager = CoverCacheManager(context)

    private val indexFile: File by lazy { File(context.filesDir, "neko_library_index.json") }
    private val ioMutex = Mutex()
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingPersistJob: Job? = null

    private val _books = MutableStateFlow<List<ComicBook>>(emptyList())
    val books: StateFlow<List<ComicBook>> = _books.asStateFlow()

    private val _folders = MutableStateFlow<List<LibraryFolder>>(emptyList())
    val folders: StateFlow<List<LibraryFolder>> = _folders.asStateFlow()

    private val _scanStatus = MutableStateFlow(ScanStatus())
    val scanStatus: StateFlow<ScanStatus> = _scanStatus.asStateFlow()

    private var readingProgressMap: MutableMap<String, ProgressEntry> = HashMap()

    data class ProgressEntry(
        val currentPage: Int,
        val lastReadAtMs: Long,
        val pageCount: Int
    )

    suspend fun loadCachedLibrary() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            if (!indexFile.exists()) return@withLock
            runCatching {
                val root = JSONObject(indexFile.readText(Charsets.UTF_8))
                val folderList = mutableListOf<LibraryFolder>()
                val foldersJson = root.optJSONArray("folders") ?: JSONArray()
                var hadLegacyDemo = false
                for (i in 0 until foldersJson.length()) {
                    val obj = foldersJson.getJSONObject(i)
                    val uri = obj.getString("uri")
                    if (uri == "demo://shelf") {
                        hadLegacyDemo = true
                        continue
                    }
                    folderList.add(
                        LibraryFolder(
                            uriString = uri,
                            displayName = obj.optString("name", "Comic Folder"),
                            addedAtMs = obj.optLong("addedAt", 0L),
                            bookCount = obj.optInt("bookCount", 0)
                        )
                    )
                }

                val progressJson = root.optJSONObject("progress") ?: JSONObject()
                val loadedProgress = HashMap<String, ProgressEntry>()
                val pKeys = progressJson.keys()
                while (pKeys.hasNext()) {
                    val key = pKeys.next()
                    val obj = progressJson.getJSONObject(key)
                    loadedProgress[key] = ProgressEntry(
                        currentPage = obj.optInt("page", 0),
                        lastReadAtMs = obj.optLong("readAt", 0L),
                        pageCount = obj.optInt("pageCount", 0)
                    )
                }
                readingProgressMap = loadedProgress

                val loadedBooks = mutableListOf<ComicBook>()
                val booksJson = root.optJSONArray("books") ?: JSONArray()
                for (i in 0 until booksJson.length()) {
                    val obj = booksJson.getJSONObject(i)
                    val format = runCatching { BookFormat.valueOf(obj.getString("format")) }.getOrNull()
                        ?: continue
                    val id = obj.getString("id")
                    val lastMod = obj.optLong("lastModified", 0L)
                    val coverPath = obj.optString("coverPath", "").takeIf { it.isNotBlank() && File(it).exists() }
                        ?: coverCacheManager.existingCoverPath(id, lastMod)
                    val progress = loadedProgress[id]

                    val chapters = mutableListOf<ComicChapter>()
                    val chaptersJson = obj.optJSONArray("chapters") ?: JSONArray()
                    for (c in 0 until chaptersJson.length()) {
                        val cObj = chaptersJson.getJSONObject(c)
                        chapters.add(
                            ComicChapter(
                                title = cObj.optString("title", "Chapter ${c + 1}"),
                                startPageIndex = cObj.optInt("start", 0),
                                pageCount = cObj.optInt("count", 0)
                            )
                        )
                    }

                    val folderUri = obj.optString("folderUri", "")
                    if (folderUri == "demo://shelf" || obj.optBoolean("isSample", false)) {
                        hadLegacyDemo = true
                        continue
                    }

                    loadedBooks.add(
                        ComicBook(
                            id = id,
                            uriString = obj.getString("uri"),
                            folderUriString = folderUri,
                            fileName = obj.getString("fileName"),
                            displayTitle = obj.optString("displayTitle", obj.getString("fileName")),
                            format = format,
                            fileSizeBytes = obj.optLong("size", 0L),
                            lastModifiedMs = lastMod,
                            pageCount = obj.optInt("pageCount", progress?.pageCount ?: 0),
                            coverPath = coverPath,
                            metadataSeries = obj.optString("metaSeries", "").ifBlank { null },
                            metadataNumber = obj.optString("metaNumber", "").ifBlank { null },
                            metadataVolume = obj.optString("metaVolume", "").ifBlank { null },
                            chapters = chapters,
                            currentPage = progress?.currentPage ?: obj.optInt("currentPage", 0),
                            lastReadAtMs = progress?.lastReadAtMs ?: obj.optLong("lastReadAt", 0L),
                            isMangaHint = obj.optBoolean("isMangaHint", false)
                        )
                    )
                }

                // Clean up any leftover demo archive folder on disk
                val legacyDemoDir = File(context.filesDir, "demo_shelf")
                if (legacyDemoDir.exists()) {
                    runCatching { legacyDemoDir.deleteRecursively() }
                }

                val clustered = SmartSeriesEngine.clusterAndSort(loadedBooks)
                val countByFolder = clustered.groupingBy { it.folderUriString }.eachCount()
                _folders.value = folderList.map { it.copy(bookCount = countByFolder[it.uriString] ?: 0) }
                _books.value = clustered
                if (hadLegacyDemo) {
                    runCatching { indexFile.writeText(buildIndexJson().toString(), Charsets.UTF_8) }
                }
            }
        }
    }

    suspend fun addFolderAndScan(treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            }

            val folderName = resolveFolderDisplayName(treeUri)
            val uriStr = treeUri.toString()
            val existing = _folders.value
            if (existing.none { it.uriString == uriStr }) {
                _folders.value = existing + LibraryFolder(
                    uriString = uriStr,
                    displayName = folderName,
                    addedAtMs = System.currentTimeMillis()
                )
            }
            rescanAllFolders()
        }
    }

    suspend fun removeFolder(folderUriString: String) = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(folderUriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        _folders.value = _folders.value.filterNot { it.uriString == folderUriString }
        _books.value = _books.value.filterNot { it.folderUriString == folderUriString }
        persistIndex()
    }

    suspend fun rescanAllFolders(): Int = withContext(Dispatchers.IO) {
        val currentFolders = _folders.value
        if (currentFolders.isEmpty()) {
            _books.value = emptyList()
            persistIndex()
            return@withContext 0
        }

        _scanStatus.value = ScanStatus(isScanning = true, phaseLabel = "Scanning local folders…")
        try {
            val existingById = _books.value.associateBy { it.id }
            val discovered = mutableListOf<ComicBook>()

            for (folder in currentFolders) {
                val found = scanTreeRecursively(Uri.parse(folder.uriString), folder.uriString)
                discovered.addAll(found)
            }

            val merged = discovered.map { fresh ->
                val prev = existingById[fresh.id]
                val progress = readingProgressMap[fresh.id]
                val sameVersion = prev != null && prev.lastModifiedMs == fresh.lastModifiedMs && prev.fileSizeBytes == fresh.fileSizeBytes
                if (sameVersion) {
                    fresh.copy(
                        pageCount = prev.pageCount,
                        coverPath = prev.coverPath?.takeIf { File(it).exists() }
                            ?: coverCacheManager.existingCoverPath(fresh.id, fresh.lastModifiedMs),
                        metadataSeries = prev.metadataSeries,
                        metadataNumber = prev.metadataNumber,
                        metadataVolume = prev.metadataVolume,
                        chapters = prev.chapters,
                        currentPage = progress?.currentPage ?: prev.currentPage,
                        lastReadAtMs = progress?.lastReadAtMs ?: prev.lastReadAtMs,
                        isMangaHint = prev.isMangaHint
                    )
                } else {
                    fresh.copy(
                        coverPath = coverCacheManager.existingCoverPath(fresh.id, fresh.lastModifiedMs),
                        currentPage = progress?.currentPage ?: 0,
                        lastReadAtMs = progress?.lastReadAtMs ?: 0L
                    )
                }
            }

            val sorted = SmartSeriesEngine.clusterAndSort(merged)
            val countByFolder = sorted.groupingBy { it.folderUriString }.eachCount()
            _folders.value = currentFolders.map { it.copy(bookCount = countByFolder[it.uriString] ?: 0) }
            _books.value = sorted
            persistIndex()

            val needsExtraction = sorted
                .filter { it.coverPath == null || it.pageCount == 0 }
                .map { it.id }
                .toSet()
            if (needsExtraction.isNotEmpty()) {
                extractMissingCoversAndMetadata(needsExtraction)
            }
            sorted.size
        } finally {
            _scanStatus.value = ScanStatus(isScanning = false)
        }
    }

    private suspend fun extractMissingCoversAndMetadata(targetIds: Set<String>) = coroutineScope {
        val toProcess = _books.value.filter { it.id in targetIds }
        if (toProcess.isEmpty()) return@coroutineScope

        var completed = 0
        val total = toProcess.size
        _scanStatus.value = ScanStatus(
            isScanning = true,
            phaseLabel = "Building 420px WebP covers…",
            scannedCount = 0,
            totalCount = total
        )

        val updates = toProcess.map { book ->
            async(Dispatchers.IO) {
                val info = coverCacheManager.extractMetadataAndCover(book)
                synchronized(this@LibraryRepository) {
                    completed++
                    _scanStatus.value = ScanStatus(
                        isScanning = true,
                        phaseLabel = "Building covers ($completed/$total)…",
                        scannedCount = completed,
                        totalCount = total
                    )
                }
                book.id to info
            }
        }.awaitAll().toMap()

        val updatedList = _books.value.map { book ->
            val info = updates[book.id] ?: return@map book
            book.copy(
                coverPath = info.coverPath ?: book.coverPath,
                pageCount = if (info.pageCount > 0) info.pageCount else book.pageCount,
                chapters = if (info.chapters.isNotEmpty()) info.chapters else book.chapters,
                metadataSeries = info.metadataSeries ?: book.metadataSeries,
                metadataNumber = info.metadataNumber ?: book.metadataNumber,
                metadataVolume = info.metadataVolume ?: book.metadataVolume,
                isMangaHint = info.isMangaHint || book.isMangaHint
            )
        }
        _books.value = SmartSeriesEngine.clusterAndSort(updatedList)
        persistIndex()
    }

    suspend fun updateReadingProgress(
        bookId: String,
        pageIndex: Int,
        pageCount: Int,
        immediate: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val safePage = pageIndex.coerceAtLeast(0)
        val prev = readingProgressMap[bookId]
        if (prev != null && prev.currentPage == safePage && prev.pageCount == pageCount && !immediate) {
            return@withContext
        }
        readingProgressMap[bookId] = ProgressEntry(
            currentPage = safePage,
            lastReadAtMs = now,
            pageCount = pageCount
        )
        if (immediate) {
            applyProgressMapToBooks(bookId)
            pendingPersistJob?.cancel()
            persistIndex()
        } else {
            // While actively reading, avoid re-emitting the entire library list and recomposing
            // the homescreen underneath on every page tick; persist quietly after scroll settles.
            scheduleDebouncedPersist()
        }
    }

    suspend fun syncProgressIntoBooks(bookId: String? = null) = withContext(Dispatchers.IO) {
        applyProgressMapToBooks(bookId)
    }

    private fun applyProgressMapToBooks(onlyBookId: String? = null) {
        val currentBooks = _books.value
        var changed = false
        val updated = currentBooks.map { book ->
            if (onlyBookId != null && book.id != onlyBookId) return@map book
            val entry = readingProgressMap[book.id] ?: return@map book
            val nextPageCount = if (entry.pageCount > 0) entry.pageCount else book.pageCount
            if (book.currentPage != entry.currentPage ||
                book.pageCount != nextPageCount ||
                book.lastReadAtMs != entry.lastReadAtMs
            ) {
                changed = true
                book.copy(
                    currentPage = entry.currentPage,
                    pageCount = nextPageCount,
                    lastReadAtMs = entry.lastReadAtMs
                )
            } else {
                book
            }
        }
        if (changed) {
            _books.value = updated
        }
    }

    private fun scheduleDebouncedPersist() {
        pendingPersistJob?.cancel()
        pendingPersistJob = persistScope.launch {
            delay(700L)
            persistIndex()
        }
    }

    suspend fun updateBookChaptersAndMetadata(
        bookId: String,
        pageCount: Int,
        chapters: List<ComicChapter>,
        metaSeries: String?,
        metaNumber: String?,
        metaVolume: String? = null,
        isMangaHint: Boolean
    ) = withContext(Dispatchers.IO) {
        val updated = _books.value.map { book ->
            if (book.id == bookId) {
                book.copy(
                    pageCount = if (pageCount > 0) pageCount else book.pageCount,
                    chapters = if (chapters.isNotEmpty()) chapters else book.chapters,
                    metadataSeries = metaSeries ?: book.metadataSeries,
                    metadataNumber = metaNumber ?: book.metadataNumber,
                    metadataVolume = metaVolume ?: book.metadataVolume,
                    isMangaHint = isMangaHint || book.isMangaHint
                )
            } else {
                book
            }
        }
        _books.value = SmartSeriesEngine.clusterAndSort(updated)
        persistIndex()
    }

    suspend fun clearCoverCacheAndRebuild() = withContext(Dispatchers.IO) {
        coverCacheManager.clearCache()
        _books.value = _books.value.map { it.copy(coverPath = null) }
        persistIndex()
        val ids = _books.value.map { it.id }.toSet()
        if (ids.isNotEmpty()) {
            _scanStatus.value = ScanStatus(isScanning = true, phaseLabel = "Rebuilding WebP covers…")
            try {
                extractMissingCoversAndMetadata(ids)
            } finally {
                _scanStatus.value = ScanStatus(isScanning = false)
            }
        }
    }

    private fun scanTreeRecursively(treeUri: Uri, folderUriStr: String): List<ComicBook> {
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()

        val result = mutableListOf<ComicBook>()
        val stack = ArrayDeque<String>()
        stack.addLast(rootDocId)
        val visited = HashSet<String>()

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        while (stack.isNotEmpty()) {
            val currentDocId = stack.removeLast()
            if (!visited.add(currentDocId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (name.startsWith(".")) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            stack.addLast(docId)
                        } else {
                            val format = BookFormat.fromFileName(name) ?: continue
                            val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                            val lastMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val bookId = sha1(docUri.toString())
                            result.add(
                                ComicBook(
                                    id = bookId,
                                    uriString = docUri.toString(),
                                    folderUriString = folderUriStr,
                                    fileName = name,
                                    displayTitle = SmartSeriesEngine.cleanDisplayTitle(name),
                                    format = format,
                                    fileSizeBytes = size,
                                    lastModifiedMs = lastMod
                                )
                            )
                        }
                    }
                }
            }
        }
        return result
    }

    private fun resolveFolderDisplayName(treeUri: Uri): String {
        val raw = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        return raw.substringAfterLast(':').substringAfterLast('/').ifBlank { "Local Folder" }
    }

    private suspend fun persistIndex() {
        ioMutex.withLock {
            runCatching {
                val root = buildIndexJson()
                val temp = File(indexFile.parentFile, "${indexFile.name}.tmp")
                temp.writeText(root.toString(), Charsets.UTF_8)
                if (indexFile.exists()) indexFile.delete()
                temp.renameTo(indexFile)
            }
        }
    }

    private fun buildIndexJson(): JSONObject {
        val root = JSONObject()

        val foldersJson = JSONArray()
        _folders.value.forEach { folder ->
            foldersJson.put(
                JSONObject().apply {
                    put("uri", folder.uriString)
                    put("name", folder.displayName)
                    put("addedAt", folder.addedAtMs)
                    put("bookCount", folder.bookCount)
                }
            )
        }
        root.put("folders", foldersJson)

        val progressJson = JSONObject()
        readingProgressMap.forEach { (id, entry) ->
            progressJson.put(
                id,
                JSONObject().apply {
                    put("page", entry.currentPage)
                    put("readAt", entry.lastReadAtMs)
                    put("pageCount", entry.pageCount)
                }
            )
        }
        root.put("progress", progressJson)

        val booksJson = JSONArray()
        _books.value.forEach { b ->
            val chaptersJson = JSONArray()
            b.chapters.forEach { ch ->
                chaptersJson.put(
                    JSONObject().apply {
                        put("title", ch.title)
                        put("start", ch.startPageIndex)
                        put("count", ch.pageCount)
                    }
                )
            }
            booksJson.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("uri", b.uriString)
                    put("folderUri", b.folderUriString)
                    put("fileName", b.fileName)
                    put("displayTitle", b.displayTitle)
                    put("format", b.format.name)
                    put("size", b.fileSizeBytes)
                    put("lastModified", b.lastModifiedMs)
                    put("pageCount", b.pageCount)
                    put("coverPath", b.coverPath ?: "")
                    put("metaSeries", b.metadataSeries ?: "")
                    put("metaNumber", b.metadataNumber ?: "")
                    put("metaVolume", b.metadataVolume ?: "")
                    put("chapters", chaptersJson)
                    put("currentPage", b.currentPage)
                    put("lastReadAt", b.lastReadAtMs)
                    put("isMangaHint", b.isMangaHint)
                }
            )
        }
        root.put("books", booksJson)
        return root
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(20)
    }
}

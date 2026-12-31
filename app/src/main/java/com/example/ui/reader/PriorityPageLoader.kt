package com.example.ui.reader

import androidx.compose.runtime.mutableStateMapOf
import com.example.data.archive.ComicBookReader
import com.example.data.storage.PageBitmapCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Viewport-aware, cancellable single-flight page loader:
 * - Visible pages decode with immediate priority via [loadPage].
 * - [updateViewport] cancels stale offscreen prefetch jobs outside the active rolling window
 *   so fast flings never jam the decoder queue with invisible pages.
 * - Pre-indexes lightweight page aspect ratios in batches so unloaded placeholders never jump height.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PriorityPageLoader(
    private val bookId: String,
    private val reader: ComicBookReader,
    private val cache: PageBitmapCache
) {
    private val foregroundDispatcher = Dispatchers.IO.limitedParallelism(2)
    private val prefetchDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val metaDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + foregroundDispatcher)

    private val foregroundInFlight = ConcurrentHashMap<String, Deferred<PageBitmapCache.CachedPage?>>()
    private val prefetchJobs = ConcurrentHashMap<Int, Job>()

    /** Observable session aspect ratio map (pageIndex -> width/height) for zero-jump placeholders. */
    val aspectRatios = mutableStateMapOf<Int, Float>()

    @Volatile
    private var disposed = false

    private var ratioScanJob: Job? = null

    fun startAspectRatioScan() {
        if (ratioScanJob != null || reader.pageCount <= 0) return
        ratioScanJob = scope.launch(metaDispatcher) {
            kotlinx.coroutines.delay(180L)
            reader.scanPageAspectRatios(
                isCancelled = { disposed },
                onBatch = { batch ->
                    if (!disposed && batch.isNotEmpty()) {
                        scope.launch(Dispatchers.Main.immediate) {
                            if (!disposed) {
                                batch.forEach { (idx, ratio) ->
                                    if (!aspectRatios.containsKey(idx)) {
                                        aspectRatios[idx] = ratio
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
    }

    fun getCached(pageIndex: Int, widthPx: Int): PageBitmapCache.CachedPage? {
        return cache.get(bookId, pageIndex, widthPx)
    }

    suspend fun loadPage(pageIndex: Int, widthPx: Int): PageBitmapCache.CachedPage? {
        cache.get(bookId, pageIndex, widthPx)?.let { return it }
        val key = "${pageIndex}_$widthPx"
        val deferred = foregroundInFlight.getOrPut(key) {
            scope.async(foregroundDispatcher) {
                try {
                    cache.get(bookId, pageIndex, widthPx)?.let { return@async it }
                    val bmp = runCatching { reader.decodePage(pageIndex, widthPx) }.getOrNull()
                        ?: return@async null
                    val cached = cache.put(bookId, pageIndex, widthPx, bmp)
                    if (cached != null && !disposed) {
                        scope.launch(Dispatchers.Main.immediate) {
                            if (!disposed) {
                                aspectRatios[pageIndex] = cached.aspectRatio
                            }
                        }
                    }
                    cached
                } finally {
                    foregroundInFlight.remove(key)
                }
            }
        }
        return deferred.await()
    }

    /**
     * Keeps only prefetch jobs inside the active rolling window around [anchorPage] and cancels
     * everything scrolled far away so the decoder stays focused on pages the user will actually see.
     */
    fun updateViewport(anchorPage: Int, pageCount: Int, widthPx: Int) {
        if (disposed || pageCount <= 0) return
        val keepStart = (anchorPage - 2).coerceAtLeast(0)
        val keepEnd = (anchorPage + 4).coerceAtMost(pageCount - 1)

        // Cancel stale offscreen prefetch work immediately
        val iterator = prefetchJobs.entries.iterator()
        while (iterator.hasNext()) {
            val (idx, job) = iterator.next()
            if (idx !in keepStart..keepEnd || !job.isActive) {
                if (idx !in keepStart..keepEnd) {
                    job.cancel()
                }
                iterator.remove()
            }
        }

        // Prefetch nearest pages first (ahead of user direction before behind)
        val order = listOf(
            anchorPage + 1,
            anchorPage + 2,
            anchorPage + 3,
            anchorPage - 1,
            anchorPage + 4,
            anchorPage - 2
        )
        for (idx in order) {
            if (idx !in 0 until pageCount) continue
            if (cache.get(bookId, idx, widthPx) != null) continue
            if (foregroundInFlight.containsKey("${idx}_$widthPx")) continue
            if (prefetchJobs[idx]?.isActive == true) continue

            prefetchJobs[idx] = scope.launch(prefetchDispatcher) {
                try {
                    if (disposed) return@launch
                    if (cache.get(bookId, idx, widthPx) != null) return@launch
                    val bmp = runCatching { reader.decodePage(idx, widthPx) }.getOrNull()
                        ?: return@launch
                    val cached = cache.put(bookId, idx, widthPx, bmp)
                    if (cached != null && !disposed) {
                        scope.launch(Dispatchers.Main.immediate) {
                            if (!disposed) {
                                aspectRatios[idx] = cached.aspectRatio
                            }
                        }
                    }
                } finally {
                    prefetchJobs.remove(idx)
                }
            }
        }
    }

    fun dispose() {
        disposed = true
        ratioScanJob?.cancel()
        prefetchJobs.values.forEach { it.cancel() }
        prefetchJobs.clear()
        foregroundInFlight.clear()
        scope.cancel()
    }
}

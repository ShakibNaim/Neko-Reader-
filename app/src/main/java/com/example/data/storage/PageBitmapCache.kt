package com.example.data.storage

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Memory-safe LRU bitmap cache for instant 60/120 FPS page rendering and look-ahead prefetching.
 * Sized to ~1/8 of heap (capped at 48 MB) so large webtoon/manga chapters stay buttery without OOM.
 */
class PageBitmapCache {

    private val maxCacheBytes: Int = run {
        val maxMem = Runtime.getRuntime().maxMemory().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        (maxMem / 8).coerceIn(12 * 1024 * 1024, 48 * 1024 * 1024)
    }

    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount.coerceAtLeast(1)
        }
    }

    fun get(bookId: String, pageIndex: Int, widthBucket: Int): Bitmap? {
        return cache.get(key(bookId, pageIndex, widthBucket))?.takeIf { !it.isRecycled }
    }

    fun put(bookId: String, pageIndex: Int, widthBucket: Int, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key(bookId, pageIndex, widthBucket), bitmap)
        }
    }

    fun clear() {
        cache.evictAll()
    }

    private fun key(bookId: String, pageIndex: Int, widthBucket: Int): String {
        return "$bookId#$pageIndex@$widthBucket"
    }
}

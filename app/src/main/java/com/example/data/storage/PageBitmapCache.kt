package com.example.data.storage

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Memory-safe LRU bitmap cache storing compact RGB_565 bitmaps alongside their cached
 * Compose [ImageBitmap] wrappers so scrolling back and forth is instantaneous with zero allocation.
 * Sized to ~1/6 of heap (clamped between 16 MB and 64 MB) so long chapters stay warm without OOM.
 */
class PageBitmapCache {

    class CachedPage(
        val bitmap: Bitmap,
        val imageBitmap: ImageBitmap,
        val aspectRatio: Float
    )

    private val maxCacheBytes: Int = run {
        val maxMem = Runtime.getRuntime().maxMemory().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        (maxMem / 6).coerceIn(16 * 1024 * 1024, 64 * 1024 * 1024)
    }

    private val cache = object : LruCache<String, CachedPage>(maxCacheBytes) {
        override fun sizeOf(key: String, value: CachedPage): Int {
            return value.bitmap.byteCount.coerceAtLeast(1)
        }
    }

    fun get(bookId: String, pageIndex: Int, widthBucket: Int): CachedPage? {
        return cache.get(key(bookId, pageIndex, widthBucket))?.takeIf { !it.bitmap.isRecycled }
    }

    fun put(bookId: String, pageIndex: Int, widthBucket: Int, bitmap: Bitmap): CachedPage? {
        if (bitmap.isRecycled || bitmap.height <= 0) return null
        val ratio = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.25f, 3.0f)
        val entry = CachedPage(
            bitmap = bitmap,
            imageBitmap = bitmap.asImageBitmap(),
            aspectRatio = ratio
        )
        cache.put(key(bookId, pageIndex, widthBucket), entry)
        return entry
    }

    fun clear() {
        cache.evictAll()
    }

    private fun key(bookId: String, pageIndex: Int, widthBucket: Int): String {
        return "$bookId#$pageIndex@$widthBucket"
    }
}

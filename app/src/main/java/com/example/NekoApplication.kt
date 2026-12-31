package com.example

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache

/**
 * Global Application configuring a lightweight, zero-jank Coil ImageLoader
 * tuned for silky 60/120 FPS comic cover grid flings.
 * Covers are already compressed local WebP files on disk, so skipping Coil's redundant
 * secondary DiskCache removes journal I/O overhead during fast scrolling.
 */
class NekoApplication : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.24)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowHardware(true)
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
}

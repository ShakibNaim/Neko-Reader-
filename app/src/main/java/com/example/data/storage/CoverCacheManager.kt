package com.example.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import com.example.data.archive.ComicBookReader
import com.example.data.model.ComicBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Extracts only the first page/cover on background IO coroutines with bounded concurrency,
 * downsamples to ~420px width, and caches compressed WebP thumbnails in cacheDir for fast Coil scrolling.
 */
class CoverCacheManager(private val context: Context) {

    private val coversDir: File by lazy {
        File(context.cacheDir, "covers_webp").apply { mkdirs() }
    }

    // Limit concurrent archive cover extractions so memory stays low on older devices
    private val extractionSemaphore = Semaphore(permits = 2)

    fun coverFileFor(bookId: String, lastModifiedMs: Long): File {
        val key = sha1("${bookId}_$lastModifiedMs")
        return File(coversDir, "$key.webp")
    }

    fun existingCoverPath(bookId: String, lastModifiedMs: Long): String? {
        val file = coverFileFor(bookId, lastModifiedMs)
        return if (file.exists() && file.length() > 128L) file.absolutePath else null
    }

    suspend fun extractMetadataAndCover(
        book: ComicBook,
        targetWidthPx: Int = DEFAULT_COVER_WIDTH_PX
    ): ExtractedBookInfo = withContext(Dispatchers.IO) {
        extractionSemaphore.withPermit {
            val outFile = coverFileFor(book.id, book.lastModifiedMs)
            val alreadyCached = outFile.exists() && outFile.length() > 128L
            if (alreadyCached && book.pageCount > 0) {
                return@withPermit ExtractedBookInfo(
                    coverPath = outFile.absolutePath,
                    pageCount = book.pageCount,
                    chapters = book.chapters,
                    metadataSeries = book.metadataSeries,
                    metadataNumber = book.metadataNumber,
                    metadataVolume = book.metadataVolume,
                    isMangaHint = book.isMangaHint
                )
            }

            runCatching {
                val uri = Uri.parse(book.uriString)
                ComicBookReader.open(context, uri, book.format).use { reader ->
                    if (!alreadyCached && reader.pageCount > 0) {
                        val rawBitmap = reader.decodePage(0, targetWidthPx)
                        if (rawBitmap != null) {
                            val resized = downscaleToWidth(rawBitmap, targetWidthPx)
                            saveAsWebP(resized, outFile)
                            if (resized !== rawBitmap) rawBitmap.recycle()
                            resized.recycle()
                        }
                    }
                    ExtractedBookInfo(
                        coverPath = if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else null,
                        pageCount = reader.pageCount,
                        chapters = reader.chapters,
                        metadataSeries = reader.metadata?.series,
                        metadataNumber = reader.metadata?.number,
                        metadataVolume = reader.metadata?.volume,
                        isMangaHint = reader.metadata?.isMangaRtl ?: false
                    )
                }
            }.getOrElse {
                ExtractedBookInfo(
                    coverPath = if (outFile.exists()) outFile.absolutePath else null,
                    pageCount = book.pageCount,
                    chapters = book.chapters,
                    metadataSeries = book.metadataSeries,
                    metadataNumber = book.metadataNumber,
                    metadataVolume = book.metadataVolume,
                    isMangaHint = book.isMangaHint
                )
            }
        }
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        coversDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun downscaleToWidth(source: Bitmap, targetWidth: Int): Bitmap {
        if (source.width <= targetWidth) return source
        val ratio = targetWidth.toFloat() / source.width.toFloat()
        val targetHeight = max(1, (source.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
    }

    private fun saveAsWebP(bitmap: Bitmap, dest: File) {
        val temp = File(dest.parentFile, "${dest.name}.tmp")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        FileOutputStream(temp).use { fos ->
            bitmap.compress(format, 80, fos)
            fos.flush()
        }
        if (temp.exists() && temp.length() > 0L) {
            if (dest.exists()) dest.delete()
            temp.renameTo(dest)
        } else {
            temp.delete()
        }
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(20)
    }

    data class ExtractedBookInfo(
        val coverPath: String?,
        val pageCount: Int,
        val chapters: List<com.example.data.model.ComicChapter>,
        val metadataSeries: String?,
        val metadataNumber: String?,
        val metadataVolume: String? = null,
        val isMangaHint: Boolean
    )

    companion object {
        const val DEFAULT_COVER_WIDTH_PX = 420
    }
}

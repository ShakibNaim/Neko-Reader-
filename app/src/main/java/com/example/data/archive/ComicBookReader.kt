package com.example.data.archive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.data.model.BookFormat
import com.example.data.model.ComicChapter
import com.example.data.model.ComicMetadata
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Unified, lightweight closeable reader for CBZ/ZIP, PDF, CBT/TAR, CB7/7Z, and CBR/RAR4.
 * Provides instant random-access page decoding scaled to target width without OutOfMemoryErrors.
 */
class ComicBookReader private constructor(
    val format: BookFormat,
    val pageCount: Int,
    val chapters: List<ComicChapter>,
    val metadata: ComicMetadata?,
    private val backend: Backend
) : Closeable {

    private sealed interface Backend : Closeable {
        data class Zip(
            val pfd: ParcelFileDescriptor,
            val archive: SeekableZipArchive,
            val imageEntries: List<String>
        ) : Backend {
            override fun close() {
                runCatching { archive.close() }
                runCatching { pfd.close() }
            }
        }

        data class Tar(
            val pfd: ParcelFileDescriptor,
            val archive: SeekableTarArchive,
            val imageEntries: List<String>
        ) : Backend {
            override fun close() {
                runCatching { archive.close() }
                runCatching { pfd.close() }
            }
        }

        data class Pdf(
            val pfd: ParcelFileDescriptor,
            val renderer: PdfRenderer
        ) : Backend {
            override fun close() {
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }

        data class SevenZ(
            val pfd: ParcelFileDescriptor,
            val sevenZ: SevenZFile,
            val imageEntries: List<String>,
            val entryCache: MutableMap<String, ByteArray> = HashMap()
        ) : Backend {
            override fun close() {
                entryCache.clear()
                runCatching { sevenZ.close() }
                runCatching { pfd.close() }
            }
        }

        data class Rar(
            val pfd: ParcelFileDescriptor,
            val archive: Archive,
            val imageHeaders: List<FileHeader>
        ) : Backend {
            override fun close() {
                runCatching { archive.close() }
                runCatching { pfd.close() }
            }
        }
    }

    /**
     * Decodes a single page scaled cleanly to [targetWidthPx] so scrolling stays smooth at 60/120 FPS
     * without blowing memory limits.
     */
    fun decodePage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        if (pageIndex !in 0 until pageCount) return null
        val safeWidth = targetWidthPx.coerceIn(240, 2200)

        return when (val b = backend) {
            is Backend.Pdf -> decodePdfPage(b.renderer, pageIndex, safeWidth)
            is Backend.Zip -> {
                val bytes = b.archive.getEntryBytes(b.imageEntries[pageIndex])
                decodeSampledBitmap(bytes, safeWidth)
            }
            is Backend.Tar -> {
                val bytes = b.archive.getEntryBytes(b.imageEntries[pageIndex])
                decodeSampledBitmap(bytes, safeWidth)
            }
            is Backend.SevenZ -> {
                val bytes = readSevenZEntryBytes(b, b.imageEntries[pageIndex]) ?: return null
                decodeSampledBitmap(bytes, safeWidth)
            }
            is Backend.Rar -> {
                val header = b.imageHeaders[pageIndex]
                val out = ByteArrayOutputStream()
                synchronized(b.archive) {
                    b.archive.extractFile(header, out)
                }
                decodeSampledBitmap(out.toByteArray(), safeWidth)
            }
        }
    }

    /**
     * Returns raw aspect ratio (width / height) of a PDF page when available without full decode.
     */
    fun getPageAspectRatio(pageIndex: Int): Float? {
        val b = backend as? Backend.Pdf ?: return null
        if (pageIndex !in 0 until pageCount) return null
        return synchronized(b.renderer) {
            b.renderer.openPage(pageIndex).use { page ->
                if (page.height > 0) page.width.toFloat() / page.height.toFloat() else null
            }
        }
    }

    private fun decodePdfPage(renderer: PdfRenderer, pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return synchronized(renderer) {
            renderer.openPage(pageIndex).use { page ->
                val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.45f
                val outWidth = targetWidthPx
                val outHeight = (outWidth * aspect).roundToInt().coerceIn(240, 4200)
                val bitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                // White canvas so transparent PDF pages render crisply in Dark & AMOLED modes
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    private fun readSevenZEntryBytes(backend: Backend.SevenZ, targetName: String): ByteArray? {
        synchronized(backend.sevenZ) {
            backend.entryCache.remove(targetName)?.let { return it }
            // Keep cache bounded (~24MB max for 7Z prefetch safety)
            if (backend.entryCache.size > 6) {
                backend.entryCache.clear()
            }
            var entry = backend.sevenZ.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && ChapterDetector.isImageEntry(entry.name)) {
                    val out = ByteArrayOutputStream(entry.size.toInt().coerceIn(1024, 4 * 1024 * 1024))
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = backend.sevenZ.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    val bytes = out.toByteArray()
                    if (entry.name == targetName) {
                        return bytes
                    }
                    // Keep upcoming bytes warm briefly in case entries are requested out of solid order
                    if (backend.entryCache.size < 4) {
                        backend.entryCache[entry.name] = bytes
                    }
                }
                entry = backend.sevenZ.nextEntry
            }
            return backend.entryCache.remove(targetName)
        }
    }

    override fun close() {
        backend.close()
    }

    companion object {
        fun open(context: Context, uri: Uri, format: BookFormat): ComicBookReader {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IOException("Cannot open file descriptor for $uri")

            try {
                return when (format) {
                    BookFormat.CBZ -> openZip(pfd)
                    BookFormat.PDF -> openPdf(pfd)
                    BookFormat.CBT -> openTar(pfd)
                    BookFormat.CB7 -> openSevenZ(pfd)
                    BookFormat.CBR -> openRar(pfd)
                }
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
        }

        private fun openZip(pfd: ParcelFileDescriptor): ComicBookReader {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val zip = SeekableZipArchive(channel)
            val allNames = zip.entries.map { it.name }
            val imageEntries = ChapterDetector.sortEntries(allNames.filter { ChapterDetector.isImageEntry(it) })
            val comicInfoName = allNames.firstOrNull { ChapterDetector.isComicInfoEntry(it) }
            val metadata = comicInfoName?.let {
                runCatching { ComicInfoParser.parse(zip.getEntryBytes(it)) }.getOrNull()
            }
            val chapters = ChapterDetector.detectChapters(imageEntries)
            return ComicBookReader(
                format = BookFormat.CBZ,
                pageCount = imageEntries.size,
                chapters = chapters,
                metadata = metadata,
                backend = Backend.Zip(pfd, zip, imageEntries)
            )
        }

        private fun openTar(pfd: ParcelFileDescriptor): ComicBookReader {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val tar = SeekableTarArchive(channel)
            val allNames = tar.entries.map { it.name }
            val imageEntries = ChapterDetector.sortEntries(allNames.filter { ChapterDetector.isImageEntry(it) })
            val comicInfoName = allNames.firstOrNull { ChapterDetector.isComicInfoEntry(it) }
            val metadata = comicInfoName?.let {
                runCatching { ComicInfoParser.parse(tar.getEntryBytes(it)) }.getOrNull()
            }
            val chapters = ChapterDetector.detectChapters(imageEntries)
            return ComicBookReader(
                format = BookFormat.CBT,
                pageCount = imageEntries.size,
                chapters = chapters,
                metadata = metadata,
                backend = Backend.Tar(pfd, tar, imageEntries)
            )
        }

        private fun openPdf(pfd: ParcelFileDescriptor): ComicBookReader {
            val renderer = PdfRenderer(pfd)
            return ComicBookReader(
                format = BookFormat.PDF,
                pageCount = renderer.pageCount,
                chapters = emptyList(),
                metadata = null,
                backend = Backend.Pdf(pfd, renderer)
            )
        }

        private fun openSevenZ(pfd: ParcelFileDescriptor): ComicBookReader {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val sevenZ = SevenZFile.builder().setSeekableByteChannel(channel).get()
            val allNames = sevenZ.entries.filter { !it.isDirectory }.map { it.name }
            val imageEntries = ChapterDetector.sortEntries(allNames.filter { ChapterDetector.isImageEntry(it) })
            val chapters = ChapterDetector.detectChapters(imageEntries)
            return ComicBookReader(
                format = BookFormat.CB7,
                pageCount = imageEntries.size,
                chapters = chapters,
                metadata = null,
                backend = Backend.SevenZ(pfd, sevenZ, imageEntries)
            )
        }

        private fun openRar(pfd: ParcelFileDescriptor): ComicBookReader {
            val fis = FileInputStream(pfd.fileDescriptor)
            // Detect RAR5 magic header early (52 61 72 21 1A 07 01 00) so user gets a clear error
            val sig = ByteArray(8)
            val channel = fis.channel
            channel.position(0)
            val read = channel.read(ByteBuffer.wrap(sig))
            if (read == 8 &&
                sig[0] == 0x52.toByte() && sig[1] == 0x61.toByte() &&
                sig[2] == 0x72.toByte() && sig[3] == 0x21.toByte() &&
                sig[4] == 0x1A.toByte() && sig[5] == 0x07.toByte() &&
                sig[6] == 0x01.toByte() && sig[7] == 0x00.toByte()
            ) {
                throw IOException("RAR5 archives aren't supported in the lightweight codec. Convert to CBZ or RAR4.")
            }
            channel.position(0)
            val archive = Archive(fis)
            val headers = archive.fileHeaders.filter { !it.isDirectory }
            val sortedHeaders = headers
                .filter { ChapterDetector.isImageEntry(it.fileName) }
                .sortedWith { a, b ->
                    com.example.domain.SmartSeriesEngine.compareNaturalStrings(a.fileName, b.fileName)
                }
            val comicInfoHeader = headers.firstOrNull { ChapterDetector.isComicInfoEntry(it.fileName) }
            val metadata = comicInfoHeader?.let { hdr ->
                runCatching {
                    val out = ByteArrayOutputStream()
                    archive.extractFile(hdr, out)
                    ComicInfoParser.parse(out.toByteArray())
                }.getOrNull()
            }
            val chapters = ChapterDetector.detectChapters(sortedHeaders.map { it.fileName })
            return ComicBookReader(
                format = BookFormat.CBR,
                pageCount = sortedHeaders.size,
                chapters = chapters,
                metadata = metadata,
                backend = Backend.Rar(pfd, archive, sortedHeaders)
            )
        }

        /**
         * Fast two-pass sampled Bitmap decoder that targets [targetWidthPx] to stay lean in RAM
         * while preserving crisp manga ink and halftone clarity.
         */
        fun decodeSampledBitmap(bytes: ByteArray, targetWidthPx: Int): Bitmap? {
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sampleSize = 1
            while (srcW / (sampleSize * 2) >= targetWidthPx) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: return null

            // Scale down smoothly if still significantly wider than target
            return if (decoded.width > (targetWidthPx * 1.35f)) {
                val ratio = targetWidthPx.toFloat() / decoded.width.toFloat()
                val newH = max(1, (decoded.height * ratio).roundToInt())
                val scaled = Bitmap.createScaledBitmap(decoded, targetWidthPx, newH, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } else {
                decoded
            }
        }
    }
}

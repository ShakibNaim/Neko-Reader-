package com.example.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import com.example.data.model.BookFormat
import com.example.data.model.ComicBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a small set of real, valid local .cbz archive files (with ComicInfo.xml,
 * chapter subfolder paths, and crisp illustrated comic pages) when the user taps
 * "Create Demo CBZ Shelf". Uses the exact SmartSeriesEngine showcase titles:
 * Midsummer 1, Midsummer 2, Parody: Midsummer 1-2, and Overnight.
 */
object SampleShelfGenerator {

    private data class SampleSpec(
        val fileName: String,
        val seriesTag: String,
        val numberTag: String,
        val accentStart: Int,
        val accentEnd: Int,
        val bgDark: Int,
        val chapterNames: List<String>,
        val pagesPerChapter: Int,
        val isMangaRtl: Boolean,
        val subtitle: String,
        val isParody: Boolean = false
    )

    private val specs = listOf(
        SampleSpec(
            fileName = "Overnight.cbz",
            seriesTag = "Overnight",
            numberTag = "1",
            accentStart = Color.parseColor("#6366F1"),
            accentEnd = Color.parseColor("#38BDF8"),
            bgDark = Color.parseColor("#0D1224"),
            chapterNames = listOf("Act 01 - Midnight Signal", "Act 02 - Last Train"),
            pagesPerChapter = 3,
            isMangaRtl = false,
            subtitle = "Standalone neon noir one-shot"
        ),
        SampleSpec(
            fileName = "Parody_ Midsummer 1-2.cbz",
            seriesTag = "Parody: Midsummer",
            numberTag = "1-2",
            accentStart = Color.parseColor("#F59E0B"),
            accentEnd = Color.parseColor("#F43F5E"),
            bgDark = Color.parseColor("#231214"),
            chapterNames = listOf("Omk 01 - Beach Chaos", "Omk 02 - Festival Bloopers"),
            pagesPerChapter = 3,
            isMangaRtl = true,
            subtitle = "Bonus gag anthology • 4-koma strips",
            isParody = true
        ),
        SampleSpec(
            fileName = "Midsummer 2.cbz",
            seriesTag = "Midsummer",
            numberTag = "2",
            accentStart = Color.parseColor("#14B8A6"),
            accentEnd = Color.parseColor("#38BDF8"),
            bgDark = Color.parseColor("#0A1F24"),
            chapterNames = listOf("Ch 04 - Cicada Echo", "Ch 05 - Harbor Glow", "Ch 06 - Paper Lanterns"),
            pagesPerChapter = 3,
            isMangaRtl = true,
            subtitle = "Volume 2 • Summer Horizon Arc"
        ),
        SampleSpec(
            fileName = "Midsummer 1.cbz",
            seriesTag = "Midsummer",
            numberTag = "1",
            accentStart = Color.parseColor("#38BDF8"),
            accentEnd = Color.parseColor("#818CF8"),
            bgDark = Color.parseColor("#0B1629"),
            chapterNames = listOf("Ch 01 - First Breeze", "Ch 02 - Rooftop Cloud", "Ch 03 - Dusk Tide"),
            pagesPerChapter = 3,
            isMangaRtl = true,
            subtitle = "Volume 1 • Opening Chapters"
        )
    )

    suspend fun createDemoCbzShelf(context: Context): List<ComicBook> = withContext(Dispatchers.IO) {
        val sampleDir = File(context.filesDir, "demo_shelf").apply { mkdirs() }
        val books = ArrayList<ComicBook>(specs.size)

        specs.forEachIndexed { idx, spec ->
            // Write valid filename without illegal colon characters on filesystem, preserving title
            val safeFileName = spec.fileName.replace(':', '_')
            val outFile = File(sampleDir, safeFileName)
            if (!outFile.exists() || outFile.length() < 512L) {
                writeSampleCbz(outFile, spec)
            }
            val displayTitle = spec.fileName.removeSuffix(".cbz")
            books.add(
                ComicBook(
                    id = "demo_${safeFileName.lowercase()}",
                    uriString = Uri.fromFile(outFile).toString(),
                    folderUriString = "demo://shelf",
                    fileName = spec.fileName,
                    displayTitle = displayTitle,
                    format = BookFormat.CBZ,
                    fileSizeBytes = outFile.length(),
                    lastModifiedMs = outFile.lastModified(),
                    metadataSeries = spec.seriesTag,
                    metadataNumber = spec.numberTag,
                    isMangaHint = spec.isMangaRtl,
                    isSamplePreview = true
                )
            )
        }
        books
    }

    private fun writeSampleCbz(dest: File, spec: SampleSpec) {
        val temp = File(dest.parentFile, "${dest.name}.tmp")
        ZipOutputStream(FileOutputStream(temp)).use { zos ->
            // 1. Add real ComicInfo.xml
            val xml = """
                <?xml version="1.0" encoding="utf-8"?>
                <ComicInfo>
                  <Series>${spec.seriesTag}</Series>
                  <Number>${spec.numberTag}</Number>
                  <Title>${spec.fileName.removeSuffix(".cbz")}</Title>
                  <Manga>${if (spec.isMangaRtl) "YesAndRightToLeft" else "No"}</Manga>
                </ComicInfo>
            """.trimIndent().toByteArray(Charsets.UTF_8)
            putStoredEntry(zos, "ComicInfo.xml", xml)

            // 2. Add real JPEG comic pages grouped into chapter subfolders
            var globalPage = 1
            val totalPages = spec.chapterNames.size * spec.pagesPerChapter
            spec.chapterNames.forEachIndexed { chIdx, chapterName ->
                for (p in 1..spec.pagesPerChapter) {
                    val bitmap = renderComicPage(
                        spec = spec,
                        chapterName = chapterName,
                        chapterIndex = chIdx + 1,
                        chapterCount = spec.chapterNames.size,
                        pageNumber = globalPage,
                        totalPages = totalPages,
                        isCover = globalPage == 1
                    )
                    val baos = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 86, baos)
                    bitmap.recycle()
                    val entryPath = "$chapterName/${"%03d".format(globalPage)}.jpg"
                    putStoredEntry(zos, entryPath, baos.toByteArray())
                    globalPage++
                }
            }
        }
        if (dest.exists()) dest.delete()
        temp.renameTo(dest)
    }

    private fun putStoredEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            val crc = CRC32().apply { update(data) }
            this.crc = crc.value
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun renderComicPage(
        spec: SampleSpec,
        chapterName: String,
        chapterIndex: Int,
        chapterCount: Int,
        pageNumber: Int,
        totalPages: Int,
        isCover: Boolean
    ): Bitmap {
        val w = 720
        val h = 1060
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Background gradient
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            spec.bgDark, Color.BLACK, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        if (isCover) {
            // Bold geometric manga cover art
            paint.shader = LinearGradient(
                0f, 80f, w.toFloat(), h * 0.72f,
                spec.accentStart, spec.accentEnd, Shader.TileMode.CLAMP
            )
            paint.alpha = 230
            c.drawCircle(w * 0.62f, h * 0.38f, 250f, paint)
            paint.shader = null
            paint.alpha = 40
            paint.color = Color.WHITE
            c.drawCircle(w * 0.25f, h * 0.24f, 120f, paint)

            // Stylized diagonal speedlines / comic panels
            paint.alpha = 28
            paint.color = Color.WHITE
            paint.strokeWidth = 3f
            for (i in 0..10) {
                c.drawLine(0f, i * 95f, w.toFloat(), i * 95f - 180f, paint)
            }

            // Frameless editorial cover block
            paint.alpha = 255
            paint.color = Color.parseColor("#CC0A0E17")
            c.drawRoundRect(RectF(42f, 590f, w - 42f, h - 54f), 34f, 34f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            paint.color = spec.accentStart
            c.drawRoundRect(RectF(42f, 590f, w - 42f, h - 54f), 34f, 34f, paint)
            paint.style = Paint.Style.FILL

            // Issue tag
            paint.color = spec.accentEnd
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            val tag = if (spec.isParody) "SPIN-OFF • ${spec.numberTag}" else "VOL. ${spec.numberTag}"
            c.drawText(tag, 78f, 658f, paint)

            // Title
            paint.color = Color.WHITE
            paint.textSize = if (spec.fileName.length > 18) 54f else 68f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val title = spec.fileName.removeSuffix(".cbz")
            if (title.contains(": ")) {
                val parts = title.split(": ", limit = 2)
                paint.textSize = 44f
                paint.color = spec.accentStart
                c.drawText(parts[0].uppercase(), 78f, 728f, paint)
                paint.color = Color.WHITE
                paint.textSize = 58f
                c.drawText(parts[1], 78f, 796f, paint)
            } else {
                c.drawText(title, 78f, 748f, paint)
            }

            // Subtitle
            paint.color = Color.parseColor("#CBD5E1")
            paint.textSize = 28f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            c.drawText(spec.subtitle, 78f, 862f, paint)

            // Bottom meta strip
            paint.color = Color.parseColor("#94A3B8")
            paint.textSize = 22f
            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            c.drawText("${spec.chapterNames.size} CHAPTERS  •  $totalPages PAGES  •  CBZ", 78f, 945f, paint)

            // Horizon line accent
            paint.color = spec.accentStart
            c.drawRoundRect(RectF(78f, 968f, 260f, 976f), 4f, 4f, paint)
        } else {
            // Crisp multi-panel interior comic page
            paint.color = Color.parseColor("#F8FAFC")
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                style = Paint.Style.STROKE
                strokeWidth = 6f
            }

            // Top wide cinematic panel
            val p1 = RectF(44f, 70f, w - 44f, 410f)
            paint.shader = LinearGradient(p1.left, p1.top, p1.right, p1.bottom, spec.accentStart, spec.bgDark, Shader.TileMode.CLAMP)
            c.drawRect(p1, paint)
            paint.shader = null
            c.drawRect(p1, borderPaint)

            // Subtle sun/moon motif inside panel 1
            paint.color = Color.WHITE
            paint.alpha = 210
            c.drawCircle(p1.left + 120f + (pageNumber * 28f % 360f), p1.top + 115f, 44f, paint)
            paint.alpha = 255

            // Speech bubble in panel 1
            val bubble = RectF(p1.right - 290f, p1.top + 48f, p1.right - 28f, p1.top + 148f)
            paint.color = Color.WHITE
            c.drawOval(bubble, paint)
            c.drawOval(bubble, Paint(borderPaint).apply { strokeWidth = 3f })
            paint.color = Color.parseColor("#0F172A")
            paint.textSize = 23f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            c.drawText(chapterName.substringBefore(" -"), bubble.left + 40f, bubble.centerY() + 8f, paint)

            // Middle split panels
            val p2 = RectF(44f, 434f, 348f, 720f)
            val p3 = RectF(372f, 434f, w - 44f, 720f)
            paint.color = Color.parseColor("#E2E8F0")
            c.drawRect(p2, paint)
            c.drawRect(p2, borderPaint)

            paint.color = spec.accentEnd
            paint.alpha = 70
            c.drawRect(p3, paint)
            paint.alpha = 255
            c.drawRect(p3, borderPaint)

            // Diagonal halftone slash in p2
            val path = Path().apply {
                moveTo(p2.left, p2.bottom)
                lineTo(p2.right, p2.top + 80f)
                lineTo(p2.right, p2.bottom)
                close()
            }
            paint.color = spec.bgDark
            c.drawPath(path, paint)

            paint.color = Color.parseColor("#0F172A")
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            c.drawText("Ch $chapterIndex / $chapterCount", p3.left + 28f, p3.top + 120f, paint)
            paint.textSize = 22f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            c.drawText("Page $pageNumber of $totalPages", p3.left + 28f, p3.top + 162f, paint)
            c.drawText("Pinch or double-tap", p3.left + 28f, p3.top + 208f, paint)
            c.drawText("to zoom smoothly.", p3.left + 28f, p3.top + 238f, paint)

            // Bottom dramatic panel
            val p4 = RectF(44f, 744f, w - 44f, 976f)
            paint.color = spec.bgDark
            c.drawRect(p4, paint)
            c.drawRect(p4, borderPaint)
            paint.color = Color.WHITE
            paint.textSize = 34f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            c.drawText(chapterName, p4.left + 32f, p4.top + 88f, paint)
            paint.color = spec.accentStart
            paint.textSize = 22f
            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            c.drawText(
                if (spec.isParody) "DERIVATIVE ENTRY • CLUSTERED WITH MIDSUMMER"
                else "NEKO READER • SEEKABLE CBZ STREAM",
                p4.left + 32f,
                p4.top + 144f,
                paint
            )

            // Subtle running footer page indicator
            paint.color = Color.parseColor("#475569")
            paint.textSize = 20f
            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            c.drawText("${spec.fileName.removeSuffix(".cbz")}  •  $pageNumber / $totalPages", 44f, 1020f, paint)
        }

        return bmp
    }
}

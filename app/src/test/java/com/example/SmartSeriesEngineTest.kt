package com.example

import com.example.data.archive.ChapterDetector
import com.example.data.model.BookFormat
import com.example.data.model.ComicBook
import com.example.domain.SmartSeriesEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSeriesEngineTest {

    private fun book(id: String, title: String, metaSeries: String? = null, metaNumber: String? = null): ComicBook {
        return ComicBook(
            id = id,
            uriString = "file:///tmp/$id.cbz",
            folderUriString = "file:///tmp",
            fileName = "$title.cbz",
            displayTitle = title,
            format = BookFormat.CBZ,
            fileSizeBytes = 1024L,
            lastModifiedMs = 1000L,
            metadataSeries = metaSeries,
            metadataNumber = metaNumber
        )
    }

    @Test
    fun `prompt critical case - parody stays clustered immediately after main series`() {
        val input = listOf(
            book("4", "Overnight"),
            book("3", "Parody: Midsummer 1-2"),
            book("2", "Midsummer 2"),
            book("1", "Midsummer 1")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)

        assertEquals(
            listOf("Midsummer 1", "Midsummer 2", "Parody: Midsummer 1-2", "Overnight"),
            sorted.map { it.displayTitle }
        )
        assertFalse(sorted[0].isDerivative)
        assertFalse(sorted[1].isDerivative)
        assertTrue(sorted[2].isDerivative)
        assertEquals("midsummer", sorted[2].seriesCluster)
        assertFalse(sorted[3].isDerivative)
    }

    @Test
    fun `natural numeric sorting puts volume 2 before volume 10 and handles decimals`() {
        val input = listOf(
            book("10.5", "Aria Ch. 10.5"),
            book("10", "Aria Vol. 10"),
            book("2", "Aria Vol. 02"),
            book("1", "Aria #1")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf("Aria #1", "Aria Vol. 02", "Aria Vol. 10", "Aria Ch. 10.5"),
            sorted.map { it.displayTitle }
        )
    }

    @Test
    fun `bracketed and suffix derivative forms cluster with main series`() {
        val input = listOf(
            book("z", "Zeta 1"),
            book("s1", "[Side Story] Midsummer 3"),
            book("s2", "Midsummer: Gaiden"),
            book("s3", "Omake: Midsummer 1"),
            book("m1", "Midsummer 1"),
            book("m2", "Midsummer 2")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf(
                "Midsummer 1",
                "Midsummer 2",
                "Midsummer: Gaiden",
                "Omake: Midsummer 1",
                "[Side Story] Midsummer 3",
                "Zeta 1"
            ),
            sorted.map { it.displayTitle }
        )
        assertTrue(sorted[2].isDerivative)
        assertTrue(sorted[3].isDerivative)
        assertTrue(sorted[4].isDerivative)
        assertEquals("midsummer", sorted[2].seriesCluster)
        assertEquals("midsummer", sorted[3].seriesCluster)
        assertEquals("midsummer", sorted[4].seriesCluster)
    }

    @Test
    fun `cleanDisplayTitle strips extensions and normalizes underscores and whitespace`() {
        assertEquals(
            "My Favorite Manga 01",
            SmartSeriesEngine.cleanDisplayTitle("  My_Favorite__Manga_01.cbz ")
        )
        assertEquals(
            "Vol 10.5 Special",
            SmartSeriesEngine.cleanDisplayTitle("Vol_10.5_Special.pdf")
        )
    }

    @Test
    fun `chapter detector strips shared root and groups subfolders cleanly`() {
        val paths = ChapterDetector.sortEntries(
            listOf(
                "Midsummer/Ch 02/002.jpg",
                "Midsummer/Ch 01/002.jpg",
                "Midsummer/Ch 01/001.jpg",
                "Midsummer/Ch 02/001.jpg",
                "Midsummer/Ch 10/001.jpg"
            )
        )
        val chapters = ChapterDetector.detectChapters(paths)
        assertEquals(3, chapters.size)
        assertEquals("Ch 01", chapters[0].title)
        assertEquals(0, chapters[0].startPageIndex)
        assertEquals(2, chapters[0].pageCount)
        assertEquals("Ch 02", chapters[1].title)
        assertEquals(2, chapters[1].startPageIndex)
        assertEquals("Ch 10", chapters[2].title)
        assertEquals(4, chapters[2].startPageIndex)
    }

    @Test
    fun `book chapter helper reports exact current chapter and total chapters`() {
        val paths = listOf("Ch1/1.jpg", "Ch1/2.jpg", "Ch2/1.jpg", "Ch2/2.jpg", "Ch3/1.jpg")
        val chapters = ChapterDetector.detectChapters(paths)
        val b = book("b1", "Test").copy(pageCount = 5, chapters = chapters)
        assertEquals(1 to 3, b.chapterForPage(0))
        assertEquals(1 to 3, b.chapterForPage(1))
        assertEquals(2 to 3, b.chapterForPage(2))
        assertEquals(3 to 3, b.chapterForPage(4))
    }
}

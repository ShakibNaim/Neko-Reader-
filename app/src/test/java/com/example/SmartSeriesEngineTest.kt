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

    @Test
    fun `leading articles are ignored when enabled and respected when disabled`() {
        val input = listOf(
            book("1", "The Boys 1"),
            book("2", "A Silent Voice 1"),
            book("3", "Berserk 1"),
            book("4", "Aria 1")
        )

        val ignored = SmartSeriesEngine.sortAlphaNatural(input, ignoreArticles = true)
        assertEquals(
            listOf("Aria 1", "Berserk 1", "The Boys 1", "A Silent Voice 1"),
            ignored.map { it.displayTitle }
        )

        val kept = SmartSeriesEngine.sortAlphaNatural(input, ignoreArticles = false)
        assertEquals(
            listOf("A Silent Voice 1", "Aria 1", "Berserk 1", "The Boys 1"),
            kept.map { it.displayTitle }
        )
    }

    @Test
    fun `scanlation brackets digital tags and years do not break alpha or numeric sort`() {
        val input = listOf(
            book("2", "[Group] Aria v02 (Digital)"),
            book("10", "Aria v10 [Scan]"),
            book("1", "Aria v1 (2020)")
        )

        val alpha = SmartSeriesEngine.sortAlphaNatural(input, ignoreArticles = true)
        assertEquals(
            listOf("Aria v1 (2020)", "[Group] Aria v02 (Digital)", "Aria v10 [Scan]"),
            alpha.map { it.displayTitle }
        )

        val smart = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf("Aria v1 (2020)", "[Group] Aria v02 (Digital)", "Aria v10 [Scan]"),
            smart.map { it.displayTitle }
        )
        assertEquals(listOf(2020, null, null), listOf(smart[0].yearHint, smart[1].yearHint, smart[2].yearHint))
    }

    @Test
    fun `decimal minor segments sort 9_2 before 9_5 before 9_11 before 10`() {
        val input = listOf(
            book("911", "Aria Ch. 9.11"),
            book("10", "Aria Ch. 10"),
            book("92", "Aria Ch. 9.2"),
            book("95", "Aria Ch. 9.5")
        )

        val smart = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf("Aria Ch. 9.2", "Aria Ch. 9.5", "Aria Ch. 9.11", "Aria Ch. 10"),
            smart.map { it.displayTitle }
        )
    }

    @Test
    fun `letter suffixes sort 5 before 5a before 5b before 6`() {
        val input = listOf(
            book("6", "Aria Ch. 6"),
            book("5b", "Aria Ch. 5b"),
            book("5a", "Aria Ch. 5a"),
            book("5", "Aria Ch. 5")
        )

        val smart = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf("Aria Ch. 5", "Aria Ch. 5a", "Aria Ch. 5b", "Aria Ch. 6"),
            smart.map { it.displayTitle }
        )
    }

    @Test
    fun `roman numerals sort numerically without corrupting I Am a Hero`() {
        val input = listOf(
            book("9", "Final Fantasy IX"),
            book("4", "Final Fantasy IV"),
            book("2", "Final Fantasy II"),
            book("h", "I Am a Hero 1")
        )

        val smart = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf("Final Fantasy II", "Final Fantasy IV", "Final Fantasy IX", "I Am a Hero 1"),
            smart.map { it.displayTitle }
        )

        val alpha = SmartSeriesEngine.sortAlphaNatural(input)
        assertEquals(
            listOf("Final Fantasy II", "Final Fantasy IV", "Final Fantasy IX", "I Am a Hero 1"),
            alpha.map { it.displayTitle }
        )
    }

    @Test
    fun `short root titles never swallow unrelated series or falsely flag Dark Side`() {
        val input = listOf(
            book("1", "One 1"),
            book("2", "One Piece 1"),
            book("3", "Dark 1"),
            book("4", "Dark Side")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        val byId = sorted.associateBy { it.id }

        assertFalse("Dark Side must stay standalone, not spin-off", byId.getValue("4").isDerivative)
        assertTrue(byId.getValue("1").seriesCluster != byId.getValue("2").seriesCluster)
        assertTrue(byId.getValue("3").seriesCluster != byId.getValue("4").seriesCluster)
    }

    @Test
    fun `four tier hierarchy orders main then omnibus then gaiden then parody`() {
        val input = listOf(
            book("p", "Parody: Midsummer 1-2"),
            book("g", "Midsummer: Gaiden"),
            book("o", "Midsummer Omnibus 1-3"),
            book("m1", "Midsummer 1")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf("Midsummer 1", "Midsummer Omnibus 1-3", "Midsummer: Gaiden", "Parody: Midsummer 1-2"),
            sorted.map { it.displayTitle }
        )
        assertFalse(sorted[0].isDerivative)
        assertFalse("Omnibus is compilation tier 1, not a spin-off", sorted[1].isDerivative)
        assertEquals(SmartSeriesEngine.TIER_COMPILATION, sorted[1].seriesTier)
        assertTrue(sorted[2].isDerivative)
        assertEquals(SmartSeriesEngine.TIER_SIDE_STORY, sorted[2].seriesTier)
        assertTrue(sorted[3].isDerivative)
        assertEquals(SmartSeriesEngine.TIER_PARODY_OR_REF, sorted[3].seriesTier)
    }

    @Test
    fun `unicode accents and punctuation sort naturally in A-Z mode`() {
        val input = listOf(
            book("pk", "Pokémon 1"),
            book("ed", "Éden 1"),
            book("al", "Alpha 1"),
            book("sm2", "Spider Man 2"),
            book("sm1", "Spider-Man 1")
        )

        val alpha = SmartSeriesEngine.sortAlphaNatural(input)
        assertEquals(
            listOf("Alpha 1", "Éden 1", "Pokémon 1", "Spider-Man 1", "Spider Man 2"),
            alpha.map { it.displayTitle }
        )
    }

    @Test
    fun `standalone numeric titles preserve their numbers and Z-A reverses cleanly`() {
        val input = listOf(
            book("1984", "1984"),
            book("20cb", "20th Century Boys 1"),
            book("a", "Akira 1")
        )

        val asc = SmartSeriesEngine.clusterAndSort(input, ascending = true)
        assertEquals(listOf("20th Century Boys 1", "1984", "Akira 1"), asc.map { it.displayTitle })

        val desc = SmartSeriesEngine.clusterAndSort(input, ascending = false)
        assertEquals(listOf("Akira 1", "1984", "20th Century Boys 1"), desc.map { it.displayTitle })
    }

    @Test
    fun `metadata volume takes precedence over chapter number when sorting`() {
        val v1c12 = book("a", "Saga Issue", metaSeries = "Saga", metaNumber = "12").copy(metadataVolume = "1")
        val v2c1 = book("b", "Saga Issue", metaSeries = "Saga", metaNumber = "1").copy(metadataVolume = "2")

        val sorted = SmartSeriesEngine.clusterAndSort(listOf(v2c1, v1c12))
        assertEquals(listOf("a", "b"), sorted.map { it.id })
    }

    @Test
    fun `user example - collection subtitle and chronicles-prefixed word range cluster together alone`() {
        val input = listOf(
            book("4", "Overnight"),
            book("3", "wild chronicles-Darkest desire 1 to 4"),
            book("2", "Darkest desire the big black  collection"),
            book("1", "Alpha 1")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf(
                "Alpha 1",
                "Darkest desire the big black collection",
                "wild chronicles-Darkest desire 1 to 4",
                "Overnight"
            ),
            sorted.map { it.displayTitle }
        )

        val collection = sorted[1]
        val chronicles = sorted[2]
        assertEquals("darkest desire", collection.seriesCluster)
        assertEquals("darkest desire", chronicles.seriesCluster)
        assertFalse(collection.isDerivative)
        assertEquals(SmartSeriesEngine.TIER_COMPILATION, collection.seriesTier)
        assertTrue(chronicles.isDerivative)
        assertEquals(SmartSeriesEngine.TIER_SIDE_STORY, chronicles.seriesTier)
        assertEquals("CHRONICLES", chronicles.derivativeTag)
        assertEquals(listOf(1.0, 4.0), chronicles.sequenceNumbers)
    }

    @Test
    fun `user example - with main series entries orders 1-4 then collection then chronicles`() {
        val input = listOf(
            book("o", "Overnight"),
            book("w", "wild chronicles-Darkest desire 1 to 4"),
            book("c", "Darkest desire the big black  collection"),
            book("4", "Darkest desire 4"),
            book("2", "Darkest desire 2"),
            book("1", "Darkest desire 1"),
            book("3", "Darkest desire 3")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf(
                "Darkest desire 1",
                "Darkest desire 2",
                "Darkest desire 3",
                "Darkest desire 4",
                "Darkest desire the big black collection",
                "wild chronicles-Darkest desire 1 to 4",
                "Overnight"
            ),
            sorted.map { it.displayTitle }
        )
        assertTrue(sorted.take(6).all { it.seriesCluster == "darkest desire" })
    }

    @Test
    fun `word based ranges to thru through and ampersand parse and sort naturally`() {
        val input = listOf(
            book("r3", "Solar Flare 5 through 8"),
            book("r2", "Solar Flare 2 thru 4"),
            book("r4", "Solar Flare 9 & 10"),
            book("r1", "Solar Flare 1 to 2")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        assertEquals(
            listOf(
                "Solar Flare 1 to 2",
                "Solar Flare 2 thru 4",
                "Solar Flare 5 through 8",
                "Solar Flare 9 & 10"
            ),
            sorted.map { it.displayTitle }
        )
        assertEquals(listOf(1.0, 2.0), sorted[0].sequenceNumbers)
        assertEquals(listOf(2.0, 4.0), sorted[1].sequenceNumbers)
        assertEquals(listOf(5.0, 8.0), sorted[2].sequenceNumbers)
        assertEquals(listOf(9.0, 10.0), sorted[3].sequenceNumbers)
    }

    @Test
    fun `generic anthology imprint and franchise prefix safety guards work correctly`() {
        val input = listOf(
            book("sf1", "Solar Flare 1"),
            book("sf2", "Solar Flare Deluxe Collection"),
            book("sf3", "Midnight Tales - Solar Flare 1 to 2"),
            book("sw1", "Star Wars: Darth Vader 1"),
            book("sw2", "Star Wars: Clone Wars 1"),
            book("dv1", "Darth Vader 1")
        )

        val sorted = SmartSeriesEngine.clusterAndSort(input)
        val byId = sorted.associateBy { it.id }

        // Solar Flare trio clusters together in tier order 0 -> 1 -> 2
        assertEquals("solar flare", byId.getValue("sf1").seriesCluster)
        assertEquals("solar flare", byId.getValue("sf2").seriesCluster)
        assertEquals("solar flare", byId.getValue("sf3").seriesCluster)
        assertEquals(SmartSeriesEngine.TIER_MAIN, byId.getValue("sf1").seriesTier)
        assertEquals(SmartSeriesEngine.TIER_COMPILATION, byId.getValue("sf2").seriesTier)
        assertEquals(SmartSeriesEngine.TIER_SIDE_STORY, byId.getValue("sf3").seriesTier)

        // Repeated unlabelled franchise prefix "Star Wars:" stays together and isn't stolen by "Darth Vader"
        assertTrue(byId.getValue("sw1").seriesCluster != byId.getValue("dv1").seriesCluster)
        assertFalse(byId.getValue("sw1").isDerivative)
        assertFalse(byId.getValue("sw2").isDerivative)
    }

    @Test
    fun `clusters and sorts 1000 books quickly and deterministically`() {
        val synthetic = (1..1000).map { i ->
            when {
                i % 10 == 0 -> book("b$i", "Parody: Series${i / 10} 1")
                i % 2 == 0 -> book("b$i", "The Series${i / 10} Vol. ${i % 15 + 1}")
                else -> book("b$i", "Series${i / 10} Ch. ${i % 20 + 1}.5 [Group]")
            }
        }
        val t0 = System.currentTimeMillis()
        val sorted = SmartSeriesEngine.clusterAndSort(synthetic)
        val elapsedMs = System.currentTimeMillis() - t0
        assertEquals(1000, sorted.size)
        assertTrue("Expected fast clustering, took ${elapsedMs}ms", elapsedMs < 3000L)
    }
}

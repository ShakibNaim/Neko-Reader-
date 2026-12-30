package com.example.domain

import com.example.data.model.ComicBook
import java.util.Locale

/**
 * Deterministic Smart Series Sorting & Clustering Engine.
 *
 * Groups derivative/spin-off books directly after their canonical main series rather than
 * allowing naive alphabetical order to split them apart.
 *
 * Example guaranteed order:
 * 1. Midsummer 1
 * 2. Midsummer 2
 * 3. Parody: Midsummer 1-2   (kept directly after Midsummer main series, overriding "Overnight")
 * 4. Overnight
 */
object SmartSeriesEngine {

    data class ParsedTitle(
        val displayTitle: String,
        val baseRootNormalized: String,
        val baseRootDisplay: String,
        val isDerivative: Boolean,
        val derivativeTag: String?,
        val sequenceNumbers: List<Double>
    )

    private val ARCHIVE_EXT_REGEX = Regex(
        """\.(cbz|zip|cbr|rar|cb7|7z|cbt|tar|pdf)$""",
        RegexOption.IGNORE_CASE
    )

    private val QUALIFIER_WORDS = listOf(
        "side story", "side-story", "spin-off", "spin off", "spinoff",
        "after story", "after-story", "one-shot", "one shot", "oneshot",
        "short story", "mini story", "side",
        "parody", "extra", "special", "gaiden", "omake", "anthology",
        "doujinshi", "bonus", "companion", "fanbook", "artbook",
        "guide", "prequel", "sequel", "mini", "chibi", "ex"
    ).sortedByDescending { it.length }

    private val QUALIFIER_PATTERN = QUALIFIER_WORDS.joinToString("|") { Regex.escape(it) }

    // Leading qualifier: "Parody: Midsummer 1-2" or "Side Story - Title"
    private val PREFIX_QUALIFIER_REGEX = Regex(
        """^\s*($QUALIFIER_PATTERN)\s*[:\-–—]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    // Bracketed/parenthesized qualifier anywhere: "[Parody] Midsummer 1", "Midsummer (Side Story)"
    private val BRACKET_QUALIFIER_REGEX = Regex(
        """[\[(]\s*($QUALIFIER_PATTERN)(?:\s*[:\-–—]\s*[^\]\)]*)?\s*[\])]""",
        RegexOption.IGNORE_CASE
    )

    // Trailing qualifier after separator or word: "Midsummer: Side Story", "Midsummer - Gaiden"
    private val SUFFIX_QUALIFIER_REGEX = Regex(
        """^(.*?)\s*(?:[:\-–—]\s*|\s+)($QUALIFIER_PATTERN)\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Trailing volume/chapter/range pattern at end of string
    private val TRAILING_RANGE_REGEX = Regex(
        """(?:^|\s)(?:(?:vol(?:ume)?|ch(?:apter)?|book|part|issue|no|ep(?:isode)?)\.?\s*|#|[vc](?=\d))?(\d+(?:\.\d+)?)\s*(?:[-–—~]\s*(\d+(?:\.\d+)?))+\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_NUMBER_REGEX = Regex(
        """(?:^|\s)(?:(?:vol(?:ume)?|ch(?:apter)?|book|part|issue|no|ep(?:isode)?)\.?\s*|#|[vc](?=\d))?(\d+(?:\.\d+)?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val NUMBER_TOKEN_REGEX = Regex("""\d+(?:\.\d+)?""")

    private val CLEAN_WHITESPACE_REGEX = Regex("""\s+""")
    private val PUNCT_NORMALIZE_REGEX = Regex("""[^\p{L}\p{N}\s]+""")

    /**
     * Strips file extensions, normalizes underscores/extra whitespace, and preserves readable punctuation.
     */
    fun cleanDisplayTitle(rawName: String): String {
        val withoutExt = rawName.trim().replace(ARCHIVE_EXT_REGEX, "")
        val replacedUnderscores = withoutExt.replace('_', ' ')
        // Convert dots between letters to spaces without breaking decimal numbers (10.5) or abbreviations (Vol. 02)
        val normalizedDots = replacedUnderscores.replace(Regex("""(?<=[^\d\s])\.(?=[^\d\s])"""), " ")
        return normalizedDots.replace(CLEAN_WHITESPACE_REGEX, " ").trim()
    }

    /**
     * Parses a raw title (plus optional ComicInfo.xml Series/Number) into its clustering components.
     */
    fun parse(
        rawTitle: String,
        metadataSeries: String? = null,
        metadataNumber: String? = null
    ): ParsedTitle {
        val displayTitle = cleanDisplayTitle(rawTitle)
        var working = displayTitle
        var isDerivative = false
        var derivativeTag: String? = null

        // 1. Strip bracketed/parenthesized derivative tags e.g. "[Parody] Midsummer 1"
        val bracketMatch = BRACKET_QUALIFIER_REGEX.find(working)
        if (bracketMatch != null) {
            isDerivative = true
            derivativeTag = bracketMatch.groupValues[1].trim()
            working = BRACKET_QUALIFIER_REGEX.replace(working, " ")
                .replace(CLEAN_WHITESPACE_REGEX, " ")
                .trim()
        }

        // 2. Strip leading qualifier prefix e.g. "Parody: Midsummer 1-2"
        val prefixMatch = PREFIX_QUALIFIER_REGEX.matchEntire(working)
        if (prefixMatch != null) {
            isDerivative = true
            if (derivativeTag == null) {
                derivativeTag = prefixMatch.groupValues[1].trim()
            }
            working = prefixMatch.groupValues[2].trim()
        }

        // 3. Extract trailing numeric/range sequence tokens e.g. "1-2", "Vol. 01", "Ch. 10.5", "#3"
        val numbers = mutableListOf<Double>()
        var strippedAny = true
        while (strippedAny) {
            strippedAny = false
            val rangeMatch = TRAILING_RANGE_REGEX.find(working)
            if (rangeMatch != null && rangeMatch.range.first > 0) {
                val rangeNums = NUMBER_TOKEN_REGEX.findAll(rangeMatch.value)
                    .mapNotNull { it.value.toDoubleOrNull() }
                    .toList()
                if (rangeNums.isNotEmpty()) {
                    numbers.addAll(0, rangeNums)
                    working = working.substring(0, rangeMatch.range.first).trim()
                    strippedAny = true
                    continue
                }
            }
            val numMatch = TRAILING_NUMBER_REGEX.find(working)
            if (numMatch != null && numMatch.range.first > 0) {
                val n = numMatch.groupValues[1].toDoubleOrNull()
                if (n != null) {
                    numbers.add(0, n)
                    working = working.substring(0, numMatch.range.first).trim()
                    strippedAny = true
                }
            }
        }

        // 4. Strip trailing qualifier suffix e.g. "Midsummer: Side Story" (after numbers are stripped!)
        val suffixMatch = SUFFIX_QUALIFIER_REGEX.matchEntire(working)
        if (suffixMatch != null && suffixMatch.groupValues[1].trim().isNotEmpty()) {
            isDerivative = true
            if (derivativeTag == null) {
                derivativeTag = suffixMatch.groupValues[2].trim()
            }
            working = suffixMatch.groupValues[1].trim()
        }

        // 5. Fallback trailing cleanup for dangling colons/dashes
        working = working.trim().trimEnd(':', '-', '–', '—', ' ').trim()

        // Apply ComicInfo metadata hints when available
        val effectiveNumbers = if (numbers.isNotEmpty()) {
            numbers
        } else {
            metadataNumber?.let { parseNumericSequence(it) }.orEmpty()
        }

        val effectiveRootDisplay = when {
            !metadataSeries.isNullOrBlank() && !isDerivative -> cleanDisplayTitle(metadataSeries)
            working.isNotBlank() -> working
            !metadataSeries.isNullOrBlank() -> cleanDisplayTitle(metadataSeries)
            else -> displayTitle
        }

        val normalizedRoot = normalizeRoot(effectiveRootDisplay)

        return ParsedTitle(
            displayTitle = displayTitle,
            baseRootNormalized = normalizedRoot.ifEmpty { normalizeRoot(displayTitle) },
            baseRootDisplay = effectiveRootDisplay.ifEmpty { displayTitle },
            isDerivative = isDerivative,
            derivativeTag = derivativeTag?.uppercase(Locale.ROOT),
            sequenceNumbers = effectiveNumbers
        )
    }

    /**
     * Resolves canonical series clusters across the entire library and sorts deterministically:
     * seriesCluster (alpha) -> isDerivative (main first) -> natural numeric sequence -> displayTitle
     */
    fun clusterAndSort(books: List<ComicBook>): List<ComicBook> {
        if (books.isEmpty()) return emptyList()

        // Step A: Parse each book using its fileName/title & ComicInfo metadata
        val parsedPairs = books.map { book ->
            val rawForParsing = book.displayTitle.ifBlank { book.fileName }
            book to parse(
                rawTitle = rawForParsing,
                metadataSeries = book.metadataSeries,
                metadataNumber = book.metadataNumber
            )
        }

        // Step B: Build canonical main-series root candidates (prefer non-derivatives)
        val mainRoots = parsedPairs
            .filter { !it.second.isDerivative && it.second.baseRootNormalized.length >= 2 }
            .map { it.second.baseRootNormalized to it.second.baseRootDisplay }
            .groupBy { it.first }
            .mapValues { (_, list) -> list.first().second }

        // Sort longest roots first so more specific series names win whole-word matching
        val sortedCanonicalKeys = mainRoots.keys.sortedByDescending { it.length }

        // Precompile whole-word matchers for canonical roots
        val rootMatchers = sortedCanonicalKeys.map { key ->
            key to Regex("""\b${Regex.escape(key)}\b""", RegexOption.IGNORE_CASE)
        }

        // Step C: Snap each book into its canonical cluster
        val clustered = parsedPairs.map { (book, parsed) ->
            val matchedKey = when {
                parsed.baseRootNormalized in mainRoots -> parsed.baseRootNormalized
                else -> {
                    val searchText = normalizeRoot(parsed.displayTitle)
                    rootMatchers.firstOrNull { (_, regex) ->
                        regex.containsMatchIn(parsed.baseRootNormalized) ||
                            (parsed.isDerivative && regex.containsMatchIn(searchText))
                    }?.first ?: parsed.baseRootNormalized
                }
            }

            val clusterDisplay = mainRoots[matchedKey] ?: parsed.baseRootDisplay

            book.copy(
                displayTitle = parsed.displayTitle,
                seriesCluster = matchedKey,
                seriesClusterDisplay = clusterDisplay,
                isDerivative = parsed.isDerivative,
                derivativeTag = parsed.derivativeTag,
                sequenceNumbers = parsed.sequenceNumbers
            )
        }

        // Step D: Deterministic sort
        return clustered.sortedWith(smartComparator)
    }

    val smartComparator: Comparator<ComicBook> = Comparator { a, b ->
        // 1. Canonical series cluster (alphabetical, case-insensitive)
        val clusterCmp = a.seriesCluster.compareTo(b.seriesCluster, ignoreCase = true)
        if (clusterCmp != 0) return@Comparator clusterCmp

        // 2. Main entries first, derivatives/spin-offs/parodies immediately after
        val derivCmp = a.isDerivative.compareTo(b.isDerivative)
        if (derivCmp != 0) return@Comparator derivCmp

        // 3. Natural numeric sequence (so Book 2 < Book 10, 1 < 1-2, 10 < 10.5)
        val seqCmp = compareSequences(a.sequenceNumbers, b.sequenceNumbers)
        if (seqCmp != 0) return@Comparator seqCmp

        // 4. Display title natural fallback
        val titleCmp = compareNaturalStrings(a.displayTitle, b.displayTitle)
        if (titleCmp != 0) return@Comparator titleCmp

        // 5. Final deterministic tie-breaker
        a.id.compareTo(b.id)
    }

    fun compareSequences(a: List<Double>, b: List<Double>): Int {
        if (a.isEmpty() && b.isEmpty()) return 0
        if (a.isEmpty()) return -1
        if (b.isEmpty()) return 1
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val cmp = a[i].compareTo(b[i])
            if (cmp != 0) return cmp
        }
        return a.size.compareTo(b.size)
    }

    /**
     * Natural string comparator for sorting archive page entry names (e.g. page2.jpg < page10.jpg).
     */
    fun compareNaturalStrings(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val la = a.length
        val lb = b.length
        while (ia < la && ib < lb) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                val startA = ia
                val startB = ib
                while (ia < la && a[ia].isDigit()) ia++
                while (ib < lb && b[ib].isDigit()) ib++
                val numA = a.substring(startA, ia).trimStart('0').ifEmpty { "0" }
                val numB = b.substring(startB, ib).trimStart('0').ifEmpty { "0" }
                if (numA.length != numB.length) return numA.length.compareTo(numB.length)
                val cmp = numA.compareTo(numB)
                if (cmp != 0) return cmp
                // Tie-break leading zero length only if otherwise identical
                val rawLenCmp = (ia - startA).compareTo(ib - startB)
                if (rawLenCmp != 0) return rawLenCmp
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                ia++
                ib++
            }
        }
        return (la - ia).compareTo(lb - ib)
    }

    private fun normalizeRoot(text: String): String {
        return text
            .lowercase(Locale.ROOT)
            .replace(PUNCT_NORMALIZE_REGEX, " ")
            .replace(CLEAN_WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun parseNumericSequence(text: String): List<Double> {
        return NUMBER_TOKEN_REGEX.findAll(text)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
    }
}

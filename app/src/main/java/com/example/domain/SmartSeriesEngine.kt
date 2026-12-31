package com.example.domain

import com.example.data.model.ComicBook
import java.text.Collator
import java.util.Locale

/**
 * Deterministic Smart Series Clustering & Natural A–Z Sorting Engine.
 *
 * Key guarantees:
 * - Zero-dependency Unicode-aware collation (handles accents like Éden/Pokémon, casing, punctuation).
 * - Strips release/scanlation noise tags ([Group], (Digital), (2024), (of 06)) for sorting without
 *   altering readable display titles.
 * - Ignores leading English articles ("The", "A", "An") when enabled.
 * - Context-safe Roman numeral parsing (Part IV -> 4, Final Fantasy IX -> 9; "I Am a Hero" safe).
 * - Decimal-safe sequence tokens (9.2 < 9.5 < 9.11 < 10) plus letter suffixes (5 < 5a < 5b < 6).
 * - 4-tier series hierarchy: 0=Main, 1=Omnibus/Deluxe, 2=Side/Gaiden/Special, 3=Parody/Reference.
 * - Safe O(N) inverted-word-index clustering: prevents short titles ("One", "Dark", "Love") from
 *   swallowing unrelated series ("One Piece", "Dark Side", "Love Live") while keeping derivatives
 *   ("Parody: Midsummer 1-2") snapped directly after their parent series ("Midsummer 1", "2").
 */
object SmartSeriesEngine {

    const val TIER_MAIN = 0
    const val TIER_COMPILATION = 1
    const val TIER_SIDE_STORY = 2
    const val TIER_PARODY_OR_REF = 3

    data class SeqSegment(
        val major: Long,
        val minor: Long = 0L,
        val hasMinor: Boolean = false,
        val suffix: String = ""
    ) : Comparable<SeqSegment> {
        override fun compareTo(other: SeqSegment): Int {
            val majorCmp = major.compareTo(other.major)
            if (majorCmp != 0) return majorCmp
            if (hasMinor || other.hasMinor) {
                val minorCmp = minor.compareTo(other.minor)
                if (minorCmp != 0) return minorCmp
            }
            return suffix.compareTo(other.suffix, ignoreCase = true)
        }

        fun toApproxDouble(): Double {
            if (!hasMinor || minor == 0L) return major.toDouble()
            return "$major.$minor".toDoubleOrNull() ?: major.toDouble()
        }
    }

    data class ParsedTitle(
        val displayTitle: String,
        val baseRootNormalized: String,
        val baseRootDisplay: String,
        val sortKey: String,
        val isDerivative: Boolean,
        val derivativeTag: String?,
        val seriesTier: Int,
        val yearHint: Int?,
        val volumeSequence: List<SeqSegment>,
        val chapterSequence: List<SeqSegment>,
        val sequenceNumbers: List<Double>,
        val imprintPrefixNormalized: String? = null,
        val imprintRightNormalized: String? = null,
        val imprintRightDisplay: String? = null,
        val imprintLabelWord: String? = null
    )

    private val ARCHIVE_EXT_REGEX = Regex(
        """\.(cbz|zip|cbr|rar|cb7|7z|cbt|tar|pdf)$""",
        RegexOption.IGNORE_CASE
    )

    private val LEADING_ARTICLE_REGEX = Regex("""^(the|a|an)\s+(?=\S)""", RegexOption.IGNORE_CASE)
    private val CLEAN_WHITESPACE_REGEX = Regex("""\s+""")
    private val PUNCT_NORMALIZE_REGEX = Regex("""[^\p{L}\p{N}\s]+""")
    private val DOT_BETWEEN_LETTERS_REGEX = Regex("""(?<=[^\d\s])\.(?=[^\d\s])""")

    // Publication year inside parentheses e.g. "(2024)" or "(1998)"
    private val PAREN_YEAR_REGEX = Regex("""\(\s*((?:19[3-9]\d|20\d{2}))\s*\)""")

    // Explicit bracketed noise tags stripped from sort/parse keys only
    private val BRACKET_TAG_REGEX = Regex("""[\[{][^\]\}]*[\]}]""")
    private val PAREN_NOISE_REGEX = Regex(
        """\(\s*(?:digital|web|raw|hq|lq|c2c|f2c|scan|scans|fixed|repack|retail|uncensored|colored|colour|color|dual|eng|en|jp|jpn|v\d+|of\s*\d+|complete|wip|ongoing|hi-res|hd|4k|compressed|\d+p|\d{1,2}-\d{1,2})\s*\)""",
        RegexOption.IGNORE_CASE
    )

    private val COMPILATION_WORDS = listOf(
        "collector's edition", "collectors edition", "colossal edition", "deluxe edition",
        "complete collection", "collected edition", "collected works", "complete edition",
        "volume set", "collection", "collected", "omnibus", "compendium", "integral",
        "treasury", "archives", "box set", "boxset", "bundle", "deluxe", "edition", "pack"
    )

    private val SIDE_STORY_WORDS = listOf(
        "side story", "side-story", "spin-off", "spin off", "spinoff",
        "after story", "after-story", "one-shot", "one shot", "oneshot",
        "short story", "mini story", "side",
        "extra", "special", "gaiden", "omake", "bonus",
        "prequel", "sequel", "mini", "chibi", "ex"
    )

    private val PARODY_REF_WORDS = listOf(
        "parody", "doujinshi", "anthology", "fanbook", "artbook", "companion", "guide"
    )

    // Words unmistakable enough to match as an unpunctuated trailing word (avoids "Dark Side" bug!)
    private val UNAMBIGUOUS_TRAILING_WORDS = setOf(
        "gaiden", "omake", "doujinshi", "oneshot", "one-shot", "one shot",
        "after story", "after-story", "spin-off", "spin off", "spinoff",
        "side story", "side-story", "parody", "anthology", "fanbook", "artbook",
        "omnibus", "compendium", "collection", "complete collection", "collected edition",
        "collected works", "collector's edition", "collectors edition", "colossal edition",
        "deluxe edition", "complete edition", "treasury", "box set", "boxset", "bundle"
    )

    // Words identifying an anthology/chronicle/imprint wrapper before "-" / ":" (e.g. "wild chronicles-Darkest desire 1 to 4")
    private val IMPRINT_LABEL_WORDS = setOf(
        "chronicle", "chronicles", "tale", "tales", "story", "stories",
        "adventure", "adventures", "legend", "legends", "file", "files",
        "presents", "series", "universe", "world", "saga", "archive", "archives",
        "anthology", "collection", "collections", "edition", "special"
    )

    private val IMPRINT_SEPARATOR_REGEX = Regex("""^(.+?)\s*[:\-–—]\s*(.+)$""")

    private val ALL_QUALIFIER_WORDS = (COMPILATION_WORDS + SIDE_STORY_WORDS + PARODY_REF_WORDS)
        .distinct()
        .sortedByDescending { it.length }

    private val QUALIFIER_PATTERN = ALL_QUALIFIER_WORDS.joinToString("|") { Regex.escape(it) }
    private val UNAMBIGUOUS_PATTERN = UNAMBIGUOUS_TRAILING_WORDS
        .sortedByDescending { it.length }
        .joinToString("|") { Regex.escape(it) }

    // Leading qualifier: "Parody: Midsummer 1-2", "Side Story - Title"
    private val PREFIX_QUALIFIER_REGEX = Regex(
        """^\s*($QUALIFIER_PATTERN)\s*[:\-–—]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    // Bracketed/parenthesized qualifier: "[Parody] Midsummer 1", "Midsummer (Side Story)"
    private val BRACKET_QUALIFIER_REGEX = Regex(
        """[\[(]\s*($QUALIFIER_PATTERN)(?:\s*[:\-–—]\s*[^\]\)]*)?\s*[\])]""",
        RegexOption.IGNORE_CASE
    )

    // Punctuated trailing qualifier: "Midsummer: Gaiden", "Midsummer - Special"
    private val PUNCT_SUFFIX_QUALIFIER_REGEX = Regex(
        """^(.*?)\s*[:\-–—]\s*($QUALIFIER_PATTERN)\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Unpunctuated trailing qualifier ONLY for unambiguous comic terms: "Midsummer Gaiden", "Midsummer Omnibus"
    private val BARE_SUFFIX_QUALIFIER_REGEX = Regex(
        """^(.*?)\s+($UNAMBIGUOUS_PATTERN)\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Volume-tagged numbers anywhere at end or inline
    private val VOLUME_TOKEN_REGEX = Regex(
        """(?:^|[\s\-–—_])(?:vol(?:ume)?|book|bk)\.?\s*(\d+(?:\.\d+)?)([a-z]?)(?=$|[\s\-–—_,\])])|(?:^|[\s\-–—_])v(\d+(?:\.\d+)?)([a-z]?)(?=$|[\s\-–—_,\])])""",
        RegexOption.IGNORE_CASE
    )

    // Chapter/issue/part/episode markers (supports decimals & suffix letters)
    private val CHAPTER_TOKEN_REGEX = Regex(
        """(?:^|[\s\-–—_])(?:ch(?:apter)?|issue|ep(?:isode)?|no|part|act|season)\.?\s*(\d+(?:\.\d+)?)([a-z]?)(?=$|[\s\-–—_,\])])|(?:^|[\s\-–—_])(?:#|c)(\d+(?:\.\d+)?)([a-z]?)(?=$|[\s\-–—_,\])])""",
        RegexOption.IGNORE_CASE
    )

    // Trailing range e.g. "1-2", "10.5–11", "Vol. 1-3", "1 to 4", "1 thru 3", "2 through 5", "1 & 2"
    private val TRAILING_RANGE_REGEX = Regex(
        """(?:^|\s)(?:(?:vol(?:ume)?|ch(?:apter)?|book|part|issue|no|ep(?:isode)?)\.?\s*|#|[vc](?=\d))?(\d+(?:\.\d+)?)\s*(?:(?:[-–—~]|\bto\b|\bthru\b|\bthrough\b|&)\s*(?:(?:vol(?:ume)?|ch(?:apter)?|book|part|issue|no|ep(?:isode)?)\.?\s*|#)?(\d+(?:\.\d+)?))+\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Trailing number with optional suffix letter e.g. "2", "10.5", "5a", "#3", "Vol. 02"
    private val TRAILING_NUMBER_REGEX = Regex(
        """(?:^|\s)(?:(?:vol(?:ume)?|ch(?:apter)?|book|part|issue|no|ep(?:isode)?)\.?\s*|#|[vc](?=\d))?(\d+(?:\.\d+)?)([a-z]?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Context-safe Roman numeral after keyword (allows single I, V, X)
    private val KEYWORD_ROMAN_REGEX = Regex(
        """\b(part|vol(?:ume)?|book|chapter|ch|act|season|episode|ep)\.?\s+(X{0,3}(?:IX|IV|V?I{0,3}))\b""",
        RegexOption.IGNORE_CASE
    )

    // Standalone trailing Roman numeral (>= 2 chars, so "I" / "V" / "X" never misfire on titles!)
    private val TRAILING_ROMAN_REGEX = Regex(
        """^(.*?)\s+(II|III|IV|VI|VII|VIII|IX|XI|XII|XIII|XIV|XV|XVI|XVII|XVIII|XIX|XX|XXI|XXII|XXIII|XXIV)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val NUMBER_TOKEN_REGEX = Regex("""(\d+(?:\.\d+)?)([a-z]?)""", RegexOption.IGNORE_CASE)

    // Thread-local Unicode Collator: 0 KB APK cost, handles accents (Éden ~ Eden, Pokémon ~ Pokemon)
    private val primaryCollator: ThreadLocal<Collator> = object : ThreadLocal<Collator>() {
        override fun initialValue(): Collator {
            return Collator.getInstance(Locale.ENGLISH).apply {
                strength = Collator.PRIMARY
                decomposition = Collator.CANONICAL_DECOMPOSITION
            }
        }
    }

    private val secondaryCollator: ThreadLocal<Collator> = object : ThreadLocal<Collator>() {
        override fun initialValue(): Collator {
            return Collator.getInstance(Locale.ENGLISH).apply {
                strength = Collator.SECONDARY
                decomposition = Collator.CANONICAL_DECOMPOSITION
            }
        }
    }

    private data class PreparedBook(
        val book: ComicBook,
        val parsed: ParsedTitle
    )

    private data class RootEntry(
        val key: String,
        val display: String,
        val tokens: List<String>
    )

    private data class ImprintSplit(
        val prefixNormalized: String,
        val rightNormalized: String,
        val rightDisplay: String,
        val labelWord: String?
    )

    /**
     * Strips file extensions, normalizes underscores/extra whitespace, and preserves readable punctuation.
     */
    fun cleanDisplayTitle(rawName: String): String {
        val withoutExt = rawName.trim().replace(ARCHIVE_EXT_REGEX, "")
        val replacedUnderscores = withoutExt.replace('_', ' ')
        val normalizedDots = replacedUnderscores.replace(DOT_BETWEEN_LETTERS_REGEX, " ")
        return normalizedDots.replace(CLEAN_WHITESPACE_REGEX, " ").trim()
    }

    /**
     * Strips leading English articles ("The ", "A ", "An ") ONLY when non-empty text remains.
     */
    fun stripLeadingArticle(text: String): String {
        val trimmed = text.trim()
        return trimmed.replace(LEADING_ARTICLE_REGEX, "").ifBlank { trimmed }
    }

    /**
     * Parses a raw title (plus optional ComicInfo.xml Series/Number/Volume) into rich sorting & clustering data.
     */
    fun parse(
        rawTitle: String,
        metadataSeries: String? = null,
        metadataNumber: String? = null,
        metadataVolume: String? = null
    ): ParsedTitle {
        val displayTitle = cleanDisplayTitle(rawTitle)
        var working = displayTitle
        var isDerivative = false
        var derivativeTag: String? = null
        var seriesTier = TIER_MAIN
        var yearHint: Int? = null

        // 1. Detect bracketed/parenthesized derivative or compilation tags BEFORE stripping noise
        val bracketMatches = BRACKET_QUALIFIER_REGEX.findAll(working).toList()
        if (bracketMatches.isNotEmpty()) {
            for (m in bracketMatches) {
                val tag = m.groupValues[1].trim()
                val tier = classifyTier(tag)
                if (tier > seriesTier) seriesTier = tier
                if (tier >= TIER_SIDE_STORY) isDerivative = true
                if (derivativeTag == null) derivativeTag = tag
            }
            working = BRACKET_QUALIFIER_REGEX.replace(working, " ")
        }

        // 2. Extract parenthesized publication year as secondary tie-breaker (does NOT touch "1984"!)
        val yearMatch = PAREN_YEAR_REGEX.find(working)
        if (yearMatch != null) {
            yearHint = yearMatch.groupValues[1].toIntOrNull()
            working = PAREN_YEAR_REGEX.replace(working, " ")
        }

        // 3. Strip release/scanlation noise tags from the parse key only (displayTitle stays intact!)
        working = working
            .replace(BRACKET_TAG_REGEX, " ")
            .replace(PAREN_NOISE_REGEX, " ")
            .replace(CLEAN_WHITESPACE_REGEX, " ")
            .trim()

        // 4. Strip leading qualifier prefix e.g. "Parody: Midsummer 1-2"
        val prefixMatch = PREFIX_QUALIFIER_REGEX.matchEntire(working)
        if (prefixMatch != null) {
            val tag = prefixMatch.groupValues[1].trim()
            val tier = classifyTier(tag)
            if (tier > seriesTier) seriesTier = tier
            if (tier >= TIER_SIDE_STORY) isDerivative = true
            if (derivativeTag == null) derivativeTag = tag
            working = prefixMatch.groupValues[2].trim()
        }

        // 5. Extract structured volume/chapter/range/number tokens from the tail
        val volSeq = mutableListOf<SeqSegment>()
        val chSeq = mutableListOf<SeqSegment>()

        val inlineVolMatches = VOLUME_TOKEN_REGEX.findAll(working).toList()
        val inlineChMatches = CHAPTER_TOKEN_REGEX.findAll(working).toList()
        val hasExplicitMarkers = inlineVolMatches.isNotEmpty() || inlineChMatches.isNotEmpty()

        if (inlineVolMatches.isNotEmpty()) {
            inlineVolMatches.forEach { m ->
                val rawNum = m.groupValues[1].ifEmpty { m.groupValues[3] }
                val rawSuf = m.groupValues[2].ifEmpty { m.groupValues[4] }
                parseSegment(rawNum, rawSuf)?.let { volSeq.add(it) }
            }
        }
        if (inlineChMatches.isNotEmpty()) {
            inlineChMatches.forEach { m ->
                val rawNum = m.groupValues[1].ifEmpty { m.groupValues[3] }
                val rawSuf = m.groupValues[2].ifEmpty { m.groupValues[4] }
                parseSegment(rawNum, rawSuf)?.let { chSeq.add(it) }
            }
        }

        val trailingSeq = mutableListOf<SeqSegment>()
        var strippedAny = true
        while (strippedAny) {
            strippedAny = false
            val rangeMatch = TRAILING_RANGE_REGEX.find(working)
            if (rangeMatch != null && rangeMatch.range.first > 0) {
                val rangeSegments = NUMBER_TOKEN_REGEX.findAll(rangeMatch.value)
                    .mapNotNull { m -> parseSegment(m.groupValues[1], m.groupValues[2]) }
                    .toList()
                if (rangeSegments.isNotEmpty()) {
                    trailingSeq.addAll(0, rangeSegments)
                    working = working.substring(0, rangeMatch.range.first).trim()
                    strippedAny = true
                    continue
                }
            }
            val numMatch = TRAILING_NUMBER_REGEX.find(working)
            if (numMatch != null && numMatch.range.first > 0) {
                val seg = parseSegment(numMatch.groupValues[1], numMatch.groupValues[2])
                if (seg != null) {
                    trailingSeq.add(0, seg)
                    working = working.substring(0, numMatch.range.first).trim()
                    strippedAny = true
                }
            }
        }

        // Also catch context-safe trailing Roman numerals (e.g. "Final Fantasy IV" -> 4)
        val romanKeywordMatch = KEYWORD_ROMAN_REGEX.find(working)
        if (romanKeywordMatch != null && trailingSeq.isEmpty() && chSeq.isEmpty()) {
            val rVal = romanToInt(romanKeywordMatch.groupValues[2])
            if (rVal != null) {
                val isVol = romanKeywordMatch.groupValues[1].startsWith("v", ignoreCase = true) ||
                    romanKeywordMatch.groupValues[1].startsWith("b", ignoreCase = true)
                val seg = SeqSegment(rVal.toLong())
                if (isVol) volSeq.add(seg) else chSeq.add(seg)
                working = working.removeRange(romanKeywordMatch.range)
                    .replace(CLEAN_WHITESPACE_REGEX, " ")
                    .trim()
            }
        } else {
            val trailingRoman = TRAILING_ROMAN_REGEX.matchEntire(working)
            if (trailingRoman != null && trailingRoman.groupValues[1].trim().length >= 2) {
                val rVal = romanToInt(trailingRoman.groupValues[2])
                if (rVal != null && trailingSeq.isEmpty()) {
                    trailingSeq.add(SeqSegment(rVal.toLong()))
                    working = trailingRoman.groupValues[1].trim()
                }
            }
        }

        // 6. Strip trailing qualifier suffix (after numbers are removed!)
        //    Require punctuation for ambiguous words so "Dark Side" stays standalone!
        val punctSuffixMatch = PUNCT_SUFFIX_QUALIFIER_REGEX.matchEntire(working)
        if (punctSuffixMatch != null && punctSuffixMatch.groupValues[1].trim().isNotEmpty()) {
            val tag = punctSuffixMatch.groupValues[2].trim()
            val tier = classifyTier(tag)
            if (tier > seriesTier) seriesTier = tier
            if (tier >= TIER_SIDE_STORY) isDerivative = true
            if (derivativeTag == null) derivativeTag = tag
            working = punctSuffixMatch.groupValues[1].trim()
        } else {
            val bareSuffixMatch = BARE_SUFFIX_QUALIFIER_REGEX.matchEntire(working)
            if (bareSuffixMatch != null && bareSuffixMatch.groupValues[1].trim().isNotEmpty()) {
                val tag = bareSuffixMatch.groupValues[2].trim()
                val tier = classifyTier(tag)
                if (tier > seriesTier) seriesTier = tier
                if (tier >= TIER_SIDE_STORY) isDerivative = true
                if (derivativeTag == null) derivativeTag = tag
                working = bareSuffixMatch.groupValues[1].trim()
            }
        }

        // Also strip dangling explicit "Vol"/"Ch" prefixes left in working title after number removal
        working = working
            .replace(Regex("""\s*\b(?:vol(?:ume)?|ch(?:apter)?|book|part|issue|ep(?:isode)?)\.?$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .trimEnd(':', '-', '–', '—', ' ')
            .trim()

        // 7. Merge structured sequence tokens with ComicInfo metadata fallbacks
        val metaVolSeq = metadataVolume?.let { parseSegmentsFromText(it) }.orEmpty()
        val metaChSeq = metadataNumber?.let { parseSegmentsFromText(it) }.orEmpty()

        val finalVolSeq = when {
            volSeq.isNotEmpty() -> volSeq
            metaVolSeq.isNotEmpty() -> metaVolSeq
            else -> emptyList()
        }
        val finalChSeq = when {
            chSeq.isNotEmpty() -> chSeq
            trailingSeq.isNotEmpty() && !hasExplicitMarkers -> trailingSeq
            trailingSeq.isNotEmpty() && volSeq.isEmpty() -> trailingSeq
            metaChSeq.isNotEmpty() -> metaChSeq
            else -> trailingSeq
        }

        val combinedDoubles = buildList {
            finalVolSeq.forEach { add(it.toApproxDouble()) }
            finalChSeq.forEach { add(it.toApproxDouble()) }
        }

        val effectiveRootDisplay = when {
            !metadataSeries.isNullOrBlank() && !isDerivative -> cleanDisplayTitle(metadataSeries)
            working.isNotBlank() -> working
            !metadataSeries.isNullOrBlank() -> cleanDisplayTitle(metadataSeries)
            else -> displayTitle
        }

        val normalizedRoot = normalizeRoot(effectiveRootDisplay)
        val sortKey = normalizeRoot(displayTitle.replace(BRACKET_TAG_REGEX, " ").replace(PAREN_NOISE_REGEX, " "))
        val imprint = if (!isDerivative && metadataSeries.isNullOrBlank()) {
            extractImprintSplit(working)
        } else {
            null
        }

        return ParsedTitle(
            displayTitle = displayTitle,
            baseRootNormalized = normalizedRoot.ifEmpty { normalizeRoot(displayTitle) },
            baseRootDisplay = effectiveRootDisplay.ifEmpty { displayTitle },
            sortKey = sortKey.ifEmpty { normalizedRoot },
            isDerivative = isDerivative,
            derivativeTag = derivativeTag?.uppercase(Locale.ROOT),
            seriesTier = seriesTier,
            yearHint = yearHint,
            volumeSequence = finalVolSeq,
            chapterSequence = finalChSeq,
            sequenceNumbers = combinedDoubles,
            imprintPrefixNormalized = imprint?.prefixNormalized,
            imprintRightNormalized = imprint?.rightNormalized,
            imprintRightDisplay = imprint?.rightDisplay,
            imprintLabelWord = imprint?.labelWord
        )
    }

    /**
     * Resolves canonical series clusters across the library using an O(N) inverted word index
     * and sorts deterministically using the active settings.
     */
    fun clusterAndSort(
        books: List<ComicBook>,
        ignoreArticles: Boolean = true,
        ascending: Boolean = true
    ): List<ComicBook> {
        if (books.isEmpty()) return emptyList()

        val prepared = books.map { book ->
            val rawForParsing = book.displayTitle.ifBlank { book.fileName }
            PreparedBook(
                book = book,
                parsed = parse(
                    rawTitle = rawForParsing,
                    metadataSeries = book.metadataSeries,
                    metadataNumber = book.metadataNumber,
                    metadataVolume = book.metadataVolume
                )
            )
        }

        // Build canonical main-series roots from non-derivative books
        val mainRoots = LinkedHashMap<String, RootEntry>()
        val nonImprintRoots = LinkedHashMap<String, RootEntry>()
        val imprintPrefixCounts = HashMap<String, Int>()
        for (item in prepared) {
            val p = item.parsed
            if (!p.isDerivative && p.baseRootNormalized.length >= 2) {
                val entry = RootEntry(
                    key = p.baseRootNormalized,
                    display = p.baseRootDisplay,
                    tokens = p.baseRootNormalized.split(' ').filter { it.isNotEmpty() }
                )
                mainRoots.putIfAbsent(p.baseRootNormalized, entry)
                if (p.imprintRightNormalized == null) {
                    nonImprintRoots.putIfAbsent(p.baseRootNormalized, entry)
                }
            }
            p.imprintPrefixNormalized?.let { pref ->
                imprintPrefixCounts[pref] = (imprintPrefixCounts[pref] ?: 0) + 1
            }
        }

        // Index non-imprint multi-word roots by their first token for O(N) prefix discovery
        val nonImprintByFirstToken = HashMap<String, MutableList<RootEntry>>()
        for (entry in nonImprintRoots.values) {
            if (entry.tokens.size >= 2 && entry.key.length >= 6) {
                nonImprintByFirstToken.getOrPut(entry.tokens[0]) { mutableListOf() }.add(entry)
            }
        }

        // Discover canonical series roots referenced by anthology/chronicle/imprint-prefixed books
        // e.g. "wild chronicles-Darkest desire 1 to 4" paired with "Darkest desire the big black collection"
        val imprintSnapByBookId = HashMap<String, String>()
        for ((book, parsed) in prepared) {
            val rightNorm = parsed.imprintRightNormalized ?: continue
            val rightDisplay = parsed.imprintRightDisplay ?: continue
            val rightTokens = rightNorm.split(' ').filter { it.isNotEmpty() }
            if (rightTokens.size < 2 || rightNorm.length < 6) continue

            val strippedRightNorm = normalizeRoot(stripLeadingArticle(rightNorm))
            val strippedRightTokens = strippedRightNorm.split(' ').filter { it.isNotEmpty() }
            val hasLabel = parsed.imprintLabelWord != null
            val prefixCount = parsed.imprintPrefixNormalized?.let { imprintPrefixCounts[it] ?: 0 } ?: 0
            // Unlabelled prefixes shared across >= 2 books (e.g. "Star Wars: ...") are franchise roots, not wrappers
            if (!hasLabel && prefixCount >= 2) continue

            val matchedRootKey = when {
                rightNorm in nonImprintRoots -> rightNorm
                strippedRightTokens.size >= 2 && strippedRightNorm in nonImprintRoots -> strippedRightNorm
                hasLeadingPrefixMatch(rightTokens, nonImprintByFirstToken) -> rightNorm
                strippedRightTokens.size >= 2 &&
                    strippedRightNorm.length >= 6 &&
                    hasLeadingPrefixMatch(strippedRightTokens, nonImprintByFirstToken) -> strippedRightNorm
                else -> null
            }

            if (matchedRootKey != null) {
                val entry = mainRoots.getOrPut(matchedRootKey) {
                    val display = if (matchedRootKey == strippedRightNorm) {
                        stripLeadingArticle(rightDisplay)
                    } else {
                        rightDisplay
                    }
                    RootEntry(
                        key = matchedRootKey,
                        display = display,
                        tokens = matchedRootKey.split(' ').filter { it.isNotEmpty() }
                    )
                }
                nonImprintRoots.putIfAbsent(entry.key, entry)
                imprintSnapByBookId[book.id] = entry.key
            }
        }

        // Build inverted word -> canonical roots index (longest roots first for best-fit match)
        val invertedIndex = HashMap<String, MutableList<RootEntry>>()
        val multiWordRootsByFirstToken = HashMap<String, MutableList<RootEntry>>()
        val sortedEntries = mainRoots.values.sortedByDescending { it.key.length }
        for (entry in sortedEntries) {
            // Only let roots >= 3 chars act as parent targets for derivative token snapping
            if (entry.key.length < 3) continue
            for (token in entry.tokens.distinct()) {
                invertedIndex.getOrPut(token) { mutableListOf() }.add(entry)
            }
            if (entry.tokens.size >= 2 && entry.key.length >= 6) {
                multiWordRootsByFirstToken.getOrPut(entry.tokens[0]) { mutableListOf() }.add(entry)
            }
        }

        // Snap each book safely into its canonical cluster
        val parsedById = HashMap<String, ParsedTitle>(prepared.size)
        val clustered = prepared.map { (book, parsed) ->
            parsedById[book.id] = parsed
            val imprintTarget = imprintSnapByBookId[book.id]
            val matchedKey = when {
                // Imprint/chronicle-wrapped book matched a canonical parent series root
                imprintTarget != null -> imprintTarget

                // Exact root match (always preferred for both main & derivative)
                parsed.baseRootNormalized in mainRoots -> {
                    // Compilations/collections with descriptive subtitles (e.g. "Darkest desire the big black collection")
                    // snap to a multi-word canonical root prefix when one exists
                    if (parsed.seriesTier == TIER_COMPILATION) {
                        findBestLeadingMultiWordRoot(parsed.baseRootNormalized, multiWordRootsByFirstToken)
                            ?: parsed.baseRootNormalized
                    } else {
                        parsed.baseRootNormalized
                    }
                }

                // Compilation/collection books snap to longest multi-word canonical root prefix
                parsed.seriesTier == TIER_COMPILATION ->
                    findBestLeadingMultiWordRoot(parsed.baseRootNormalized, multiWordRootsByFirstToken)
                        ?: parsed.baseRootNormalized

                // Derivative books snap to the longest whole-token parent series root
                parsed.isDerivative -> findBestParentRoot(parsed, invertedIndex) ?: parsed.baseRootNormalized

                // Non-derivative books NEVER greedily merge by substring (prevents "One" grabbing "One Piece"!)
                else -> parsed.baseRootNormalized
            }

            val clusterDisplay = mainRoots[matchedKey]?.display ?: parsed.baseRootDisplay
            val isSnappedImprint = imprintTarget != null
            val finalIsDerivative = parsed.isDerivative || isSnappedImprint
            val finalTier = if (isSnappedImprint && parsed.seriesTier < TIER_SIDE_STORY) {
                TIER_SIDE_STORY
            } else {
                parsed.seriesTier
            }
            val finalTag = when {
                parsed.derivativeTag != null -> parsed.derivativeTag
                isSnappedImprint -> (parsed.imprintLabelWord ?: "ANTHOLOGY").uppercase(Locale.ROOT)
                else -> null
            }

            book.copy(
                displayTitle = parsed.displayTitle,
                seriesCluster = matchedKey,
                seriesClusterDisplay = clusterDisplay,
                isDerivative = finalIsDerivative,
                derivativeTag = finalTag,
                seriesTier = finalTier,
                sortKey = parsed.sortKey,
                yearHint = parsed.yearHint,
                sequenceNumbers = parsed.sequenceNumbers
            )
        }

        val comparator = smartComparator(ignoreArticles = ignoreArticles, ascending = ascending, parsedCache = parsedById)
        return clustered.sortedWith(comparator)
    }

    /**
     * Sorts already-clustered books in Smart Series mode instantaneously in memory.
     */
    fun sortSmart(
        books: List<ComicBook>,
        ignoreArticles: Boolean = true,
        ascending: Boolean = true
    ): List<ComicBook> {
        if (books.size <= 1) return books
        return books.sortedWith(smartComparator(ignoreArticles = ignoreArticles, ascending = ascending))
    }

    /**
     * Sorts books in refined A–Z Natural mode (noise-stripped, article-optional, Unicode-collated,
     * Roman-numeral and decimal-aware).
     */
    fun sortAlphaNatural(
        books: List<ComicBook>,
        ignoreArticles: Boolean = true,
        ascending: Boolean = true
    ): List<ComicBook> {
        if (books.size <= 1) return books
        val parsedCache = books.associate { b ->
            b.id to parse(
                rawTitle = b.displayTitle.ifBlank { b.fileName },
                metadataSeries = b.metadataSeries,
                metadataNumber = b.metadataNumber,
                metadataVolume = b.metadataVolume
            )
        }
        return books.sortedWith(alphaNaturalComparator(ignoreArticles, ascending, parsedCache))
    }

    /**
     * Default ascending Smart Series comparator (keeps backward compatibility for direct callers/tests).
     */
    val smartComparator: Comparator<ComicBook> = smartComparator(ignoreArticles = true, ascending = true)

    fun smartComparator(
        ignoreArticles: Boolean = true,
        ascending: Boolean = true,
        parsedCache: Map<String, ParsedTitle>? = null
    ): Comparator<ComicBook> {
        val base = Comparator<ComicBook> { a, b ->
            val keyA = maybeStripArticle(a.seriesCluster.ifBlank { a.displayTitle }, ignoreArticles)
            val keyB = maybeStripArticle(b.seriesCluster.ifBlank { b.displayTitle }, ignoreArticles)

            // 1. Canonical series cluster (Unicode-collated)
            val clusterCmp = compareNaturalStrings(keyA, keyB)
            if (clusterCmp != 0) return@Comparator clusterCmp

            // 2. 4-tier hierarchy: Main (0) -> Omnibus/Deluxe (1) -> Side/Gaiden/Special (2) -> Parody/Ref (3)
            val tierA = if (a.seriesTier == 0 && a.isDerivative) TIER_SIDE_STORY else a.seriesTier
            val tierB = if (b.seriesTier == 0 && b.isDerivative) TIER_SIDE_STORY else b.seriesTier
            val tierCmp = tierA.compareTo(tierB)
            if (tierCmp != 0) return@Comparator tierCmp

            // 3. Precise structured volume/chapter/suffix sequence (9.2 < 9.5 < 9.11, 5 < 5a < 5b)
            val parsedA = parsedCache?.get(a.id)
            val parsedB = parsedCache?.get(b.id)
            val seqCmp = if (parsedA != null && parsedB != null) {
                compareParsedSequences(parsedA, parsedB)
            } else {
                compareSequences(a.sequenceNumbers, b.sequenceNumbers)
            }
            if (seqCmp != 0) return@Comparator seqCmp

            // 4. Publication year tie-breaker (un-yeared before yeared, older before newer)
            val yearCmp = compareNullableInts(a.yearHint, b.yearHint)
            if (yearCmp != 0) return@Comparator yearCmp

            // 5. Display title natural fallback
            val titleCmp = compareNaturalStrings(
                maybeStripArticle(a.displayTitle, ignoreArticles),
                maybeStripArticle(b.displayTitle, ignoreArticles)
            )
            if (titleCmp != 0) return@Comparator titleCmp

            // 6. Final deterministic tie-breaker
            a.id.compareTo(b.id)
        }
        return if (ascending) base else base.reversed()
    }

    fun alphaNaturalComparator(
        ignoreArticles: Boolean = true,
        ascending: Boolean = true,
        parsedCache: Map<String, ParsedTitle>? = null
    ): Comparator<ComicBook> {
        val base = Comparator<ComicBook> { a, b ->
            val pA = parsedCache?.get(a.id)
            val pB = parsedCache?.get(b.id)

            // Clean noise-stripped sort title with Roman numeral & article normalization
            val normA = buildAlphaSortBase(a, pA, ignoreArticles)
            val normB = buildAlphaSortBase(b, pB, ignoreArticles)
            val rootCmp = compareNaturalStrings(normA, normB)
            if (rootCmp != 0) return@Comparator rootCmp

            // Precise volume/chapter/suffix sequence when base titles match
            val seqCmp = if (pA != null && pB != null) {
                compareParsedSequences(pA, pB)
            } else {
                compareSequences(a.sequenceNumbers, b.sequenceNumbers)
            }
            if (seqCmp != 0) return@Comparator seqCmp

            val yearCmp = compareNullableInts(a.yearHint, b.yearHint)
            if (yearCmp != 0) return@Comparator yearCmp

            val dispCmp = compareNaturalStrings(a.displayTitle, b.displayTitle)
            if (dispCmp != 0) return@Comparator dispCmp

            a.id.compareTo(b.id)
        }
        return if (ascending) base else base.reversed()
    }

    private fun buildAlphaSortBase(book: ComicBook, parsed: ParsedTitle?, ignoreArticles: Boolean): String {
        val raw = if (parsed != null) {
            // Re-assemble clean noise-stripped text without losing derivative prefixes in A–Z mode
            val base = book.displayTitle
                .replace(PAREN_YEAR_REGEX, " ")
                .replace(BRACKET_TAG_REGEX, " ")
                .replace(PAREN_NOISE_REGEX, " ")
            // Replace Roman numerals safely only in trailing/keyword positions
            var normalized = KEYWORD_ROMAN_REGEX.replace(base) { m ->
                val v = romanToInt(m.groupValues[2])
                if (v != null) "${m.groupValues[1]} $v" else m.value
            }
            val trailingRoman = TRAILING_ROMAN_REGEX.matchEntire(normalized.trim())
            if (trailingRoman != null && trailingRoman.groupValues[1].trim().length >= 2) {
                val v = romanToInt(trailingRoman.groupValues[2])
                if (v != null) normalized = "${trailingRoman.groupValues[1].trim()} $v"
            }
            normalizeRoot(normalized)
        } else {
            book.sortKey.ifBlank { normalizeRoot(book.displayTitle) }
        }
        return maybeStripArticle(raw, ignoreArticles)
    }

    private fun findBestParentRoot(
        parsed: ParsedTitle,
        invertedIndex: Map<String, List<RootEntry>>
    ): String? {
        val rootTokens = parsed.baseRootNormalized.split(' ').filter { it.isNotEmpty() }
        val fullTokens = parsed.sortKey.split(' ').filter { it.isNotEmpty() }
        val searchTokens = (rootTokens + fullTokens).distinct()

        val candidates = LinkedHashMap<String, RootEntry>()
        for (tok in searchTokens) {
            invertedIndex[tok]?.forEach { entry ->
                candidates.putIfAbsent(entry.key, entry)
            }
        }
        if (candidates.isEmpty()) return null

        // Longest whole-token contiguous match wins
        return candidates.values
            .sortedByDescending { it.key.length }
            .firstOrNull { entry ->
                containsTokenSequence(rootTokens, entry.tokens) ||
                    containsTokenSequence(fullTokens, entry.tokens)
            }?.key
    }

    private fun containsTokenSequence(haystack: List<String>, needle: List<String>): Boolean {
        if (needle.isEmpty() || needle.size > haystack.size) return false
        for (start in 0..(haystack.size - needle.size)) {
            var matched = true
            for (j in needle.indices) {
                if (!haystack[start + j].equals(needle[j], ignoreCase = true)) {
                    matched = false
                    break
                }
            }
            if (matched) return true
        }
        return false
    }

    private fun startsWithTokens(haystack: List<String>, prefix: List<String>): Boolean {
        if (prefix.isEmpty() || prefix.size > haystack.size) return false
        for (i in prefix.indices) {
            if (!haystack[i].equals(prefix[i], ignoreCase = true)) return false
        }
        return true
    }

    private fun hasLeadingPrefixMatch(
        prefixTokens: List<String>,
        rootsByFirstToken: Map<String, List<RootEntry>>
    ): Boolean {
        val candidates = rootsByFirstToken[prefixTokens[0]] ?: return false
        return candidates.any { entry ->
            entry.tokens.size >= prefixTokens.size && startsWithTokens(entry.tokens, prefixTokens)
        }
    }

    private fun findBestLeadingMultiWordRoot(
        normalizedRoot: String,
        multiWordRootsByFirstToken: Map<String, List<RootEntry>>
    ): String? {
        val tokens = normalizedRoot.split(' ').filter { it.isNotEmpty() }
        if (tokens.size < 2) return null
        val candidates = multiWordRootsByFirstToken[tokens[0]] ?: return null
        return candidates
            .firstOrNull { entry ->
                entry.tokens.size < tokens.size && startsWithTokens(tokens, entry.tokens)
            }?.key
    }

    /**
     * Detects anthology/chronicle/imprint wrapper prefixes separated by "-", "–", "—", or ":"
     * (even without surrounding spaces, e.g. "wild chronicles-Darkest desire").
     * Safely ignores single-word hyphenated titles like "Spider-Man", "One-Shot", or "X-Men".
     */
    private fun extractImprintSplit(working: String): ImprintSplit? {
        val match = IMPRINT_SEPARATOR_REGEX.matchEntire(working.trim()) ?: return null
        val leftRaw = match.groupValues[1].trim()
        val rightRaw = match.groupValues[2].trim()
        val leftNorm = normalizeRoot(leftRaw)
        val rightNorm = normalizeRoot(rightRaw)
        if (leftNorm.isEmpty() || rightNorm.length < 6) return null

        val leftTokens = leftNorm.split(' ').filter { it.isNotEmpty() }
        val rightTokens = rightNorm.split(' ').filter { it.isNotEmpty() }
        if (rightTokens.size < 2) return null

        val labelWord = leftTokens.firstOrNull { it in IMPRINT_LABEL_WORDS }
        // Single-word left side without an imprint/anthology label (e.g. "Spider-Man") is NOT a wrapper prefix
        if (leftTokens.size < 2 && labelWord == null) return null

        return ImprintSplit(
            prefixNormalized = leftNorm,
            rightNormalized = rightNorm,
            rightDisplay = rightRaw,
            labelWord = labelWord
        )
    }

    private fun compareParsedSequences(a: ParsedTitle, b: ParsedTitle): Int {
        // Compare volume slots separately ONLY when both books actually carry volume numbers;
        // otherwise compare their primary sequence naturally (e.g. #1 < Vol. 02 < Vol. 10 < Ch. 10.5).
        if (a.volumeSequence.isNotEmpty() && b.volumeSequence.isNotEmpty()) {
            val volCmp = compareSegmentLists(a.volumeSequence, b.volumeSequence)
            if (volCmp != 0) return volCmp
            return compareSegmentLists(a.chapterSequence, b.chapterSequence)
        }
        val combinedA = if (a.volumeSequence.isNotEmpty()) a.volumeSequence + a.chapterSequence else a.chapterSequence
        val combinedB = if (b.volumeSequence.isNotEmpty()) b.volumeSequence + b.chapterSequence else b.chapterSequence
        return compareSegmentLists(combinedA, combinedB)
    }

    private fun compareSegmentLists(a: List<SeqSegment>, b: List<SeqSegment>): Int {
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

    private fun compareNullableInts(a: Int?, b: Int?): Int {
        if (a == null && b == null) return 0
        if (a == null) return -1
        if (b == null) return 1
        return a.compareTo(b)
    }

    /**
     * Locale-aware, Unicode-collated natural string comparator.
     * Handles accents (Éden beside E), decimal chunks (9.2 < 9.11), leading zeros, and suffix letters (5a < 5b).
     */
    fun compareNaturalStrings(a: String, b: String): Int {
        val pCol = primaryCollator.get()!!
        var ia = 0
        var ib = 0
        val la = a.length
        val lb = b.length

        while (ia < la && ib < lb) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isWhitespace() || cb.isWhitespace()) {
                // Respect whitespace word boundaries so "A Silent Voice" precedes "Aria"
                // (java.text.Collator ignores spaces at PRIMARY strength).
                if (ca.isWhitespace() && cb.isWhitespace()) {
                    while (ia < la && a[ia].isWhitespace()) ia++
                    while (ib < lb && b[ib].isWhitespace()) ib++
                } else {
                    return if (ca.isWhitespace()) -1 else 1
                }
            } else if (ca.isDigit() && cb.isDigit()) {
                val startA = ia
                val startB = ib
                while (ia < la && a[ia].isDigit()) ia++
                while (ib < lb && b[ib].isDigit()) ib++
                val numA = a.substring(startA, ia).trimStart('0').ifEmpty { "0" }
                val numB = b.substring(startB, ib).trimStart('0').ifEmpty { "0" }
                if (numA.length != numB.length) return numA.length.compareTo(numB.length)
                val numCmp = numA.compareTo(numB)
                if (numCmp != 0) return numCmp

                // Check decimal minor segment directly if both have ".digits" (so 9.2 < 9.11!)
                val hasDotA = ia + 1 < la && a[ia] == '.' && a[ia + 1].isDigit()
                val hasDotB = ib + 1 < lb && b[ib] == '.' && b[ib + 1].isDigit()
                if (hasDotA && hasDotB) {
                    ia++; ib++
                    val mStartA = ia; val mStartB = ib
                    while (ia < la && a[ia].isDigit()) ia++
                    while (ib < lb && b[ib].isDigit()) ib++
                    val mA = a.substring(mStartA, ia).trimStart('0').ifEmpty { "0" }
                    val mB = b.substring(mStartB, ib).trimStart('0').ifEmpty { "0" }
                    if (mA.length != mB.length) return mA.length.compareTo(mB.length)
                    val mCmp = mA.compareTo(mB)
                    if (mCmp != 0) return mCmp
                }
            } else {
                val startA = ia
                val startB = ib
                while (ia < la && !a[ia].isDigit() && !a[ia].isWhitespace()) ia++
                while (ib < lb && !b[ib].isDigit() && !b[ib].isWhitespace()) ib++
                val chunkA = a.substring(startA, ia)
                val chunkB = b.substring(startB, ib)
                val cmp = pCol.compare(chunkA, chunkB)
                if (cmp != 0) return cmp
            }
        }

        val lenCmp = (la - ia).compareTo(lb - ib)
        if (lenCmp != 0) return lenCmp

        // Stable accent/case secondary tie-breaker
        val sCol = secondaryCollator.get()!!
        val secCmp = sCol.compare(a, b)
        if (secCmp != 0) return secCmp
        return a.compareTo(b)
    }

    private fun maybeStripArticle(text: String, ignoreArticles: Boolean): String {
        return if (ignoreArticles) stripLeadingArticle(text) else text
    }

    private fun classifyTier(qualifier: String): Int {
        val norm = qualifier.lowercase(Locale.ROOT).trim()
        return when {
            COMPILATION_WORDS.any { it == norm } -> TIER_COMPILATION
            PARODY_REF_WORDS.any { it == norm } -> TIER_PARODY_OR_REF
            else -> TIER_SIDE_STORY
        }
    }

    private fun parseSegment(rawNum: String, rawSuffix: String): SeqSegment? {
        if (rawNum.isBlank()) return null
        return if ('.' in rawNum) {
            val majorStr = rawNum.substringBefore('.')
            val minorStr = rawNum.substringAfter('.')
            val major = majorStr.toLongOrNull() ?: return null
            val minor = minorStr.toLongOrNull() ?: 0L
            SeqSegment(major = major, minor = minor, hasMinor = true, suffix = rawSuffix.lowercase(Locale.ROOT))
        } else {
            val major = rawNum.toLongOrNull() ?: return null
            SeqSegment(major = major, suffix = rawSuffix.lowercase(Locale.ROOT))
        }
    }

    private fun parseSegmentsFromText(text: String): List<SeqSegment> {
        return NUMBER_TOKEN_REGEX.findAll(text)
            .mapNotNull { m -> parseSegment(m.groupValues[1], m.groupValues[2]) }
            .toList()
    }

    internal fun romanToInt(raw: String): Int? {
        val s = raw.uppercase(Locale.ROOT).trim()
        if (s.isEmpty()) return null
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50)
        var total = 0
        var prev = 0
        for (i in s.lastIndex downTo 0) {
            val v = values[s[i]] ?: return null
            total += if (v < prev) -v else v
            prev = v
        }
        return total.takeIf { it in 1..49 }
    }

    private fun normalizeRoot(text: String): String {
        return text
            .lowercase(Locale.ROOT)
            .replace(PUNCT_NORMALIZE_REGEX, " ")
            .replace(CLEAN_WHITESPACE_REGEX, " ")
            .trim()
    }
}

package com.example.ui.reader

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.archive.ComicBookReader
import com.example.data.model.AppSettings
import com.example.data.model.ComicBook
import com.example.data.model.ComicChapter
import com.example.data.model.ReaderMode
import com.example.data.storage.PageBitmapCache
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassHudPill
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalGlassPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(
    book: ComicBook,
    settings: AppSettings,
    onBack: () -> Unit,
    onToggleReaderMode: (ReaderMode) -> Unit,
    onToggleMangaRtl: (Boolean) -> Unit,
    onProgressChanged: (bookId: String, pageIndex: Int, pageCount: Int, immediate: Boolean) -> Unit,
    onMetadataLoaded: (
        bookId: String,
        pageCount: Int,
        chapters: List<ComicChapter>,
        metaSeries: String?,
        metaNumber: String?,
        metaVolume: String?,
        isMangaHint: Boolean
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalGlassPalette.current
    val density = LocalDensity.current
    val bitmapCache = remember(book.id) { PageBitmapCache() }

    var reader by remember(book.id) { mutableStateOf<ComicBookReader?>(null) }
    val pageLoader = remember(book.id, reader) {
        reader?.let { PriorityPageLoader(book.id, it, bitmapCache) }
    }
    var loadError by remember(book.id) { mutableStateOf<String?>(null) }
    var isLoading by remember(book.id) { mutableStateOf(true) }
    var pageCount by remember(book.id) { mutableIntStateOf(book.pageCount) }
    var chapters by remember(book.id) { mutableStateOf(book.chapters) }
    val currentPageState = remember(book.id) { mutableIntStateOf(book.currentPage.coerceAtLeast(0)) }
    val hudVisibleState = remember { mutableStateOf(true) }
    val sliderDragPageState = remember { mutableStateOf<Float?>(null) }

    // Measured width without BoxWithConstraints subcomposition overhead
    var measuredWidthPx by remember { mutableIntStateOf(0) }
    val fallbackWidthPx = remember(density, context) {
        context.resources.displayMetrics.widthPixels.coerceIn(480, 1600)
    }
    // Quantize width to 64px buckets so tiny inset changes never invalidate the bitmap cache
    val targetWidthPx = remember(measuredWidthPx, fallbackWidthPx) {
        val raw = if (measuredWidthPx > 0) measuredWidthPx else fallbackWidthPx
        (((raw + 31) / 64) * 64).coerceIn(480, 1600)
    }

    // Safe back handling to flush current page immediately & return to library
    BackHandler {
        if (pageCount > 0) {
            onProgressChanged(book.id, currentPageState.intValue.coerceIn(0, pageCount - 1), pageCount, true)
        }
        onBack()
    }

    // Open archive/PDF reader safely on IO dispatcher
    LaunchedEffect(book.id) {
        isLoading = true
        loadError = null
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                ComicBookReader.open(context, Uri.parse(book.uriString), book.format)
            }
        }
        opened.onSuccess { instance ->
            reader = instance
            pageCount = instance.pageCount
            if (instance.chapters.isNotEmpty()) {
                chapters = instance.chapters
            }
            if (instance.pageCount > 0) {
                currentPageState.intValue = currentPageState.intValue.coerceIn(0, instance.pageCount - 1)
            } else {
                loadError = "No readable pages found inside this file."
            }
            onMetadataLoaded(
                book.id,
                instance.pageCount,
                instance.chapters,
                instance.metadata?.series,
                instance.metadata?.number,
                instance.metadata?.volume,
                instance.metadata?.isMangaRtl ?: false
            )
            isLoading = false
        }.onFailure { err ->
            loadError = err.localizedMessage ?: "Failed to open ${book.format.extensionLabel} file."
            isLoading = false
        }
    }

    // Start fast header-only aspect ratio pre-scan once the book is opened
    LaunchedEffect(pageLoader) {
        pageLoader?.startAspectRatioScan()
    }

    DisposableEffect(book.id, pageLoader) {
        onDispose {
            pageLoader?.dispose()
        }
    }

    DisposableEffect(book.id) {
        onDispose {
            if (pageCount > 0) {
                onProgressChanged(book.id, currentPageState.intValue.coerceIn(0, pageCount - 1), pageCount, true)
            }
            reader?.close()
            reader = null
            bitmapCache.clear()
        }
    }

    val canvasBg = remember(settings.themeMode) {
        when (settings.themeMode) {
            AppThemeMode.AMOLED -> Color.Black
            AppThemeMode.DARK -> Color(0xFF06080E)
            AppThemeMode.LIGHT -> Color(0xFFE7ECF3)
        }
    }

    val onPageUpdated: (Int) -> Unit = remember(book.id, pageCount, onProgressChanged) {
        { idx ->
            val safeIdx = idx.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (currentPageState.intValue != safeIdx) {
                currentPageState.intValue = safeIdx
                onProgressChanged(book.id, safeIdx, pageCount, false)
            }
        }
    }

    val onBackAndFlush: () -> Unit = remember(book.id, pageCount, onProgressChanged, onBack) {
        {
            if (pageCount > 0) {
                onProgressChanged(book.id, currentPageState.intValue.coerceIn(0, pageCount - 1), pageCount, true)
            }
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBg)
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.width != measuredWidthPx) {
                    measuredWidthPx = sz.width
                }
            }
    ) {
        when {
            isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp)
                    Text(
                        text = "Opening ${book.format.extensionLabel}…",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary
                    )
                }
            }

            loadError != null -> {
                GlassCard(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .widthIn(max = 400.dp),
                    cornerRadius = 26.dp
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = palette.danger,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "Could not open book",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary
                        )
                        Text(
                            text = loadError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onBack,
                            shape = RoundedCornerShape(22.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.pillSelectedText
                            )
                        ) {
                            Text(stringResource(R.string.action_back_to_library))
                        }
                    }
                }
            }

            pageLoader != null && pageCount > 0 -> {
                val activeLoader = pageLoader
                val initialPage = remember(book.id) { currentPageState.intValue }

                ZoomableReaderContainer(
                    onSingleTap = { normalizedX ->
                        if (settings.readerMode == ReaderMode.PAGED) {
                            when {
                                normalizedX < 0.28f -> {
                                    val delta = if (settings.mangaRtl) 1 else -1
                                    onPageUpdated(currentPageState.intValue + delta)
                                }
                                normalizedX > 0.72f -> {
                                    val delta = if (settings.mangaRtl) -1 else 1
                                    onPageUpdated(currentPageState.intValue + delta)
                                }
                                else -> hudVisibleState.value = !hudVisibleState.value
                            }
                        } else {
                            hudVisibleState.value = !hudVisibleState.value
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (settings.readerMode == ReaderMode.VERTICAL) {
                        VerticalContinuousStrip(
                            bookId = book.id,
                            pageLoader = activeLoader,
                            pageCount = pageCount,
                            initialPage = initialPage,
                            targetWidthPx = targetWidthPx,
                            onCurrentPageChanged = onPageUpdated,
                            onBackToLibrary = {
                                onProgressChanged(book.id, (pageCount - 1).coerceAtLeast(0), pageCount, true)
                                onBack()
                            },
                            jumpToPageState = sliderDragPageState
                        )
                    } else {
                        PagedComicReader(
                            bookId = book.id,
                            pageLoader = activeLoader,
                            pageCount = pageCount,
                            currentPageState = currentPageState,
                            mangaRtl = settings.mangaRtl,
                            targetWidthPx = targetWidthPx,
                            onCurrentPageChanged = onPageUpdated
                        )
                    }
                }
            }
        }

        // Isolated HUD overlay leaf scope so page-index ticks never recompose the comic list/pager
        ReaderHudOverlay(
            book = book,
            settings = settings,
            pageCount = pageCount,
            chapters = chapters,
            currentPageState = currentPageState,
            hudVisibleState = hudVisibleState,
            sliderDragPageState = sliderDragPageState,
            onBack = onBackAndFlush,
            onToggleReaderMode = onToggleReaderMode,
            onToggleMangaRtl = onToggleMangaRtl,
            onScrubberCommitted = { target ->
                onPageUpdated(target)
                if (settings.readerMode == ReaderMode.PAGED) {
                    sliderDragPageState.value = null
                }
            }
        )
    }
}

@Composable
private fun ReaderHudOverlay(
    book: ComicBook,
    settings: AppSettings,
    pageCount: Int,
    chapters: List<ComicChapter>,
    currentPageState: androidx.compose.runtime.MutableIntState,
    hudVisibleState: androidx.compose.runtime.MutableState<Boolean>,
    sliderDragPageState: androidx.compose.runtime.MutableState<Float?>,
    onBack: () -> Unit,
    onToggleReaderMode: (ReaderMode) -> Unit,
    onToggleMangaRtl: (Boolean) -> Unit,
    onScrubberCommitted: (Int) -> Unit
) {
    val palette = LocalGlassPalette.current
    val hudVisible = hudVisibleState.value
    val currentPage = currentPageState.intValue
    val sliderDragPage = sliderDragPageState.value

    val displayPageIndex = sliderDragPage?.roundToInt()?.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        ?: currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))

    val progressFraction = if (pageCount <= 1) {
        if (pageCount == 1) 1f else 0f
    } else {
        (displayPageIndex.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
    }

    val percent = (progressFraction * 100f).roundToInt()
    val pagesLeft = (pageCount - (displayPageIndex + 1)).coerceAtLeast(0)
    val chapterInfo = remember(chapters, displayPageIndex) {
        if (chapters.size <= 1) null
        else {
            val idx = chapters.indexOfLast { displayPageIndex >= it.startPageIndex }.coerceAtLeast(0)
            Triple(idx + 1, chapters.size, chapters[idx].title)
        }
    }
    val progressBrush = remember(palette) {
        Brush.horizontalGradient(listOf(palette.accent, palette.secondaryAccent))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Toggleable ultra-thin 2dp progress line when HUD is hidden
        if (!hudVisible && settings.showThinProgressLine && pageCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(2.dp)
                    .background(Color(0x33FFFFFF))
                    .testTag("thin_progress_line")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction.coerceAtLeast(0.01f))
                        .background(progressBrush)
                )
            }
        }

        // Top Floating Glass HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            GlassHudPill(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                cornerRadius = 26.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("reader_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = palette.textPrimary
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                    ) {
                        Text(
                            text = book.displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = chapterInfo?.let { (cur, total, name) ->
                            "Ch $cur/$total • $name"
                        } ?: "${book.format.extensionLabel} • ${if (settings.readerMode == ReaderMode.VERTICAL) "Continuous" else if (settings.mangaRtl) "Paged RTL" else "Paged LTR"}"
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (settings.readerMode == ReaderMode.PAGED) {
                        val rtlShape = remember { RoundedCornerShape(16.dp) }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(rtlShape)
                                .background(if (settings.mangaRtl) palette.accentSoft else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (settings.mangaRtl) palette.accent else palette.glassBorderSubtle,
                                    rtlShape
                                )
                                .clickable(role = Role.Switch) { onToggleMangaRtl(!settings.mangaRtl) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("reader_rtl_toggle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = stringResource(R.string.cd_toggle_rtl),
                                    tint = if (settings.mangaRtl) palette.accent else palette.textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (settings.mangaRtl) "RTL" else "LTR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (settings.mangaRtl) palette.accent else palette.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                    }

                    val modeShape = remember { RoundedCornerShape(18.dp) }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(modeShape)
                            .background(palette.accent)
                            .clickable(role = Role.Button) {
                                val next = if (settings.readerMode == ReaderMode.VERTICAL) {
                                    ReaderMode.PAGED
                                } else {
                                    ReaderMode.VERTICAL
                                }
                                onToggleReaderMode(next)
                            }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                            .testTag("reader_mode_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (settings.readerMode == ReaderMode.VERTICAL) {
                                    Icons.Rounded.ViewAgenda
                                } else {
                                    Icons.Rounded.AutoStories
                                },
                                contentDescription = stringResource(R.string.cd_toggle_mode),
                                tint = palette.pillSelectedText,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = settings.readerMode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.pillSelectedText
                            )
                        }
                    }
                }
            }
        }

        // Bottom Floating Glass HUD with interactive scrubber slider
        AnimatedVisibility(
            visible = hudVisible && pageCount > 0,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            GlassHudPill(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                cornerRadius = 26.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Page ${displayPageIndex + 1} / $pageCount ($percent%) • $pagesLeft page${if (pagesLeft == 1) "" else "s"} left",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_progress_text")
                        )

                        if (chapterInfo != null) {
                            val (chIdx, chTotal, _) = chapterInfo
                            val chLeft = (chTotal - chIdx).coerceAtLeast(0)
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.accentSoft)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Ch $chIdx/$chTotal • $chLeft ch left",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                    modifier = Modifier.testTag("reader_chapter_text")
                                )
                            }
                        }
                    }

                    if (pageCount > 1) {
                        Slider(
                            value = sliderDragPage ?: currentPage.toFloat(),
                            onValueChange = { value ->
                                sliderDragPageState.value = value
                            },
                            onValueChangeFinished = {
                                val target = sliderDragPageState.value?.roundToInt()?.coerceIn(0, pageCount - 1) ?: currentPage
                                onScrubberCommitted(target)
                            },
                            valueRange = 0f..(pageCount - 1).toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.progressTrack
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reader_scrubber_slider")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalContinuousStrip(
    bookId: String,
    pageLoader: PriorityPageLoader,
    pageCount: Int,
    initialPage: Int,
    targetWidthPx: Int,
    onCurrentPageChanged: (Int) -> Unit,
    onBackToLibrary: () -> Unit,
    jumpToPageState: androidx.compose.runtime.MutableState<Float?>
) {
    val palette = LocalGlassPalette.current
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceIn(0, pageCount - 1))

    // Handle interactive scrubber jump isolated from the rest of the reader
    val pendingJump = jumpToPageState.value?.roundToInt()
    LaunchedEffect(pendingJump) {
        if (pendingJump != null) {
            listState.scrollToItem(pendingJump.coerceIn(0, pageCount - 1))
            jumpToPageState.value = null
        }
    }

    // Zero-allocation dominant page tracker + priority viewport cancellation/prefetch
    LaunchedEffect(listState, pageLoader, pageCount, targetWidthPx) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                0
            } else {
                val center = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                var bestIdx = -1
                var bestDist = Int.MAX_VALUE
                for (i in visible.indices) {
                    val info = visible[i]
                    if (info.index < pageCount) {
                        val itemCenter = info.offset + info.size / 2
                        val dist = abs(itemCenter - center)
                        if (dist < bestDist) {
                            bestDist = dist
                            bestIdx = info.index
                        }
                    }
                }
                if (bestIdx >= 0) bestIdx else listState.firstVisibleItemIndex.coerceAtMost(pageCount - 1)
            }
        }
            .distinctUntilChanged()
            .collect { idx ->
                val safeIdx = idx.coerceIn(0, pageCount - 1)
                pageLoader.updateViewport(safeIdx, pageCount, targetWidthPx)
                onCurrentPageChanged(safeIdx)
            }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("vertical_reader_list"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items(
            count = pageCount,
            key = { pageIndex -> "${bookId}_p_$pageIndex" },
            contentType = { "comic_page" }
        ) { pageIndex ->
            ComicPageItem(
                bookId = bookId,
                pageLoader = pageLoader,
                pageIndex = pageIndex,
                pageCount = pageCount,
                targetWidthPx = targetWidthPx,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Strict end-of-book boundary — never auto-jump into the next book
        item(key = "end_of_book_card", contentType = "end_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 48.dp)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .testTag("end_of_book_card"),
                    cornerRadius = 26.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = stringResource(R.string.end_of_book_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary
                        )
                        Text(
                            text = stringResource(R.string.end_of_book_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = onBackToLibrary,
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.pillSelectedText
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("end_back_to_library_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_back_to_library),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagedComicReader(
    bookId: String,
    pageLoader: PriorityPageLoader,
    pageCount: Int,
    currentPageState: androidx.compose.runtime.MutableIntState,
    mangaRtl: Boolean,
    targetWidthPx: Int,
    onCurrentPageChanged: (Int) -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = currentPageState.intValue.coerceIn(0, pageCount - 1),
        pageCount = { pageCount }
    )

    // Sync external scrubber or tap-zone page changes into pager
    val requestedPage = currentPageState.intValue
    LaunchedEffect(requestedPage) {
        val target = requestedPage.coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState, pageLoader, pageCount, targetWidthPx) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                pageLoader.updateViewport(page, pageCount, targetWidthPx)
                onCurrentPageChanged(page)
            }
    }

    HorizontalPager(
        state = pagerState,
        reverseLayout = mangaRtl,
        beyondViewportPageCount = 1,
        modifier = Modifier
            .fillMaxSize()
            .testTag("paged_reader_pager")
    ) { pageIndex ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            ComicPageItem(
                bookId = bookId,
                pageLoader = pageLoader,
                pageIndex = pageIndex,
                pageCount = pageCount,
                targetWidthPx = targetWidthPx,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun ComicPageItem(
    bookId: String,
    pageLoader: PriorityPageLoader,
    pageIndex: Int,
    pageCount: Int,
    targetWidthPx: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val cachedImmediate = remember(bookId, pageIndex, targetWidthPx, pageLoader) {
        pageLoader.getCached(pageIndex, targetWidthPx)
    }

    val pageState by produceState<PageBitmapCache.CachedPage?>(
        initialValue = cachedImmediate,
        key1 = pageLoader,
        key2 = pageIndex,
        key3 = targetWidthPx
    ) {
        if (value == null) {
            val loaded = pageLoader.loadPage(pageIndex, targetWidthPx)
            if (loaded != null) {
                value = loaded
            }
        }
    }

    val cached = pageState
    val lockedRatio = pageLoader.aspectRatios[pageIndex] ?: 0.70f

    if (cached != null && !cached.bitmap.isRecycled) {
        Image(
            bitmap = cached.imageBitmap,
            contentDescription = stringResource(R.string.cd_reader_page, pageIndex + 1, pageCount),
            contentScale = contentScale,
            modifier = if (contentScale == ContentScale.FillWidth) {
                modifier.aspectRatio(cached.aspectRatio)
            } else {
                modifier
            }
        )
    } else {
        Box(
            modifier = modifier
                .aspectRatio(lockedRatio)
                .background(palette.backgroundGradientEnd.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = palette.accent.copy(alpha = 0.7f)
                )
                Text(
                    text = "${pageIndex + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted
                )
            }
        }
    }
}

/**
 * Multi-touch-safe zoom container with zero subcomposition overhead:
 * - Single-finger scrolls pass straight through untouched when zoom == 1x so LazyColumn vertical
 *   continuous scrolling and HorizontalPager swipes stay buttery at 60/120 FPS.
 * - Zoom/pan reads happen ONLY inside graphicsLayer (render thread) so pages never recompose!
 */
@Composable
private fun ZoomableReaderContainer(
    onSingleTap: (normalizedX: Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scaleState = remember { mutableFloatStateOf(1f) }
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    val animatedScaleState = animateFloatAsState(
        targetValue = scaleState.floatValue,
        animationSpec = spring(stiffness = 400f),
        label = "reader_zoom_scale"
    )

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val normX = if (size.width > 0) tapOffset.x / size.width.toFloat() else 0.5f
                        onSingleTap(normX)
                    },
                    onDoubleTap = { tapOffset ->
                        if (scaleState.floatValue > 1.1f) {
                            scaleState.floatValue = 1f
                            offsetState.value = Offset.Zero
                        } else {
                            scaleState.floatValue = 2f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            offsetState.value = Offset(
                                x = (cx - tapOffset.x).coerceIn(-cx * 0.8f, cx * 0.8f),
                                y = (cy - tapOffset.y).coerceIn(-cy * 0.8f, cy * 0.8f)
                            )
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // Fast path: ignore single-finger drag moves completely when unzoomed
                        if (event.changes.size == 1 && scaleState.floatValue <= 1.01f) {
                            continue
                        }
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2 || scaleState.floatValue > 1.01f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scaleState.floatValue * zoomChange).coerceIn(1f, 3.5f)
                            scaleState.floatValue = newScale
                            if (newScale > 1.01f) {
                                val maxX = (size.width * (newScale - 1f)) / 2f
                                val maxY = (size.height * (newScale - 1f)) / 2f
                                val cur = offsetState.value
                                offsetState.value = Offset(
                                    x = (cur.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (cur.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                                event.changes.forEach { it.consume() }
                            } else {
                                offsetState.value = Offset.Zero
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                val s = animatedScaleState.value
                val off = offsetState.value
                if (s != 1f || off != Offset.Zero) {
                    scaleX = s
                    scaleY = s
                    translationX = off.x
                    translationY = off.y
                } else {
                    scaleX = 1f
                    scaleY = 1f
                    translationX = 0f
                    translationY = 0f
                }
            }
    ) {
        content()
    }
}

package com.example.ui.reader

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(
    book: ComicBook,
    settings: AppSettings,
    onBack: () -> Unit,
    onToggleReaderMode: (ReaderMode) -> Unit,
    onToggleMangaRtl: (Boolean) -> Unit,
    onProgressChanged: (bookId: String, pageIndex: Int, pageCount: Int) -> Unit,
    onMetadataLoaded: (
        bookId: String,
        pageCount: Int,
        chapters: List<ComicChapter>,
        metaSeries: String?,
        metaNumber: String?,
        isMangaHint: Boolean
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalGlassPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val bitmapCache = remember(book.id) { PageBitmapCache() }

    var reader by remember(book.id) { mutableStateOf<ComicBookReader?>(null) }
    var loadError by remember(book.id) { mutableStateOf<String?>(null) }
    var isLoading by remember(book.id) { mutableStateOf(true) }
    var pageCount by remember(book.id) { mutableIntStateOf(book.pageCount) }
    var chapters by remember(book.id) { mutableStateOf(book.chapters) }
    var currentPage by remember(book.id) { mutableIntStateOf(book.currentPage.coerceAtLeast(0)) }
    var hudVisible by remember { mutableStateOf(true) }
    var sliderDragPage by remember { mutableStateOf<Float?>(null) }

    // Safe back handling to persist current page & return to library
    BackHandler {
        if (pageCount > 0) {
            onProgressChanged(book.id, currentPage.coerceIn(0, pageCount - 1), pageCount)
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
                currentPage = currentPage.coerceIn(0, instance.pageCount - 1)
            } else {
                loadError = "No readable pages found inside this file."
            }
            onMetadataLoaded(
                book.id,
                instance.pageCount,
                instance.chapters,
                instance.metadata?.series,
                instance.metadata?.number,
                instance.metadata?.isMangaRtl ?: false
            )
            isLoading = false
        }.onFailure { err ->
            loadError = err.localizedMessage ?: "Failed to open ${book.format.extensionLabel} file."
            isLoading = false
        }
    }

    DisposableEffect(book.id) {
        onDispose {
            if (pageCount > 0) {
                onProgressChanged(book.id, currentPage.coerceIn(0, pageCount - 1), pageCount)
            }
            reader?.close()
            reader = null
            bitmapCache.clear()
        }
    }

    val canvasBg = when (settings.themeMode) {
        AppThemeMode.AMOLED -> Color.Black
        AppThemeMode.DARK -> Color(0xFF06080E)
        AppThemeMode.LIGHT -> Color(0xFFE7ECF3)
    }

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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBg)
    ) {
        val targetWidthPx = with(density) {
            maxWidth.toPx().roundToInt().coerceIn(480, 1800)
        }

        // Prefetch current + next 2 pages smoothly in background
        LaunchedEffect(reader, currentPage, targetWidthPx, pageCount) {
            val activeReader = reader ?: return@LaunchedEffect
            if (pageCount <= 0) return@LaunchedEffect
            withContext(Dispatchers.IO) {
                val prefetchIndices = listOf(currentPage, currentPage + 1, currentPage + 2, currentPage - 1)
                prefetchIndices.forEach { idx ->
                    if (idx in 0 until pageCount && bitmapCache.get(book.id, idx, targetWidthPx) == null) {
                        runCatching {
                            activeReader.decodePage(idx, targetWidthPx)
                        }.getOrNull()?.let { bmp ->
                            bitmapCache.put(book.id, idx, targetWidthPx, bmp)
                        }
                    }
                }
            }
        }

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

            reader != null && pageCount > 0 -> {
                val activeReader = reader!!

                // Dual-mode content surface with smooth multi-touch-only pinch zoom + double-tap 1x<->2x
                ZoomableReaderContainer(
                    onSingleTap = { normalizedX ->
                        if (settings.readerMode == ReaderMode.PAGED) {
                            // Left/Right/Center tap zones for Paged mode
                            when {
                                normalizedX < 0.28f -> {
                                    val delta = if (settings.mangaRtl) 1 else -1
                                    val next = (currentPage + delta).coerceIn(0, pageCount - 1)
                                    currentPage = next
                                    onProgressChanged(book.id, next, pageCount)
                                }
                                normalizedX > 0.72f -> {
                                    val delta = if (settings.mangaRtl) -1 else 1
                                    val next = (currentPage + delta).coerceIn(0, pageCount - 1)
                                    currentPage = next
                                    onProgressChanged(book.id, next, pageCount)
                                }
                                else -> hudVisible = !hudVisible
                            }
                        } else {
                            hudVisible = !hudVisible
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (settings.readerMode == ReaderMode.VERTICAL) {
                        VerticalContinuousStrip(
                            bookId = book.id,
                            reader = activeReader,
                            bitmapCache = bitmapCache,
                            pageCount = pageCount,
                            initialPage = currentPage,
                            targetWidthPx = targetWidthPx,
                            onCurrentPageChanged = { idx ->
                                currentPage = idx
                                onProgressChanged(book.id, idx, pageCount)
                            },
                            onBackToLibrary = {
                                onProgressChanged(book.id, (pageCount - 1).coerceAtLeast(0), pageCount)
                                onBack()
                            },
                            onJumpToPageRequest = sliderDragPage?.roundToInt(),
                            onJumpHandled = { sliderDragPage = null }
                        )
                    } else {
                        PagedComicReader(
                            bookId = book.id,
                            reader = activeReader,
                            bitmapCache = bitmapCache,
                            pageCount = pageCount,
                            currentPage = currentPage,
                            mangaRtl = settings.mangaRtl,
                            targetWidthPx = targetWidthPx,
                            onCurrentPageChanged = { idx ->
                                currentPage = idx
                                onProgressChanged(book.id, idx, pageCount)
                            }
                        )
                    }
                }
            }
        }

        // Toggleable ultra-thin 2dp progress line at the very bottom edge when HUD is hidden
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
                        .background(
                            Brush.horizontalGradient(
                                listOf(palette.accent, palette.secondaryAccent)
                            )
                        )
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
                        onClick = {
                            if (pageCount > 0) {
                                onProgressChanged(book.id, currentPage.coerceIn(0, pageCount - 1), pageCount)
                            }
                            onBack()
                        },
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

                    // RTL quick toggle when in Paged mode
                    if (settings.readerMode == ReaderMode.PAGED) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (settings.mangaRtl) palette.accentSoft else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (settings.mangaRtl) palette.accent else palette.glassBorderSubtle,
                                    RoundedCornerShape(16.dp)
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

                    // Instant Vertical Continuous <-> Paged Toggle Pill
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(18.dp))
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

        // Bottom Floating Glass HUD with interactive scrubber slider & live page/chapter counters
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
                                sliderDragPage = value
                            },
                            onValueChangeFinished = {
                                val target = sliderDragPage?.roundToInt()?.coerceIn(0, pageCount - 1) ?: currentPage
                                currentPage = target
                                onProgressChanged(book.id, target, pageCount)
                                if (settings.readerMode == ReaderMode.PAGED) {
                                    sliderDragPage = null
                                }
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
    reader: ComicBookReader,
    bitmapCache: PageBitmapCache,
    pageCount: Int,
    initialPage: Int,
    targetWidthPx: Int,
    onCurrentPageChanged: (Int) -> Unit,
    onBackToLibrary: () -> Unit,
    onJumpToPageRequest: Int?,
    onJumpHandled: () -> Unit
) {
    val palette = LocalGlassPalette.current
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceIn(0, pageCount - 1))

    // Handle interactive scrubber jump in Vertical Continuous mode
    LaunchedEffect(onJumpToPageRequest) {
        if (onJumpToPageRequest != null) {
            listState.scrollToItem(onJumpToPageRequest.coerceIn(0, pageCount - 1))
            onJumpHandled()
        }
    }

    // Track most visible page smoothly for HUD + progress persistence
    LaunchedEffect(listState, pageCount) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) 0
            else {
                val center = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visible
                    .filter { it.index < pageCount }
                    .minByOrNull { kotlin.math.abs((it.offset + it.size / 2) - center) }
                    ?.index ?: listState.firstVisibleItemIndex.coerceAtMost(pageCount - 1)
            }
        }
            .distinctUntilChanged()
            .collect { idx ->
                onCurrentPageChanged(idx.coerceIn(0, pageCount - 1))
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
                reader = reader,
                bitmapCache = bitmapCache,
                pageIndex = pageIndex,
                pageCount = pageCount,
                targetWidthPx = targetWidthPx,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Strict end-of-book boundary — never auto-jump into the next book
        item(key = "end_of_book_card") {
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
    reader: ComicBookReader,
    bitmapCache: PageBitmapCache,
    pageCount: Int,
    currentPage: Int,
    mangaRtl: Boolean,
    targetWidthPx: Int,
    onCurrentPageChanged: (Int) -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = currentPage.coerceIn(0, pageCount - 1),
        pageCount = { pageCount }
    )

    // Sync external scrubber or tap-zone page changes into pager
    LaunchedEffect(currentPage) {
        val target = currentPage.coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page -> onCurrentPageChanged(page) }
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
                reader = reader,
                bitmapCache = bitmapCache,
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
    reader: ComicBookReader,
    bitmapCache: PageBitmapCache,
    pageIndex: Int,
    pageCount: Int,
    targetWidthPx: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val cachedImmediate = remember(bookId, pageIndex, targetWidthPx) {
        bitmapCache.get(bookId, pageIndex, targetWidthPx)
    }

    val bitmapState by produceState<Bitmap?>(
        initialValue = cachedImmediate,
        key1 = bookId,
        key2 = pageIndex,
        key3 = targetWidthPx
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { reader.decodePage(pageIndex, targetWidthPx) }.getOrNull()
            }
            if (loaded != null) {
                bitmapCache.put(bookId, pageIndex, targetWidthPx, loaded)
                value = loaded
            }
        }
    }

    val bmp = bitmapState
    if (bmp != null && !bmp.isRecycled) {
        val ratio = (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.25f, 3.0f)
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = stringResource(R.string.cd_reader_page, pageIndex + 1, pageCount),
            contentScale = contentScale,
            modifier = if (contentScale == ContentScale.FillWidth) {
                modifier.aspectRatio(ratio)
            } else {
                modifier
            }
        )
    } else {
        Box(
            modifier = modifier
                .aspectRatio(0.70f)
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
 * Multi-touch-safe zoom container:
 * - Single-finger scrolls pass through untouched when zoom == 1x so LazyColumn vertical continuous
 *   scrolling and HorizontalPager swipes never glitch!
 * - Intercepts pinch-to-zoom ONLY when >= 2 pointers are active, and pans when zoomed in (> 1.01x).
 * - Double-tap smoothly toggles zoom between 1x and 2x.
 */
@Composable
private fun ZoomableReaderContainer(
    onSingleTap: (normalizedX: Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val animatedScale by animateFloatAsState(
        targetValue = scale,
        animationSpec = spring(stiffness = 400f),
        label = "reader_zoom_scale"
    )

    BoxWithConstraints(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val normX = if (size.width > 0) tapOffset.x / size.width.toFloat() else 0.5f
                        onSingleTap(normX)
                    },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            offset = Offset(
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
                        val pressedCount = event.changes.count { it.pressed }

                        // Only intercept zoom/pan when >= 2 fingers OR already zoomed in
                        if (pressedCount >= 2 || scale > 1.01f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 3.5f)
                            scale = newScale
                            if (newScale > 1.01f) {
                                val maxX = (size.width * (newScale - 1f)) / 2f
                                val maxY = (size.height * (newScale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                                event.changes.forEach { it.consume() }
                            } else {
                                offset = Offset.Zero
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                    translationX = offset.x
                    translationY = offset.y
                }
        ) {
            content()
        }
    }
}

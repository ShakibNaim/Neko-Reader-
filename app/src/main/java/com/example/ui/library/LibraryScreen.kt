package com.example.ui.library

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.model.BookFormat
import com.example.data.model.ComicBook
import com.example.ui.components.AmbientGlassBackground
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassDotSeparator
import com.example.ui.components.GlassHudPill
import com.example.ui.components.NekoBrandMark
import com.example.ui.theme.LocalGlassPalette
import java.io.File
import kotlin.math.roundToInt

private val CoverCardShape = RoundedCornerShape(20.dp)
private val CoverBadgeShape = RoundedCornerShape(8.dp)
private val FilterChipShape = RoundedCornerShape(22.dp)
private val ContinueThumbShape = RoundedCornerShape(12.dp)
private val VignetteStopTop = Color.Transparent
private val VignetteStopBottom = Color(0x99000000)
private val ProgressTrackOverlay = Color(0x55000000)
private val BadgeBorderLight = Color(0x33FFFFFF)
private val DoneBadgeBg = Color(0xB8090C14)

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onSearchQueryChanged: (String) -> Unit,
    onFormatSelected: (BookFormat?) -> Unit,
    onAddFolderClick: () -> Unit,
    onRescanClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    onBookClick: (ComicBook) -> Unit,
    onToggleSmartSort: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val gridState = rememberLazyGridState()

    var measuredWidthPx by remember { mutableIntStateOf(0) }
    val widthPx = if (measuredWidthPx > 0) measuredWidthPx else context.resources.displayMetrics.widthPixels
    val availableWidthDp = with(density) { widthPx.toDp() }
    val isExpanded = availableWidthDp >= 600.dp
    val columns = when {
        availableWidthDp >= 900.dp -> (state.settings.gridColumns + 2).coerceAtMost(6)
        availableWidthDp >= 600.dp -> (state.settings.gridColumns + 1).coerceAtMost(5)
        else -> state.settings.gridColumns.coerceIn(2, 4)
    }
    val horizontalPad = if (isExpanded) 24.dp else 16.dp
    // Exact column width bucket so dense 3-4 column grids decode smaller GPU textures
    val coverDecodeWidthPx = remember(widthPx, columns, isExpanded) {
        val contentPx = widthPx.coerceAtMost(with(density) { 1120.dp.roundToPx() })
        val padPx = with(density) { (horizontalPad * 2 + 12.dp * (columns - 1)).roundToPx() }
        val perCard = ((contentPx - padPx).coerceAtLeast(180) / columns)
        val bucketed = ((perCard + 31) / 64) * 64
        bucketed.coerceIn(220, 420)
    }
    val coverDecodeHeightPx = (coverDecodeWidthPx / 0.68f).roundToInt()

    AmbientGlassBackground(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .onSizeChanged { sz ->
                    if (sz.width > 0 && sz.width != measuredWidthPx) {
                        measuredWidthPx = sz.width
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1120.dp)
                    .align(Alignment.TopCenter)
            ) {
                // Sleek floating top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    NekoBrandMark()

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        GlassCircleIconButton(
                            onClick = onRescanClick,
                            contentDescription = stringResource(R.string.cd_rescan),
                            enabled = !state.scanStatus.isScanning && state.folders.isNotEmpty(),
                            testTag = "rescan_button"
                        ) {
                            if (state.scanStatus.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.cd_rescan),
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        GlassCircleIconButton(
                            onClick = onAddFolderClick,
                            contentDescription = stringResource(R.string.cd_add_folder),
                            testTag = "add_folder_button"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = stringResource(R.string.cd_add_folder),
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        GlassCircleIconButton(
                            onClick = onOpenSettingsClick,
                            contentDescription = stringResource(R.string.cd_settings),
                            testTag = "settings_button"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = palette.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Rounded glassmorphic pill search bar
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad)
                        .height(52.dp),
                    cornerRadius = 26.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChanged,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("search_input")
                            )
                        }
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChanged("") },
                                modifier = Modifier.testTag("clear_search_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else if (state.allBooks.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.accentSoft)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${state.visibleBooks.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent
                                )
                            }
                        }
                    }
                }

                // Live scan progress bar pill
                AnimatedVisibility(
                    visible = state.scanStatus.isScanning,
                    enter = fadeIn() + slideInVertically(),
                    exit = fadeOut() + slideOutVertically()
                ) {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPad, vertical = 8.dp),
                        cornerRadius = 18.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = state.scanStatus.phaseLabel.ifBlank { "Scanning library…" },
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent
                            )
                            if (state.scanStatus.totalCount > 0) {
                                val fraction = state.scanStatus.scannedCount.toFloat() / state.scanStatus.totalCount.toFloat()
                                LinearProgressIndicator(
                                    progress = { fraction.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape),
                                    color = palette.accent,
                                    trackColor = palette.progressTrack
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape),
                                    color = palette.accent,
                                    trackColor = palette.progressTrack
                                )
                            }
                        }
                    }
                }

                // Format filters + Smart Sort toggle chip row
                if (state.allBooks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = horizontalPad, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterPillChip(
                            label = "All",
                            selected = state.selectedFormat == null,
                            onClick = { onFormatSelected(null) },
                            testTag = "filter_all"
                        )
                        val formatsToShow = if (state.availableFormats.isNotEmpty()) {
                            state.availableFormats
                        } else {
                            BookFormat.entries
                        }
                        formatsToShow.forEach { fmt ->
                            FilterPillChip(
                                label = fmt.extensionLabel,
                                selected = state.selectedFormat == fmt,
                                onClick = { onFormatSelected(fmt) },
                                testTag = "filter_${fmt.name.lowercase()}"
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        // Smart Series Sort quick pill
                        FilterPillChip(
                            label = if (state.settings.smartSeriesSorting) "Smart Sort" else "A–Z Sort",
                            selected = state.settings.smartSeriesSorting,
                            leadingIcon = Icons.Rounded.AutoAwesome,
                            onClick = onToggleSmartSort,
                            testTag = "toggle_smart_sort_chip"
                        )
                    }
                } else {
                    Spacer(Modifier.height(10.dp))
                }

                // Body content: Empty state or Glassmorphic Comic Grid
                when {
                    state.allBooks.isEmpty() -> {
                        EmptyLibraryView(
                            isScanning = state.scanStatus.isScanning,
                            onAddFolderClick = onAddFolderClick,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .padding(horizontal = horizontalPad)
                        )
                    }

                    state.visibleBooks.isEmpty() -> {
                        EmptySearchView(
                            onClearFilters = {
                                onSearchQueryChanged("")
                                onFormatSelected(null)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .padding(horizontal = horizontalPad)
                        )
                    }

                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_grid"),
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = 4.dp,
                                bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Continue Reading glass banner
                            if (state.searchQuery.isBlank() && state.selectedFormat == null) {
                                state.continueReadingBook?.let { current ->
                                    item(
                                        span = { GridItemSpan(maxLineSpan) },
                                        key = "continue_banner",
                                        contentType = "continue_banner"
                                    ) {
                                        val bannerClick = remember(current.id, onBookClick) {
                                            { onBookClick(current) }
                                        }
                                        ContinueReadingBanner(
                                            book = current,
                                            onClick = bannerClick
                                        )
                                    }
                                }
                            }

                            items(
                                items = state.visibleBooks,
                                key = { it.id },
                                contentType = { "comic_card" }
                            ) { book ->
                                val cardClick = remember(book.id, onBookClick) {
                                    { onBookClick(book) }
                                }
                                ComicBookCard(
                                    book = book,
                                    coverDecodeWidthPx = coverDecodeWidthPx,
                                    coverDecodeHeightPx = coverDecodeHeightPx,
                                    onClick = cardClick
                                )
                            }
                        }
                    }
                }
            }

            // Floating toast feedback pill
            AnimatedVisibility(
                visible = state.toastMessage != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp, start = 20.dp, end = 20.dp)
            ) {
                state.toastMessage?.let { msg ->
                    GlassHudPill(cornerRadius = 24.dp) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingBanner(
    book: ComicBook,
    onClick: () -> Unit
) {
    val palette = LocalGlassPalette.current
    val pct = (book.progressFraction * 100f).roundToInt()
    val remaining = (book.pageCount - (book.currentPage + 1)).coerceAtLeast(0)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .testTag("continue_reading_card"),
        cornerRadius = 24.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Cover thumbnail
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(0.68f)
                    .clip(ContinueThumbShape)
                    .background(palette.backgroundGradientEnd)
            ) {
                if (book.coverPath != null) {
                    val context = LocalContext.current
                    val thumbRequest = remember(book.coverPath, book.lastModifiedMs) {
                        ImageRequest.Builder(context)
                            .data(File(book.coverPath))
                            .size(160, 236)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.RGB_565)
                            .crossfade(false)
                            .memoryCacheKey("thumb_${book.id}_${book.lastModifiedMs}")
                            .build()
                    }
                    AsyncImage(
                        model = thumbRequest,
                        contentDescription = stringResource(R.string.cd_book_cover, book.displayTitle),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "CONTINUE READING",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent
                )
                Text(
                    text = book.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (book.pageCount > 0) {
                            "P${book.currentPage + 1}/${book.pageCount} ($pct%) • $remaining left"
                        } else {
                            book.format.extensionLabel
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.progressTrack)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(book.progressFraction.coerceAtLeast(0.03f))
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(palette.accent, palette.secondaryAccent)
                                )
                            )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Resume",
                    tint = palette.pillSelectedText,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ComicBookCard(
    book: ComicBook,
    coverDecodeWidthPx: Int,
    coverDecodeHeightPx: Int,
    onClick: () -> Unit
) {
    val palette = LocalGlassPalette.current
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val showProgress = book.isStarted && book.pageCount > 0
    val progressFraction = if (showProgress) book.progressFraction.coerceAtLeast(0.04f) else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .testTag("book_card_${book.id}")
    ) {
        // Single-clip 0.68 tankobon cover frame: vignette, progress bar, and specular border
        // are all rendered inside ONE cached drawWithCache pass for buttery 60/120 FPS flings.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(CoverCardShape)
                .background(palette.backgroundGradientEnd)
                .indication(interactionSource, ripple(color = palette.accent))
                .drawWithCache {
                    val cornerPx = 20.dp.toPx()
                    val strokePx = 1.dp.toPx()
                    val vignetteH = 54.dp.toPx()
                    val barH = 3.5.dp.toPx()
                    val borderBrush = Brush.linearGradient(
                        colors = listOf(palette.glassBorderTop, palette.glassBorderBottom)
                    )
                    val vignetteBrush = Brush.verticalGradient(
                        colors = listOf(VignetteStopTop, VignetteStopBottom),
                        startY = size.height - vignetteH,
                        endY = size.height
                    )
                    val progressBrush = Brush.horizontalGradient(
                        colors = listOf(palette.accent, palette.secondaryAccent),
                        startX = 0f,
                        endX = size.width
                    )
                    val radius = CornerRadius(cornerPx, cornerPx)
                    val strokeStyle = Stroke(width = strokePx)
                    val halfStroke = strokePx / 2f

                    onDrawWithContent {
                        drawContent()

                        // Subtle bottom vignette for crisp progress readability
                        drawRect(
                            brush = vignetteBrush,
                            topLeft = Offset(0f, size.height - vignetteH),
                            size = Size(size.width, vignetteH)
                        )

                        // Bottom reading progress strip
                        if (showProgress) {
                            drawRect(
                                color = ProgressTrackOverlay,
                                topLeft = Offset(0f, size.height - barH),
                                size = Size(size.width, barH)
                            )
                            drawRect(
                                brush = progressBrush,
                                topLeft = Offset(0f, size.height - barH),
                                size = Size(size.width * progressFraction, barH)
                            )
                        }

                        // Specular 1dp glass border drawn on top of image edge
                        drawRoundRect(
                            brush = borderBrush,
                            topLeft = Offset(halfStroke, halfStroke),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            cornerRadius = radius,
                            style = strokeStyle
                        )
                    }
                }
        ) {
            if (book.coverPath != null) {
                val coverRequest = remember(book.coverPath, book.lastModifiedMs, coverDecodeWidthPx) {
                    ImageRequest.Builder(context)
                        .data(File(book.coverPath))
                        .size(coverDecodeWidthPx, coverDecodeHeightPx)
                        .precision(Precision.INEXACT)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .crossfade(false)
                        .memoryCacheKey("cover_${book.id}_${book.lastModifiedMs}_$coverDecodeWidthPx")
                        .build()
                }
                AsyncImage(
                    model = coverRequest,
                    contentDescription = stringResource(R.string.cd_book_cover, book.displayTitle),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = palette.accent.copy(alpha = 0.7f),
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = book.format.extensionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted
                    )
                }
            }

            // Format badge (top-left) using pre-cached shape
            Text(
                text = book.format.extensionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = palette.badgeFormatText,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(palette.badgeFormatBg, CoverBadgeShape)
                    .border(0.75.dp, BadgeBorderLight, CoverBadgeShape)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )

            // Subtle SPIN-OFF badge for derivative/parody books (top-right)
            if (book.isDerivative) {
                Text(
                    text = stringResource(R.string.badge_spinoff),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.badgeSpinOffText,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(palette.badgeSpinOffBg, CoverBadgeShape)
                        .border(0.75.dp, palette.badgeSpinOffBorder, CoverBadgeShape)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .testTag("spinoff_badge")
                )
            }

            // Completed pill (bottom-right)
            if (book.isCompleted) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(DoneBadgeBg, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Finished",
                        tint = palette.accent,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "DONE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        // Clean title & compact metadata line below cover
        Spacer(Modifier.height(8.dp))
        Text(
            text = book.displayTitle,
            style = MaterialTheme.typography.titleSmall,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (book.seriesClusterDisplay.isNotBlank() &&
                !book.seriesClusterDisplay.equals(book.displayTitle, ignoreCase = true)
            ) {
                Text(
                    text = book.seriesClusterDisplay,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (book.pageCount > 0 || book.chapters.size > 1) {
                    GlassDotSeparator()
                }
            }
            val metaText = buildString {
                if (book.chapters.size > 1) append("${book.chapters.size} ch • ")
                if (book.pageCount > 0) append("${book.pageCount} p")
                else append(formatFileSize(book.fileSizeBytes))
            }
            Text(
                text = metaText,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FilterPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    testTag: String? = null
) {
    val palette = LocalGlassPalette.current
    val bgColor = if (selected) palette.pillSelectedBg else palette.glassFillTop
    val borderColor = if (selected) palette.pillSelectedBg else palette.glassBorderSubtle
    val textColor = if (selected) palette.pillSelectedText else palette.textSecondary

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(FilterChipShape)
            .background(bgColor)
            .border(1.dp, borderColor, FilterChipShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = palette.accent),
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlassCircleIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    testTag: String,
    content: @Composable () -> Unit
) {
    val palette = LocalGlassPalette.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(palette.glassFillTop)
                .border(1.dp, palette.glassBorderSubtle, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Composable
private fun EmptyLibraryView(
    isScanning: Boolean,
    onAddFolderClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            cornerRadius = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.accentSoft)
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.empty_library_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.empty_library_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(26.dp))

                Button(
                    onClick = onAddFolderClick,
                    enabled = !isScanning,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.pillSelectedText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("empty_add_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_add_folder),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "CBZ • CBR • CB7 • CBT • PDF",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted
                )
            }
        }
    }
}

@Composable
private fun EmptySearchView(
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.SearchOff,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.empty_search_title),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.empty_search_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = onClearFilters,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.testTag("reset_search_filters_button")
        ) {
            Text(text = "Reset filters", color = palette.accent)
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Local"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) "%.1f MB".format(mb) else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}

package com.example.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppSettings
import com.example.data.model.LibraryFolder
import com.example.data.model.ReaderMode
import com.example.ui.components.GlassCard
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalGlassPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: AppSettings,
    folders: List<LibraryFolder>,
    onDismiss: () -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onSelectReaderMode: (ReaderMode) -> Unit,
    onToggleMangaRtl: (Boolean) -> Unit,
    onToggleThinProgressLine: (Boolean) -> Unit,
    onToggleSmartSort: (Boolean) -> Unit,
    onToggleIgnoreArticles: (Boolean) -> Unit,
    onSelectSortAscending: (Boolean) -> Unit,
    onSelectGridColumns: (Int) -> Unit,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRebuildCoverCache: () -> Unit
) {
    val palette = LocalGlassPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.glassElevatedFillTop,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        scrimColor = Color(0x88000000),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(palette.glassBorderTop)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Sheet header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = palette.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.settings_free_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = palette.textSecondary
                    )
                }
            }

            // Theme Mode selector (Dark / pure black AMOLED / Light)
            SectionLabel(stringResource(R.string.settings_theme_title))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemeOptionCard(
                    label = AppThemeMode.DARK.label,
                    icon = Icons.Rounded.DarkMode,
                    swatchColor = Color(0xFF0A0D16),
                    selected = settings.themeMode == AppThemeMode.DARK,
                    onClick = { onSelectTheme(AppThemeMode.DARK) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_dark_option")
                )
                ThemeOptionCard(
                    label = AppThemeMode.AMOLED.label,
                    icon = Icons.Rounded.Contrast,
                    swatchColor = Color(0xFF000000),
                    selected = settings.themeMode == AppThemeMode.AMOLED,
                    onClick = { onSelectTheme(AppThemeMode.AMOLED) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_amoled_option")
                )
                ThemeOptionCard(
                    label = AppThemeMode.LIGHT.label,
                    icon = Icons.Rounded.LightMode,
                    swatchColor = Color(0xFFEEF3FA),
                    selected = settings.themeMode == AppThemeMode.LIGHT,
                    onClick = { onSelectTheme(AppThemeMode.LIGHT) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_light_option")
                )
            }

            // Default Reading Mode (Vertical Continuous Scroll vs Paged)
            SectionLabel(stringResource(R.string.settings_reader_mode_title))
            GlassCard(cornerRadius = 22.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SegmentedModeButton(
                        label = "Vertical Strip",
                        icon = Icons.Rounded.ViewAgenda,
                        selected = settings.readerMode == ReaderMode.VERTICAL,
                        onClick = { onSelectReaderMode(ReaderMode.VERTICAL) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_mode_vertical")
                    )
                    SegmentedModeButton(
                        label = "Paged",
                        icon = Icons.Rounded.AutoStories,
                        selected = settings.readerMode == ReaderMode.PAGED,
                        onClick = { onSelectReaderMode(ReaderMode.PAGED) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_mode_paged")
                    )
                }
            }

            // Reader & Library Toggles
            GlassCard(cornerRadius = 22.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingToggleRow(
                        icon = Icons.Rounded.SwapHoriz,
                        title = stringResource(R.string.settings_manga_rtl_title),
                        subtitle = stringResource(R.string.settings_manga_rtl_desc),
                        checked = settings.mangaRtl,
                        onCheckedChange = onToggleMangaRtl,
                        testTag = "switch_manga_rtl"
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        icon = Icons.Rounded.LinearScale,
                        title = stringResource(R.string.settings_thin_progress_title),
                        subtitle = stringResource(R.string.settings_thin_progress_desc),
                        checked = settings.showThinProgressLine,
                        onCheckedChange = onToggleThinProgressLine,
                        testTag = "switch_thin_progress"
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.settings_smart_sort_title),
                        subtitle = stringResource(R.string.settings_smart_sort_desc),
                        checked = settings.smartSeriesSorting,
                        onCheckedChange = onToggleSmartSort,
                        testTag = "switch_smart_sort"
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        icon = Icons.Rounded.SortByAlpha,
                        title = stringResource(R.string.settings_ignore_articles_title),
                        subtitle = stringResource(R.string.settings_ignore_articles_desc),
                        checked = settings.ignoreLeadingArticles,
                        onCheckedChange = onToggleIgnoreArticles,
                        testTag = "switch_ignore_articles"
                    )
                }
            }

            // Sort Direction selector (A -> Z / Z -> A)
            SectionLabel(stringResource(R.string.settings_sort_order_title))
            GlassCard(cornerRadius = 22.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SegmentedModeButton(
                        label = stringResource(R.string.settings_sort_asc),
                        icon = Icons.Rounded.ArrowUpward,
                        selected = settings.sortAscending,
                        onClick = { onSelectSortAscending(true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_sort_asc")
                    )
                    SegmentedModeButton(
                        label = stringResource(R.string.settings_sort_desc),
                        icon = Icons.Rounded.ArrowDownward,
                        selected = !settings.sortAscending,
                        onClick = { onSelectSortAscending(false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_sort_desc")
                    )
                }
            }

            // Shelf Columns selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel(stringResource(R.string.settings_grid_columns_title))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 4).forEach { cols ->
                        val selected = settings.gridColumns == cols
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) palette.pillSelectedBg else palette.glassFillTop)
                                .border(
                                    1.dp,
                                    if (selected) palette.pillSelectedBg else palette.glassBorderSubtle,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable(role = Role.RadioButton) { onSelectGridColumns(cols) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$cols",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) palette.pillSelectedText else palette.textPrimary
                            )
                        }
                    }
                }
            }

            // Managed Library Folders
            SectionLabel(stringResource(R.string.settings_folders_title))
            GlassCard(cornerRadius = 22.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (folders.isEmpty()) {
                        Text(
                            text = "No folders added yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        folders.forEachIndexed { idx, folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.bookCount} book${if (folder.bookCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textMuted
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveFolder(folder.uriString) },
                                    modifier = Modifier.testTag("remove_folder_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_remove_folder),
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            if (idx < folders.lastIndex) HairlineDivider()
                        }
                    }

                    HairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.accentSoft)
                                .clickable(role = Role.Button, onClick = onAddFolder)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("settings_add_folder"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Add Folder",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.accent
                                )
                            }
                        }
                    }
                }
            }

            // Cover Cache Maintenance
            GlassCard(
                cornerRadius = 22.dp,
                onClick = onRebuildCoverCache,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rebuild_cover_cache_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cached,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_clear_cache_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_clear_cache_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    val palette = LocalGlassPalette.current
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = palette.textMuted
    )
}

@Composable
private fun ThemeOptionCard(
    label: String,
    icon: ImageVector,
    swatchColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (selected) palette.accentSoft else palette.glassFillTop)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) palette.accent else palette.glassBorderSubtle,
                shape = shape
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(1.dp, palette.glassBorderTop, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (swatchColor == Color(0xFFEEF3FA)) Color(0xFF0F172A) else Color(0xFF38BDF8),
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) palette.accent else palette.textPrimary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SegmentedModeButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.pillSelectedBg else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) palette.pillSelectedText else palette.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) palette.pillSelectedText else palette.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val palette = LocalGlassPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) palette.accent else palette.textSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.pillSelectedText,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.textSecondary,
                uncheckedTrackColor = palette.glassFillTop,
                uncheckedBorderColor = palette.glassBorderSubtle
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun HairlineDivider() {
    val palette = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(palette.glassBorderSubtle)
    )
}

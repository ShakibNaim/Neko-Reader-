package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.SettingsBottomSheet
import com.example.ui.reader.ReaderScreen
import com.example.ui.theme.NekoReaderTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: LibraryViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val activeBook by viewModel.activeBook.collectAsStateWithLifecycle()
            var showSettingsSheet by rememberSaveable { mutableStateOf(false) }

            val folderPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    viewModel.addFolder(uri)
                }
            }

            // Auto-dismiss transient toast pills after 2.8 seconds
            LaunchedEffect(uiState.toastMessage) {
                if (uiState.toastMessage != null) {
                    delay(2_800L)
                    viewModel.consumeToast()
                }
            }

            NekoReaderTheme(themeMode = uiState.settings.themeMode) {
                Crossfade(
                    targetState = activeBook,
                    animationSpec = tween(durationMillis = 220),
                    label = "screen_crossfade"
                ) { book ->
                    if (book == null) {
                        LibraryScreen(
                            state = uiState,
                            onSearchQueryChanged = viewModel::onSearchQueryChanged,
                            onFormatSelected = viewModel::onFormatSelected,
                            onAddFolderClick = { folderPickerLauncher.launch(null) },
                            onRescanClick = viewModel::rescanLibrary,
                            onOpenSettingsClick = { showSettingsSheet = true },
                            onLoadDemoShelfClick = viewModel::loadDemoCbzShelf,
                            onBookClick = viewModel::openBook,
                            onToggleSmartSort = {
                                viewModel.setSmartSeriesSorting(!uiState.settings.smartSeriesSorting)
                            }
                        )
                    } else {
                        ReaderScreen(
                            book = book,
                            settings = uiState.settings,
                            onBack = viewModel::closeBook,
                            onToggleReaderMode = viewModel::setReaderMode,
                            onToggleMangaRtl = viewModel::setMangaRtl,
                            onProgressChanged = viewModel::saveBookProgress,
                            onMetadataLoaded = viewModel::updateBookMeta
                        )
                    }
                }

                if (showSettingsSheet) {
                    SettingsBottomSheet(
                        settings = uiState.settings,
                        folders = uiState.folders,
                        onDismiss = { showSettingsSheet = false },
                        onSelectTheme = viewModel::setThemeMode,
                        onSelectReaderMode = viewModel::setReaderMode,
                        onToggleMangaRtl = viewModel::setMangaRtl,
                        onToggleThinProgressLine = viewModel::setThinProgressLine,
                        onToggleSmartSort = viewModel::setSmartSeriesSorting,
                        onSelectGridColumns = viewModel::setGridColumns,
                        onAddFolder = {
                            showSettingsSheet = false
                            folderPickerLauncher.launch(null)
                        },
                        onRemoveFolder = viewModel::removeFolder,
                        onRebuildCoverCache = {
                            showSettingsSheet = false
                            viewModel.clearCoverCache()
                        },
                        onAddDemoShelf = {
                            showSettingsSheet = false
                            viewModel.loadDemoCbzShelf()
                        }
                    )
                }
            }
        }
    }
}

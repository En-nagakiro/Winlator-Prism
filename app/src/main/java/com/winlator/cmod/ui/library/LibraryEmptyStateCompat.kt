package com.winlator.cmod.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState

@Composable
internal fun LibraryRootWithoutEmptyDescription(
    items: List<LibraryItem>,
    grid: Boolean,
    searchState: LibrarySearchState,
    selectedShortcutPath: MutableState<String?>,
    callbacks: LibraryCallbacks,
    showAddGames: MutableState<Boolean>,
    steamFilterAvailable: Boolean,
    downloadBanner: (@Composable () -> Unit)? = null
) {
    LibraryRoot(
        items = items,
        grid = grid,
        searchState = searchState,
        selectedShortcutPath = selectedShortcutPath,
        cb = callbacks,
        showAddGames = showAddGames,
        steamFilterAvailable = steamFilterAvailable,
        downloadBanner = downloadBanner
    )
}

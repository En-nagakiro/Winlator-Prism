package com.winlator.cmod.ui.library

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap as composeAsImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.ui.AtelierActionButton
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.AtelierOrientationMenuButton
import com.winlator.cmod.ui.BindPrismShellHeader
import com.winlator.cmod.ui.PrismAtelierStudioHeader
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalShowUninstalled = compositionLocalOf<MutableState<Boolean>> { error("Library filter state missing") }

internal fun Bitmap.asImageBitmap(): ImageBitmap = this.composeAsImageBitmap()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryRoot(
    items: List<LibraryItem>,
    grid: Boolean,
    query: String,
    onQueryChanged: (String) -> Unit,
    selectedShortcutPath: MutableState<String?>,
    cb: LibraryCallbacks,
    showAddGames: MutableState<Boolean>,
    steamFilterAvailable: Boolean,
    downloadBanner: (@Composable () -> Unit)? = null
) {
    var filterName by rememberSaveable { mutableStateOf(LibraryFilter.All.name) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var landscapeGrid by rememberSaveable { mutableStateOf(false) }
    val selectedFilter = LibraryFilter.valueOf(filterName)
    val filter = if (selectedFilter == LibraryFilter.Steam) LibraryFilter.All else selectedFilter
    val context = LocalContext.current
    val storePrefs = remember(context) { context.getSharedPreferences("library_compose_state", 0) }
    var storeMask by rememberSaveable { mutableStateOf(storePrefs.getInt("store-mask", 15)) }
    val changeStores: (Int) -> Unit = { mask -> storeMask = mask; storePrefs.edit().putInt("store-mask", mask).apply() }
    LaunchedEffect(Unit) {
        if ((storeMask and 16) != 0) changeStores((storeMask and 15).takeIf { it != 0 } ?: 15)
        if (storePrefs.getInt("store-mask-version", 0) < 2 && storeMask == 7) changeStores(15)
        storePrefs.edit().putInt("store-mask-version", 3).apply()
        if (filterName == LibraryFilter.Steam.name) {
            filterName = LibraryFilter.All.name
            changeStores(if (steamFilterAvailable) 2 else 15)
        }
    }
    val visible = remember(items, filter, query, storeMask) {
        val source = filterLibraryStores(filterLibraryItems(items, filter), storeMask)
        if (query.isBlank()) source else source.filter { it.name.contains(query, true) }
    }
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val activity = LocalContext.current as? MainActivity

    DisposableEffect(activity) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    if (showAddGames.value) {
        ModalBottomSheet(
            onDismissRequest = { showAddGames.value = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            dragHandle = {
                Surface(
                    modifier = Modifier.padding(top = 10.dp, bottom = 8.dp).size(width = 36.dp, height = 4.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.outlineVariant
                ) {}
            }
        ) {
            Column(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = uiStr(R.string.prism_lib_add_games_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                LibraryAddGamesChoice(
                    label = uiStr(R.string.steam_ui_stores),
                    subtitle = uiStr(R.string.prism_lib_stores_sub),
                    icon = Icons.Outlined.Storefront
                ) {
                    showAddGames.value = false
                    activity?.startActivity(Intent(activity, com.winlator.cmod.steam.StoresActivity::class.java))
                }
                LibraryAddGamesChoice(
                    label = uiStr(R.string.ui_file_manager),
                    subtitle = uiStr(R.string.prism_lib_file_manager_sub),
                    icon = Icons.Outlined.FolderOpen
                ) {
                    showAddGames.value = false
                    activity?.navigateToMainDestination(R.id.main_menu_file_manager)
                }
            }
        }
    }

    val isLandscapeConsoleStage = landscape && visible.isNotEmpty() && !landscapeGrid
    val effectiveGrid = if (landscape) landscapeGrid else grid

    val searchSubHeader: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = searchExpanded || query.isNotBlank(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            LibraryInlineSearchBar(
                query = query,
                onArtwork = isLandscapeConsoleStage,
                onQueryChanged = onQueryChanged,
                onClose = {
                    onQueryChanged("")
                    searchExpanded = false
                }
            )
        }
    }

    val headerActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        AtelierActionButton(
            icon = if (searchExpanded) Icons.Outlined.Close else Icons.Outlined.Search,
            contentDescription = uiStr(R.string.ui_search_games),
            onArtwork = isLandscapeConsoleStage,
            onClick = {
                if (searchExpanded) {
                    onQueryChanged("")
                    searchExpanded = false
                } else {
                    searchExpanded = true
                }
            }
        )
        AtelierActionButton(
            icon = when {
                landscape && landscapeGrid -> Icons.Outlined.ViewCarousel
                landscape -> Icons.Outlined.GridView
                grid -> Icons.Outlined.ViewList
                else -> Icons.Outlined.GridView
            },
            contentDescription = uiStr(
                when {
                    landscape && landscapeGrid -> R.string.prism_lib_console_stage
                    landscape -> R.string.ui_grid_view
                    grid -> R.string.ui_list_view
                    else -> R.string.ui_grid_view
                }
            ),
            onArtwork = isLandscapeConsoleStage,
            onClick = {
                if (landscape) landscapeGrid = !landscapeGrid
                else cb.onGridViewChanged(!grid)
            }
        )
        AtelierActionButton(
            icon = Icons.Outlined.Add,
            contentDescription = uiStr(R.string.ui_add_games),
            accented = true,
            onArtwork = isLandscapeConsoleStage,
            onClick = { showAddGames.value = true }
        )
        AtelierOrientationMenuButton(
            activity = activity,
            onArtwork = isLandscapeConsoleStage,
            onImportShortcut = cb::onImportShortcut
        )
    }

    val hostedByShell = BindPrismShellHeader(
        activity = activity,
        destination = R.id.main_menu_shortcuts,
        onArtwork = isLandscapeConsoleStage,
        subHeader = searchSubHeader,
        actions = headerActions
    )

    val headerBlock: @Composable (Boolean) -> Unit = { onArtwork ->
        if (!hostedByShell) {
            PrismAtelierStudioHeader(
                activity = activity,
                selectedDestination = R.id.main_menu_shortcuts,
                onArtwork = onArtwork,
                subHeader = searchSubHeader,
                actions = headerActions
            )
        }
    }

    if (isLandscapeConsoleStage) {
        val density = LocalDensity.current
        val shellHeaderInsetDp = if (hostedByShell) {
            with(density) { (activity?.prismShellController?.headerHeightPx?.intValue ?: 0).toDp() }
        } else {
            0.dp
        }
        var menu by remember { mutableStateOf<LibraryItem?>(null) }
        LandscapePagerCore(
            items = visible,
            selectedShortcutPath = selectedShortcutPath,
            callbacks = cb,
            header = {
                if (hostedByShell) {
                    Spacer(Modifier.height(shellHeaderInsetDp))
                } else {
                    headerBlock(true)
                }
                Box(Modifier.padding(horizontal = 20.dp)) {
                    LibraryFilters(filter, { filterName = it.name }, storeMask, changeStores, onArtwork = true)
                }
            },
            footerActions = { item ->
                IconButton(onClick = { menu = item }) {
                    Icon(Icons.Outlined.MoreHoriz, uiStr(R.string.ui_more_options), tint = Color.White)
                }
            }
        )
        var importTarget by remember { mutableStateOf<LibraryItem?>(null) }
        menu?.let { target ->
            LibraryItemMenuCompat(
                item = target,
                cb = cb,
                onRequestImportConfig = { menu = null; importTarget = target },
                close = { menu = null }
            )
        }
        if (!com.winlator.cmod.BuildConfig.IS_LITE) {
            importTarget?.let { target ->
                com.winlator.cmod.ui.report.PrismConfigImportDialog(
                    targets = emptyList(),
                    initialTargetId = 0,
                    targetSubtitle = target.name,
                    onDismiss = { importTarget = null },
                    onApply = { _, payload ->
                        importTarget = null
                        cb.onImportConfigCode(target.shortcutPath, payload)
                    },
                    onOpenPresetCatalog = {
                        importTarget = null
                        cb.onAction(target.shortcutPath, com.winlator.cmod.ui.report.PrismGamePresets.ACTION_OPEN_PRESETS)
                    }
                )
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        headerBlock(false)
        downloadBanner?.invoke()
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            LibraryFilters(filter, { filterName = it.name }, storeMask, changeStores, onArtwork = false)
            if (visible.isEmpty()) {
                if (query.isNotBlank() || (filter != LibraryFilter.All && items.isNotEmpty())) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (query.isNotBlank()) uiStr(R.string.ui_no_games_match_your_search) else uiStr(R.string.ui_no_games_in_this_section),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Surface(
                            onClick = { showAddGames.value = true },
                            modifier = Modifier.widthIn(max = 310.dp).fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            tonalElevation = 0.dp
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    modifier = Modifier.size(64.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Add,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    uiStr(R.string.ui_add_games),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    uiStr(R.string.prism_lib_stores_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (effectiveGrid) 164.dp else 360.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    items(visible, key = { it.id }) { item ->
                        if (effectiveGrid) CoverArtworkCard(item, cb) else CompactArtworkCard(item, cb)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryInlineSearchBar(
    query: String,
    onArtwork: Boolean,
    onQueryChanged: (String) -> Unit,
    onClose: () -> Unit
) {
    val bg = if (onArtwork) Color(0xFF141310).copy(alpha = 0.72f) else MaterialTheme.colorScheme.surface
    val border = if (onArtwork) Color(0xFFD4BA8B).copy(alpha = 0.36f) else MaterialTheme.colorScheme.outlineVariant
    val ink = if (onArtwork) Color(0xFFF6F3EC) else MaterialTheme.colorScheme.onSurface
    val hint = if (onArtwork) Color.White.copy(alpha = 0.56f) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.75.dp, border)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Search, null, tint = hint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(uiStr(R.string.ui_search_games), color = hint, style = MaterialTheme.typography.bodyMedium)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChanged,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = ink),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Outlined.Close, uiStr(R.string.ui_close), tint = hint, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun LibraryAddGamesChoice(
    label: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AtelierIconBadge(icon = icon)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun LibraryStoreLabel(item: LibraryItem, onArtwork: Boolean) {
    val gog = item.shortcutPath.startsWith("gog://")
    val steam = item.shortcutPath.startsWith("steam://")
    val extra = com.winlator.cmod.stores.LudashiStore.fromPath(item.shortcutPath)
    val color = if (onArtwork) Color.White.copy(alpha = 0.76f) else MaterialTheme.colorScheme.onSurfaceVariant
    if (!gog && !steam && extra == null) {
        Text(
            item.containerName,
            color = color,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = CircleShape,
            color = if (gog) Color(0xFF654080).copy(alpha = 0.75f)
            else if (onArtwork) Color.Black.copy(alpha = 0.48f)
            else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(
                Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    painterResource(if (gog) R.drawable.ic_gog else extra?.icon ?: R.drawable.ic_steam),
                    null,
                    Modifier.size(14.dp),
                    tint = if (gog || extra != null) Color.Unspecified else if (onArtwork) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (gog) "GOG" else extra?.title ?: "Steam",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (onArtwork) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Text(
            "· " + uiStr(if (item.containerName.endsWith("· Installed")) R.string.gog_installed else R.string.gog_not_installed),
            color = color,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LibraryFilters(
    filter: LibraryFilter,
    select: (LibraryFilter) -> Unit,
    mask: Int,
    stores: (Int) -> Unit,
    onArtwork: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val showUninstalled = LocalShowUninstalled.current
    val options = listOf(
        LibraryFilter.All to uiStr(R.string.prism_lib_filter_all),
        LibraryFilter.Favorites to uiStr(R.string.prism_lib_filter_favorites),
        LibraryFilter.Recent to uiStr(R.string.prism_lib_filter_recent)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (option, label) ->
                LibraryFilterChip(
                    label = label,
                    selected = option == filter,
                    onArtwork = onArtwork
                ) { select(option) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box {
            val pillBg = if (onArtwork) Color.Black.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface
            val pillBorder = if (onArtwork) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.outlineVariant
            val textColor = if (onArtwork) Color.White else MaterialTheme.colorScheme.onSurface
            val accentTint = if (onArtwork) Color(0xFFD4BA8B) else MaterialTheme.colorScheme.primary
            Surface(
                onClick = { expanded = true },
                shape = CircleShape,
                color = pillBg,
                border = BorderStroke(0.75.dp, pillBorder),
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.Storefront, null, Modifier.size(15.dp), tint = accentTint)
                    Text(uiStr(R.string.steam_ui_stores), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = textColor)
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(15.dp), tint = textColor.copy(alpha = 0.65f))
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                DropdownMenuItem(
                    text = { Text(uiStr(R.string.gog_all_stores)) },
                    leadingIcon = { Checkbox(mask == 15, null) },
                    onClick = { stores(if (mask == 15) 0 else 15) }
                )
                listOf(1 to uiStr(R.string.gog_local_games), 2 to "Steam", 4 to "GOG", 8 to "itch.io").forEach { (bit, name) ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        leadingIcon = { Checkbox(mask and bit != 0, null) },
                        onClick = { stores(mask xor bit) }
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                DropdownMenuItem(
                    text = { Text(uiStr(R.string.library_show_uninstalled)) },
                    leadingIcon = { Checkbox(showUninstalled.value, null) },
                    onClick = {
                        showUninstalled.value = !showUninstalled.value
                        context.getSharedPreferences("library_compose_state", 0).edit().putBoolean("show-uninstalled", showUninstalled.value).apply()
                    }
                )
                DropdownMenuItem(
                    text = { Text(uiStr(R.string.gog_manage_stores)) },
                    onClick = {
                        expanded = false
                        context.startActivity(Intent(context, com.winlator.cmod.steam.StoresActivity::class.java))
                    }
                )
            }
        }
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onArtwork: Boolean,
    click: () -> Unit
) {
    val accent = if (onArtwork) Color(0xFFD4BA8B) else MaterialTheme.colorScheme.primary
    val bg = when {
        selected -> accent.copy(alpha = if (onArtwork) 0.24f else 0.12f)
        onArtwork -> Color.Black.copy(alpha = 0.34f)
        else -> Color.Transparent
    }
    val border = when {
        selected -> accent.copy(alpha = if (onArtwork) 0.55f else 0.36f)
        onArtwork -> Color.White.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val textColor = when {
        selected -> accent
        onArtwork -> Color.White.copy(alpha = 0.80f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = click,
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.75.dp, border),
        tonalElevation = 0.dp
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.5.dp),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CompactArtworkCard(item: LibraryItem, cb: LibraryCallbacks) {
    RequestArtworkCompat(item, cb)
    Surface(
        modifier = Modifier.fillMaxWidth().height(88.dp).combinedClickable(
            onClick = { cb.onOpen(item.shortcutPath) },
            onLongClick = { cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_SETTINGS) }
        ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Box {
            ArtworkCompat(
                userArtworkPath(item) ?: item.bannerPath ?: item.coverPath ?: item.iconPath,
                item.fallbackIcon,
                Modifier.fillMaxSize().alpha(0.32f)
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface.copy(0.42f),
                            MaterialTheme.colorScheme.surface.copy(0.86f),
                            MaterialTheme.colorScheme.surface.copy(0.97f)
                        )
                    )
                )
            )
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                ArtworkCompat(
                    userArtworkPath(item) ?: item.coverPath ?: item.bannerPath ?: item.iconPath,
                    item.fallbackIcon,
                    Modifier.size(64.dp).clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    LibraryStoreLabel(item, false)
                }
                MenuButtonCompat(item, cb, false)
                Spacer(Modifier.width(4.dp))
                PlayCompat(item, cb, false)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CoverArtworkCard(item: LibraryItem, cb: LibraryCallbacks) {
    RequestArtworkCompat(item, cb)
    Surface(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = { cb.onOpen(item.shortcutPath) },
            onLongClick = { cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_SETTINGS) }
        ),
        shape = RoundedCornerShape(17.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Box(Modifier.aspectRatio(0.73f)) {
            ArtworkCompat(
                userArtworkPath(item) ?: item.coverPath ?: item.bannerPath ?: item.iconPath,
                item.fallbackIcon,
                Modifier.fillMaxSize()
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(0.16f), Color.Transparent, Color.Black.copy(0.88f))
                    )
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 52.dp, bottom = 12.dp)) {
                Text(
                    item.name,
                    color = Color(0xFFF6F3EC),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                LibraryStoreLabel(item, true)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { MenuButtonCompat(item, cb, true) }
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) { PlayCompat(item, cb, true) }
        }
    }
}

@Composable
private fun RequestArtworkCompat(item: LibraryItem, cb: LibraryCallbacks) {
    LaunchedEffect(item.id, item.coverPath, item.bannerPath) {
        if (item.coverPath == null) cb.onArtworkNeeded(item.shortcutPath, "cover")
        if (item.bannerPath == null) cb.onArtworkNeeded(item.shortcutPath, "banner")
    }
}

private fun userArtworkPath(item: LibraryItem): String? =
    item.iconPath?.takeIf { it.endsWith(".user.png", ignoreCase = true) }

@Composable
private fun ArtworkCompat(path: String?, fallback: Bitmap?, modifier: Modifier) {
    val artworkRevision = LibraryImageCache.revision
    val cacheKey = remember(path, artworkRevision) { LibraryImageCache.thumbnailKeyFor(path) }
    val bitmap by produceState<Bitmap?>(LibraryImageCache.peek(cacheKey) ?: fallback, cacheKey, fallback) {
        value = withContext(Dispatchers.IO) {
            path?.let(LibraryImageCache::loadThumbnail) ?: fallback
        }
    }
    if (bitmap != null) Image(bitmap!!.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
}

@Composable
private fun PlayCompat(item: LibraryItem, cb: LibraryCallbacks, overlay: Boolean) {
    Surface(
        onClick = { cb.onRun(item.shortcutPath) },
        modifier = Modifier.size(if (overlay) 36.dp else 40.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.PlayArrow, uiStr(R.string.play), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun MenuButtonCompat(item: LibraryItem, cb: LibraryCallbacks, light: Boolean) {
    var open by remember { mutableStateOf(false) }
    var importCodeOpen by remember { mutableStateOf(false) }
    if (light) {
        Surface(
            onClick = { open = true },
            modifier = Modifier.size(30.dp),
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.42f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.MoreHoriz, uiStr(R.string.ui_more_options), tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    } else {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.MoreHoriz, uiStr(R.string.ui_more_options), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) {
        LibraryItemMenuCompat(
            item = item,
            cb = cb,
            onRequestImportConfig = { open = false; importCodeOpen = true },
            close = { open = false }
        )
    }
    if (!com.winlator.cmod.BuildConfig.IS_LITE && importCodeOpen) {
        com.winlator.cmod.ui.report.PrismConfigImportDialog(
            targets = emptyList(),
            initialTargetId = 0,
            targetSubtitle = item.name,
            onDismiss = { importCodeOpen = false },
            onApply = { _, payload ->
                importCodeOpen = false
                cb.onImportConfigCode(item.shortcutPath, payload)
            },
            onOpenPresetCatalog = {
                importCodeOpen = false
                cb.onAction(item.shortcutPath, com.winlator.cmod.ui.report.PrismGamePresets.ACTION_OPEN_PRESETS)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryItemMenuCompat(
    item: LibraryItem,
    cb: LibraryCallbacks,
    onRequestImportConfig: (() -> Unit)? = null,
    close: () -> Unit
) {
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        dragHandle = {
            Surface(
                modifier = Modifier.padding(top = 10.dp, bottom = 8.dp).size(width = 36.dp, height = 4.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.outlineVariant
            ) {}
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = if (landscape) 920.dp else 760.dp)
                .padding(horizontal = if (landscape) 22.dp else 16.dp)
                .padding(bottom = if (landscape) 14.dp else 26.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            Text(
                item.name,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            val favoriteLabel = uiStr(if (item.favorite) R.string.prism_lib_action_unfavorite else R.string.prism_lib_action_favorite)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryActionTileCompat(
                    if (item.favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                    favoriteLabel,
                    Modifier.weight(1f),
                    horizontal = landscape
                ) {
                    close()
                    cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_FAVORITE)
                }
                LibraryActionTileCompat(
                    Icons.Outlined.Settings,
                    uiStr(R.string.prism_lib_action_configure),
                    Modifier.weight(1f),
                    horizontal = landscape
                ) {
                    close()
                    cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_SETTINGS)
                }
                LibraryActionTileCompat(
                    Icons.Outlined.Photo,
                    uiStr(R.string.prism_lib_action_artwork),
                    Modifier.weight(1f),
                    horizontal = landscape
                ) {
                    close()
                    cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_ICON)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryActionTileCompat(
                    Icons.Outlined.Home,
                    uiStr(R.string.prism_lib_action_home),
                    Modifier.weight(1f),
                    horizontal = landscape
                ) {
                    close()
                    cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_HOME)
                }
                LibraryActionTileCompat(
                    Icons.Outlined.ContentCopy,
                    uiStr(R.string.prism_lib_action_clone),
                    Modifier.weight(1f),
                    horizontal = landscape
                ) {
                    close()
                    cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_CLONE)
                }
                LibraryActionTileCompat(
                    Icons.Outlined.FileUpload,
                    uiStr(R.string.prism_lib_action_export),
                    Modifier.weight(1f),
                    horizontal = landscape
                ) {
                    close()
                    cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_EXPORT)
                }
            }
            val isLocalShortcut = !item.shortcutPath.startsWith("steam://") &&
                !item.shortcutPath.startsWith("gog://") &&
                com.winlator.cmod.stores.LudashiStore.fromPath(item.shortcutPath) == null
            if (isLocalShortcut) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryActionTileCompat(
                        Icons.Outlined.AutoAwesome,
                        uiStr(R.string.prism_lib_action_presets),
                        Modifier.weight(1f),
                        horizontal = landscape
                    ) {
                        close()
                        cb.onAction(item.shortcutPath, com.winlator.cmod.ui.report.PrismGamePresets.ACTION_OPEN_PRESETS)
                    }
                    LibraryActionTileCompat(
                        Icons.Outlined.TouchApp,
                        uiStr(R.string.prism_lib_action_touch_toggle),
                        Modifier.weight(1f),
                        horizontal = landscape
                    ) {
                        close()
                        cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_TOGGLE_TOUCH)
                    }
                    LibraryActionTileCompat(
                        Icons.Outlined.Extension,
                        uiStr(R.string.prism_lib_action_runtimes),
                        Modifier.weight(1f),
                        horizontal = landscape
                    ) {
                        close()
                        cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_RUNTIMES)
                    }
                }
            }
            if (!com.winlator.cmod.BuildConfig.IS_LITE && isLocalShortcut) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryActionTileCompat(
                        Icons.Outlined.ContentCopy,
                        uiStr(R.string.prism_config_export),
                        Modifier.weight(1f),
                        horizontal = landscape
                    ) {
                        close()
                        cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_EXPORT_CODE)
                    }
                    if (onRequestImportConfig != null) {
                        LibraryActionTileCompat(
                            Icons.Outlined.ContentPaste,
                            uiStr(R.string.prism_config_import),
                            Modifier.weight(1f),
                            horizontal = landscape
                        ) {
                            onRequestImportConfig()
                        }
                    }
                }
            }
            LibraryActionTileCompat(
                Icons.Outlined.DeleteOutline,
                uiStr(R.string.prism_lib_action_remove),
                Modifier.fillMaxWidth().padding(top = 10.dp),
                destructive = true,
                horizontal = landscape
            ) {
                close()
                cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_REMOVE)
            }
        }
    }
}

@Composable
private fun LibraryActionTileCompat(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    destructive: Boolean = false,
    horizontal: Boolean = false,
    click: () -> Unit
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val iconTint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        onClick = click,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (destructive)
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            0.5.dp,
            if (destructive) MaterialTheme.colorScheme.error.copy(alpha = 0.36f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (horizontal) 13.dp else 11.dp,
                vertical = if (horizontal) 10.dp else 11.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (destructive) Arrangement.Center else Arrangement.Start
        ) {
            Icon(icon, null, modifier = Modifier.size(19.dp), tint = iconTint)
            Spacer(Modifier.width(7.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

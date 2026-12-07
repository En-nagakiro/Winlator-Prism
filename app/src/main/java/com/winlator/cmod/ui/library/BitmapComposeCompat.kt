package com.winlator.cmod.ui.library

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap as composeAsImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.technicalMonospace
import com.winlator.cmod.ui.uiStr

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
    val latestGrid by rememberUpdatedState(grid)
    val latestLandscape by rememberUpdatedState(landscape)
    val latestSearchExpanded by rememberUpdatedState(searchExpanded)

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
                if (latestSearchExpanded) {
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
                if (latestLandscape) landscapeGrid = !landscapeGrid
                else cb.onGridViewChanged(!latestGrid)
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
        actions = headerActions,
        slotKey = listOf(landscape, landscapeGrid, grid, searchExpanded, query, isLandscapeConsoleStage)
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
                Surface(
                    onClick = { menu = item },
                    modifier = Modifier.size(42.dp),
                    shape = CircleShape,
                    color = Color(0xA6141416),
                    contentColor = Color(0xFFF5F5F7),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.MoreHoriz, uiStr(R.string.ui_more_options), modifier = Modifier.size(20.dp))
                    }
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
        if (visible.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                LibraryFilters(filter, { filterName = it.name }, storeMask, changeStores, onArtwork = false)
                if (query.isNotBlank() || (filter != LibraryFilter.All && items.isNotEmpty())) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (query.isNotBlank()) uiStr(R.string.ui_no_games_match_your_search) else uiStr(R.string.ui_no_games_in_this_section),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    PrismEmptyLibraryQuickStart(
                        onScanLocal = { activity?.navigateToMainDestination(R.id.main_menu_file_manager) },
                        onOpenStores = {
                            activity?.startActivity(Intent(activity, com.winlator.cmod.steam.StoresActivity::class.java))
                        }
                    )
                }
            }
        } else {
            val showPortraitCinemaStage = !landscape && query.isBlank()
            val focusedIndex = remember(visible, selectedShortcutPath.value) {
                visible.indexOfFirst { it.shortcutPath == selectedShortcutPath.value }
                    .takeIf { it >= 0 } ?: 0
            }
            val focusedItem = visible[focusedIndex.coerceIn(visible.indices)]
            val selectHero: (LibraryItem) -> Unit = { chosen ->
                selectedShortcutPath.value = chosen.shortcutPath
                storePrefs.edit().putString("selected_shortcut_path", chosen.shortcutPath).apply()
            }
            val gridColumns = remember(configuration.screenWidthDp, effectiveGrid) {
                if (!effectiveGrid) 1
                else maxOf(2, (configuration.screenWidthDp - 24) / 168)
            }
            val rows = remember(visible, gridColumns) {
                if (gridColumns <= 1) emptyList() else visible.chunked(gridColumns)
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                if (showPortraitCinemaStage) {
                    item(key = "portrait-hero-stage") {
                        PortraitHeroCinemaStage(
                            item = focusedItem,
                            cb = cb,
                            screenHeightDp = configuration.screenHeightDp
                        )
                    }
                    if (visible.size > 1) {
                        item(key = "portrait-cover-dock") {
                            PortraitOneHandCoverDock(
                                items = visible,
                                focusedIndex = focusedIndex,
                                onSelect = selectHero,
                                onOpenFocused = { cb.onOpen(it.shortcutPath) }
                            )
                        }
                    }
                }

                item(key = "library-filters") {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        LibraryFilters(filter, { filterName = it.name }, storeMask, changeStores, onArtwork = false)
                    }
                }

                if (effectiveGrid) {
                    itemsIndexed(
                        items = rows,
                        key = { _, row -> "grid-row:" + row.joinToString("|") { it.id } }
                    ) { idx, rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = if (idx == 0) 2.dp else 11.dp
                                ),
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            rowItems.forEach { item ->
                                Box(Modifier.weight(1f)) {
                                    CoverArtworkCard(item, cb)
                                }
                            }
                            repeat(gridColumns - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        items = visible,
                        key = { "compact:${it.id}" }
                    ) { item ->
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 5.5.dp)) {
                            CompactArtworkCard(item, cb)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Framed Portrait Hero Showcase Card:
 * - Strictly clipped inside a 24dp elevated card so artwork never leaks past the CTA row.
 * - Soft blurred ambient cover wash (API 31+ blur / pre-31 gradient wash) melting cleanly into card surface.
 * - Vertical 2:3 posters and cartridge covers render uncropped in a framed cover slot (no head/logo cropping);
 *   wide landscape banners render cleanly in a top-aligned 16:8.2 framed showcase banner.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortraitHeroCinemaStage(
    item: LibraryItem,
    cb: LibraryCallbacks,
    screenHeightDp: Int
) {
    RequestArtworkCompat(item, cb)
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val surfaceColor = MaterialTheme.colorScheme.surface
    val narrowPortrait = LocalConfiguration.current.screenWidthDp < 380
    val heroShape = RoundedCornerShape(24.dp)
    val posterPath = libraryPosterPath(item, preferBanner = false)
    val posterBmp = rememberLibraryPosterBitmap(posterPath, fullResolution = false)
    val iconBmp = rememberLibraryIconBitmap(item.iconPath, item.fallbackIcon)
    val hasPoster = isHighResPosterBitmap(posterBmp)
    val isWideBanner = hasPoster && posterBmp != null &&
        posterBmp.width.toFloat() / posterBmp.height.coerceAtLeast(1).toFloat() >= 1.25f
    val dominantAccent = rememberDominantAccent(
        cacheKeySeed = "hero:${item.id}:${posterPath ?: item.iconPath.orEmpty()}",
        bitmap = posterBmp ?: iconBmp
    )
    val isLocal = !item.shortcutPath.startsWith("steam://") &&
        !item.shortcutPath.startsWith("gog://") &&
        com.winlator.cmod.stores.LudashiStore.fromPath(item.shortcutPath) == null

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)
            .atelierTopSpecular(isLight = isLight, cornerInsetDp = 24.dp),
        shape = heroShape,
        color = surfaceColor,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = if (isLight) 4.dp else 0.dp,
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
        ) {
            // Layer 1: Strictly clipped soft ambient cover backdrop melting into solid card surface
            Crossfade(
                targetState = Triple(item.id, posterBmp, dominantAccent),
                animationSpec = tween(280),
                label = "portraitHeroAmbient",
                modifier = Modifier.matchParentSize()
            ) { (_, bmp, accent) ->
                Box(Modifier.fillMaxSize()) {
                    if (isHighResPosterBitmap(bmp) && bmp != null) {
                        val backdropMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier
                                .fillMaxSize()
                                .blur(28.dp, BlurredEdgeTreatment.Unbounded)
                                .alpha(if (isLight) 0.24f else 0.34f)
                        } else {
                            Modifier
                                .fillMaxSize()
                                .alpha(if (isLight) 0.14f else 0.22f)
                        }
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = backdropMod
                        )
                    } else {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to accent.copy(alpha = if (isLight) 0.08f else 0.16f),
                                            0.55f to Color.Transparent,
                                            1.0f to Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                    // Smooth melt reaching 100% solid card surface well above the bottom CTA bar
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to surfaceColor.copy(alpha = if (isLight) 0.34f else 0.28f),
                                        0.48f to surfaceColor.copy(alpha = if (isLight) 0.84f else 0.80f),
                                        0.74f to surfaceColor,
                                        1.0f to surfaceColor
                                    )
                                )
                            )
                    )
                }
            }

            // Layer 2: Foreground showcase content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (isWideBanner && posterBmp != null) {
                    val bannerShape = RoundedCornerShape(16.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 8.2f)
                            .clip(bannerShape)
                    ) {
                        Image(
                            bitmap = posterBmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black.copy(alpha = 0.14f),
                                            0.55f to Color.Transparent,
                                            1.0f to Color.Black.copy(alpha = 0.30f)
                                        )
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            MenuButtonCompat(item, cb, light = true)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = item.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        PortraitHeroSpecFlowRow(item)
                    }
                } else {
                    val coverShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(if (narrowPortrait) 80.dp else 88.dp)
                                .aspectRatio(2f / 2.85f),
                            shape = coverShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                0.6.dp,
                                if (isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f)
                            ),
                            shadowElevation = if (isLight) 4.dp else 2.dp,
                            tonalElevation = 0.dp
                        ) {
                            Crossfade(
                                targetState = item,
                                animationSpec = tween(260),
                                label = "portraitHeroFramedCover"
                            ) { target ->
                                val targetPoster = rememberLibraryPosterBitmap(
                                    libraryPosterPath(target, preferBanner = false),
                                    fullResolution = false
                                )
                                if (isHighResPosterBitmap(targetPoster) && targetPoster != null) {
                                    Image(
                                        bitmap = targetPoster.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    LibraryArtworkOrCartridge(
                                        item = target,
                                        preferBanner = false,
                                        fullResolution = false,
                                        forceDarkCartridge = !isLight,
                                        showCartridgeText = false,
                                        applyKenBurns = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = item.name,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 2.dp)
                                )
                                Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                    MenuButtonCompat(item, cb, light = false)
                                }
                            }
                            PortraitHeroSpecFlowRow(item)
                        }
                    }
                }

                // Primary Launch CTA pill + Configure & Presets quick pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (narrowPortrait) 6.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val launchInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = { cb.onRun(item.shortcutPath) },
                        interactionSource = launchInteraction,
                        modifier = Modifier
                            .weight(1.25f)
                            .height(42.dp)
                            .atelierPressScale(launchInteraction, 0.97f)
                            .then(
                                if (tokens.isProTitanium) {
                                    Modifier.prismSpectralBorder(
                                        shape = CircleShape,
                                        width = 1.dp,
                                        alpha = 0.92f
                                    )
                                } else {
                                    Modifier
                                }
                            ),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = if (narrowPortrait) 10.dp else 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = uiStr(R.string.prism_lib_launch_now),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    HeroSecondaryPill(
                        icon = Icons.Outlined.Tune,
                        label = uiStr(if (isLocal) R.string.prism_lib_quick_configure else R.string.prism_lib_quick_details),
                        compact = narrowPortrait,
                        onClick = { cb.onOpen(item.shortcutPath) }
                    )

                    if (isLocal) {
                        HeroSecondaryPill(
                            icon = Icons.Outlined.AutoAwesome,
                            label = uiStr(R.string.prism_lib_quick_presets),
                            accented = true,
                            compact = narrowPortrait,
                            onClick = {
                                cb.onAction(item.shortcutPath, com.winlator.cmod.ui.report.PrismGamePresets.ACTION_OPEN_PRESETS)
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortraitHeroSpecFlowRow(item: LibraryItem) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (item.lastAvgFps > 0) {
            HeroSpecPill(
                text = uiStr(R.string.prism_lib_avg_fps_badge, item.lastAvgFps),
                accented = true,
                icon = Icons.Outlined.Speed
            )
        }
        if (item.containerName.isNotBlank()) {
            HeroSpecPill(text = item.containerName)
        }
        val compactRes = formatCompactScreenSize(item.screenSize)
        if (compactRes.isNotBlank()) {
            HeroSpecPill(text = compactRes)
        }
        if (item.frameGenBadge.isNotBlank()) {
            HeroSpecPill(text = item.frameGenBadge, accented = true)
        }
        if (item.controlBadge.isNotBlank()) {
            HeroSpecPill(text = resolveControlBadgeLabel(item.controlBadge))
        }
    }
}

@Composable
private fun HeroSpecPill(
    text: String,
    accented: Boolean = false,
    icon: ImageVector? = null
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val bg = when {
        tokens.isProTitanium && accented -> MaterialTheme.colorScheme.primary
        tokens.isProTitanium -> MaterialTheme.colorScheme.surface.copy(alpha = if (isLight) 0.92f else 0.84f)
        accented -> MaterialTheme.colorScheme.primary.copy(alpha = if (isLight) 0.14f else 0.18f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = if (isLight) 0.88f else 0.78f)
    }
    val border = when {
        tokens.isProTitanium && accented -> null
        tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
        accented -> BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f))
        else -> BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val fg = when {
        tokens.isProTitanium && accented -> MaterialTheme.colorScheme.onPrimary
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
        accented -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = CircleShape,
        color = bg,
        border = border
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.5.dp, vertical = 3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 10.5.sp),
                fontWeight = if (accented) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HeroSecondaryPill(
    icon: ImageVector,
    label: String,
    accented: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        tokens.isProTitanium -> MaterialTheme.colorScheme.surfaceVariant
        isLight -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.80f)
    }
    val border = when {
        tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
        accented -> BorderStroke(0.7.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
        else -> BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val iconTint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface
    else if (accented) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .height(42.dp)
            .atelierPressScale(interaction, 0.96f),
        shape = CircleShape,
        color = bg,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = border
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 9.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * One-Hand Horizontal Cover Dock directly beneath the Portrait Hero Stage.
 * Tapping or swiping selects which game headlines the stage.
 */
@Composable
private fun PortraitOneHandCoverDock(
    items: List<LibraryItem>,
    focusedIndex: Int,
    onSelect: (LibraryItem) -> Unit,
    onOpenFocused: (LibraryItem) -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val listState = rememberLazyListState()
    LaunchedEffect(focusedIndex) {
        if (focusedIndex in items.indices) {
            listState.animateScrollToItem(focusedIndex)
        }
    }

    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(items, key = { _, it -> "dock:${it.id}" }) { index, candidate ->
            val selected = index == focusedIndex
            val cardShape = RoundedCornerShape(12.dp)
            val useSpectralRim = tokens.isProTitanium && selected
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.0f else 0.92f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                label = "dockScale"
            )
            Surface(
                onClick = {
                    if (selected) onOpenFocused(candidate) else onSelect(candidate)
                },
                modifier = Modifier
                    .size(width = 66.dp, height = 94.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .then(
                        if (useSpectralRim) {
                            Modifier.prismSpectralBorder(
                                shape = cardShape,
                                width = 1.25.dp,
                                alpha = 0.95f
                            )
                        } else {
                            Modifier
                        }
                    ),
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = when {
                    useSpectralRim -> null
                    selected -> BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary)
                    else -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                },
                shadowElevation = if (selected) (if (tokens.isLight) 5.dp else 4.dp) else 0.dp
            ) {
                Box(Modifier.fillMaxSize()) {
                    LibraryArtworkOrCartridge(
                        item = candidate,
                        preferBanner = false,
                        fullResolution = false,
                        forceDarkCartridge = false,
                        showCartridgeText = false,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!selected) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                    }
                }
            }
        }
    }
}

@Composable
private fun PrismEmptyLibraryQuickStart(
    onScanLocal: () -> Unit,
    onOpenStores: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .atelierTopSpecular(isLight = isLight, cornerInsetDp = 20.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
            shadowElevation = tokens.cardShadowElevation,
            tonalElevation = 0.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    modifier = Modifier.size(62.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = if (tokens.isProTitanium) tokens.iconBadgeIdleBg
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                    border = BorderStroke(
                        if (tokens.isProTitanium) tokens.cardBorderWidth else 0.7.dp,
                        if (tokens.isProTitanium) tokens.cardBorderColor else MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(R.drawable.winlator_launcher_full),
                            contentDescription = "Winlator Prism",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = uiStr(R.string.prism_lib_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = uiStr(R.string.prism_lib_empty_guide),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onScanLocal,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .then(
                                if (tokens.isProTitanium) {
                                    Modifier.prismSpectralBorder(CircleShape, width = 1.dp, alpha = 0.90f)
                                } else {
                                    Modifier
                                }
                            ),
                        shape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = uiStr(R.string.prism_lib_empty_scan_local),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenStores,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(12.dp),
                        color = if (tokens.isProTitanium) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Storefront,
                                null,
                                Modifier.size(16.dp),
                                tint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = uiStr(R.string.prism_lib_empty_open_stores),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val bg = if (onArtwork) Color(0xA6141416) else MaterialTheme.colorScheme.surface
    val border = when {
        onArtwork && tokens.isProTitanium -> Color.White.copy(alpha = 0.16f)
        onArtwork -> legacyStageAccent.copy(alpha = 0.36f)
        else -> tokens.cardBorderColor
    }
    val ink = if (onArtwork) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface
    val hint = if (onArtwork) Color(0xFFF5F5F7).copy(alpha = 0.56f) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.75.dp, border),
        shadowElevation = if (!onArtwork) tokens.cardShadowElevation else 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Search, null, tint = hint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        uiStr(R.string.ui_search_games),
                        color = hint,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChanged,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = ink),
                    cursorBrush = SolidColor(if (onArtwork && tokens.isProTitanium) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.primary),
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
    val tokens = LocalPrismVisualTokens.current
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.55f else 0.45f),
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AtelierIconBadge(icon = icon, active = !tokens.isProTitanium)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val tokens = LocalPrismVisualTokens.current
    val gog = item.shortcutPath.startsWith("gog://")
    val steam = item.shortcutPath.startsWith("steam://")
    val extra = com.winlator.cmod.stores.LudashiStore.fromPath(item.shortcutPath)
    val color = if (onArtwork) Color(0xFFF5F5F7).copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
    if (!gog && !steam && extra == null) {
        val text = buildString {
            append(item.containerName)
            val res = formatCompactScreenSize(item.screenSize)
            if (res.isNotBlank() && !item.containerName.contains(res, ignoreCase = true)) {
                append(" · ").append(res)
            }
        }
        Text(
            text = text,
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
            color = if (onArtwork) Color(0xA6141416) else MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                0.5.dp,
                if (onArtwork) Color.White.copy(alpha = 0.14f) else tokens.cardBorderColor
            )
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
                    tint = if (gog || extra != null) Color.Unspecified else if (onArtwork) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (gog) "GOG" else extra?.title ?: "Steam",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (onArtwork) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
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
            val pillBg = if (onArtwork) Color(0xA6141416) else MaterialTheme.colorScheme.surface
            val pillBorder = if (onArtwork) Color.White.copy(alpha = 0.16f) else tokens.cardBorderColor
            val textColor = if (onArtwork) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface
            val accentTint = when {
                onArtwork && tokens.isProTitanium -> Color(0xFFF5F5F7)
                onArtwork -> legacyStageAccent
                else -> MaterialTheme.colorScheme.primary
            }
            Surface(
                onClick = { expanded = true },
                shape = CircleShape,
                color = pillBg,
                border = BorderStroke(0.75.dp, pillBorder),
                shadowElevation = if (!onArtwork) tokens.cardShadowElevation else 0.dp,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Outlined.Storefront, null, Modifier.size(15.dp), tint = accentTint)
                    Text(
                        uiStr(R.string.steam_ui_stores),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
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
                HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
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
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val bg: Color
    val border: BorderStroke?
    val textColor: Color
    if (tokens.isProTitanium) {
        bg = when {
            selected && onArtwork -> Color(0xFFF5F5F7)
            selected -> MaterialTheme.colorScheme.primary
            onArtwork -> Color(0x88141416)
            else -> MaterialTheme.colorScheme.surfaceVariant
        }
        border = when {
            selected -> null
            onArtwork -> BorderStroke(0.65.dp, Color.White.copy(alpha = 0.14f))
            else -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
        }
        textColor = when {
            selected && onArtwork -> Color(0xFF000000)
            selected -> MaterialTheme.colorScheme.onPrimary
            onArtwork -> Color(0xFFF5F5F7).copy(alpha = 0.80f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    } else {
        val accent = if (onArtwork) legacyStageAccent else MaterialTheme.colorScheme.primary
        bg = when {
            selected -> accent.copy(alpha = if (onArtwork) 0.24f else 0.12f)
            onArtwork -> Color.Black.copy(alpha = 0.34f)
            else -> Color.Transparent
        }
        border = BorderStroke(
            0.75.dp,
            when {
                selected -> accent.copy(alpha = if (onArtwork) 0.55f else 0.36f)
                onArtwork -> Color.White.copy(alpha = 0.18f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        )
        textColor = when {
            selected -> accent
            onArtwork -> Color(0xFFF5F5F7).copy(alpha = 0.80f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        onClick = click,
        shape = CircleShape,
        color = bg,
        border = border,
        tonalElevation = 0.dp
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.5.dp),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CompactArtworkCard(item: LibraryItem, cb: LibraryCallbacks) {
    RequestArtworkCompat(item, cb)
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val posterPath = libraryPosterPath(item, preferBanner = true)
    val posterBmp = rememberLibraryPosterBitmap(posterPath, fullResolution = false)
    val hasPoster = isHighResPosterBitmap(posterBmp)
    val iconBmp = rememberLibraryIconBitmap(item.iconPath, item.fallbackIcon)
    val dominantAccent = rememberDominantAccent("compact:${item.id}", posterBmp ?: iconBmp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .atelierTopSpecular(isLight = isLight, cornerInsetDp = 18.dp)
            .combinedClickable(
                onClick = { cb.onOpen(item.shortcutPath) },
                onLongClick = { cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_SETTINGS) }
            ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Box {
            if (hasPoster) {
                Image(
                    bitmap = posterBmp!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.28f)
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            listOf(
                                dominantAccent.copy(alpha = if (tokens.isProTitanium) (if (isLight) 0.05f else 0.09f) else (if (isLight) 0.08f else 0.14f)),
                                Color.Transparent
                            )
                        )
                    )
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface.copy(0.42f),
                            MaterialTheme.colorScheme.surface.copy(0.88f),
                            MaterialTheme.colorScheme.surface.copy(0.98f)
                        )
                    )
                )
            )
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryArtworkOrCartridge(
                    item = item,
                    preferBanner = false,
                    fullResolution = false,
                    forceDarkCartridge = !isLight,
                    showCartridgeText = false,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.lastAvgFps > 0) {
                            Surface(
                                shape = CircleShape,
                                color = if (tokens.isProTitanium) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                                border = BorderStroke(
                                    0.5.dp,
                                    if (tokens.isProTitanium) tokens.cardBorderColor
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                )
                            ) {
                                Text(
                                    text = "${item.lastAvgFps} FPS",
                                    style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                    }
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
    val tokens = LocalPrismVisualTokens.current
    val isLight = tokens.isLight
    val legacyStageAccent = if (!isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val posterPath = libraryPosterPath(item, preferBanner = false)
    val posterBmp = rememberLibraryPosterBitmap(posterPath, fullResolution = false)
    val hasPoster = isHighResPosterBitmap(posterBmp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .atelierTopSpecular(isLight = isLight, cornerInsetDp = 17.dp)
            .combinedClickable(
                onClick = { cb.onOpen(item.shortcutPath) },
                onLongClick = { cb.onAction(item.shortcutPath, LibraryComposeHost.ACTION_SETTINGS) }
            ),
        shape = RoundedCornerShape(17.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp
    ) {
        Box(Modifier.aspectRatio(2f / 3f)) {
            LibraryArtworkOrCartridge(
                item = item,
                preferBanner = false,
                fullResolution = false,
                forceDarkCartridge = false,
                showCartridgeText = false,
                modifier = Modifier.fillMaxSize()
            )
            if (hasPoster) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(0.18f), Color.Transparent, Color.Black.copy(0.88f))
                        )
                    )
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Transparent,
                                tokens.heroScrimBase.copy(alpha = if (isLight) 0.92f else 0.94f)
                            )
                        )
                    )
                )
            }
            val onDarkOverlay = hasPoster || !isLight
            val titleColor = if (onDarkOverlay) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface
            if (item.lastAvgFps > 0) {
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    shape = CircleShape,
                    color = if (onDarkOverlay) Color(0xBF141416) else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    border = BorderStroke(
                        0.6.dp,
                        when {
                            onDarkOverlay && tokens.isProTitanium -> Color.White.copy(alpha = 0.18f)
                            onDarkOverlay -> legacyStageAccent.copy(alpha = 0.48f)
                            tokens.isProTitanium -> tokens.cardBorderColor
                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
                        }
                    )
                ) {
                    Text(
                        text = "${item.lastAvgFps} FPS",
                        style = MaterialTheme.typography.labelSmall.technicalMonospace().copy(fontSize = 9.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            onDarkOverlay && tokens.isProTitanium -> Color(0xFFF5F5F7)
                            onDarkOverlay -> legacyStageAccent
                            tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                    )
                }
            }
            Column(Modifier.align(Alignment.BottomStart).padding(start = 11.dp, end = 50.dp, bottom = 11.dp)) {
                Text(
                    item.name,
                    color = titleColor,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                LibraryStoreLabel(item, onArtwork = onDarkOverlay)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp)) { MenuButtonCompat(item, cb, light = onDarkOverlay) }
            Box(Modifier.align(Alignment.BottomEnd).padding(9.dp)) { PlayCompat(item, cb, overlay = onDarkOverlay) }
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

@Composable
private fun PlayCompat(item: LibraryItem, cb: LibraryCallbacks, overlay: Boolean) {
    val tokens = LocalPrismVisualTokens.current
    val bg = if (overlay && tokens.isProTitanium) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.primary
    val fg = if (overlay && tokens.isProTitanium) Color(0xFF000000) else MaterialTheme.colorScheme.onPrimary
    Surface(
        onClick = { cb.onRun(item.shortcutPath) },
        modifier = Modifier.size(if (overlay) 36.dp else 40.dp),
        shape = CircleShape,
        color = bg,
        contentColor = fg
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
            color = Color.Black.copy(alpha = 0.44f)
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
    val tokens = LocalPrismVisualTokens.current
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
                color = tokens.dividerColor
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
            HorizontalDivider(thickness = 0.5.dp, color = tokens.dividerColor)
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
    val tokens = LocalPrismVisualTokens.current
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val iconTint = when {
        destructive -> MaterialTheme.colorScheme.error
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        onClick = click,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (destructive)
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.55f else 0.45f),
        border = BorderStroke(
            tokens.cardBorderWidth,
            if (destructive) MaterialTheme.colorScheme.error.copy(alpha = 0.36f)
            else tokens.cardBorderColor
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

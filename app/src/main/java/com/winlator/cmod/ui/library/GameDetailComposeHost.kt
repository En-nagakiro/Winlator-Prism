package com.winlator.cmod.ui.library

import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.AtelierSectionEyebrow
import com.winlator.cmod.ui.KeepLandscapeChromeHidden
import com.winlator.cmod.ui.applyAppFullscreen
import com.winlator.cmod.ui.atelierPressScale
import com.winlator.cmod.ui.atelierTopSpecular
import com.winlator.cmod.ui.prismSpectralBorder
import com.winlator.cmod.ui.report.PrismGameFpsStore
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZShapes
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.theme.technicalMonospace
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.file.Files

interface GameDetailCallbacks {
    fun onPlay()
    fun onConfigure()
    fun onArguments()
    fun onSaves()
    fun onFavorite(favorite: Boolean)
    fun onRemove()
    fun onHome()
}

interface LocalGameDetailCallbacks : GameDetailCallbacks {
    fun onPresets()
    fun onRuntimes()
    fun onCustomArtwork()
    fun onExport()
}

interface StoreDetailCallbacks : GameDetailCallbacks { fun onStoreExecutable() }

interface SteamDetailCallbacks : GameDetailCallbacks { fun onSteamMode(mode: String); fun onSteamExecutable() }

object GameDetailComposeHost {
    internal val shortcutMetadataRevision = mutableIntStateOf(0)

    @JvmStatic
    fun notifyShortcutMetadataChanged() {
        shortcutMetadataRevision.intValue++
    }

    @Composable
    fun StoreContent(
        title: String,
        brand: String,
        artwork: String?,
        favorite: Boolean,
        shortcut: Shortcut?,
        callbacks: GameDetailCallbacks,
        installedSize: String?,
        installed: Boolean = true,
        executable: String = "",
        installOptions: @Composable () -> Unit = {},
        information: @Composable () -> Unit
    ) {
        CompositionLocalProvider(
            LocalStoreInformation provides information,
            LocalStoreSize provides installedSize,
            LocalStoreDetail provides true,
            LocalStoreInstalled provides installed,
            LocalStoreExecutable provides executable,
            LocalStoreInstallOptions provides installOptions
        ) {
            GameDetailScreen(title, brand, artwork, null, favorite, shortcut, callbacks)
        }
    }

    @JvmStatic
    fun createSteam(context: Context, title: String, artwork: String?, id: Int, callbacks: GameDetailCallbacks): ComposeView =
        ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZTheme {
                    val revision = com.winlator.cmod.steam.SteamGames.version
                    val shortcut by produceState<Shortcut?>(null, id, revision) {
                        value = withContext(Dispatchers.IO) { com.winlator.cmod.steam.SteamGames.shortcut(context, id) }
                    }
                    GameDetailScreen(
                        title,
                        "Steam",
                        artwork,
                        null,
                        context.getSharedPreferences("steam-settings", 0).getBoolean("favorite-$id", false),
                        shortcut,
                        callbacks,
                        id
                    )
                }
            }
        }

    @JvmStatic
    fun create(
        context: Context,
        title: String,
        subtitle: String,
        artworkPath: String?,
        fallback: Bitmap?,
        favorite: Boolean,
        shortcut: Shortcut,
        callbacks: GameDetailCallbacks
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZTheme {
                    CompositionLocalProvider(LocalArtworkMotion provides rememberArtworkMotionEnabled()) {
                        GameDetailScreen(title, subtitle, artworkPath, fallback, favorite, shortcut, callbacks)
                    }
                }
            }
        }
    }
}

private val LocalStoreDetail = compositionLocalOf { false }
private val LocalStoreExecutable = compositionLocalOf { "" }
private val LocalStoreInstalled = compositionLocalOf { true }
private val LocalStoreInstallOptions = compositionLocalOf<@Composable () -> Unit> { {} }
private val LocalStoreSize = compositionLocalOf<String?> { null }
private val LocalStoreInformation = compositionLocalOf<@Composable () -> Unit> { {} }
private val LocalSteamInfoId = compositionLocalOf<Int?> { null }
private val LocalSteamDetail = compositionLocalOf { false }
private val LocalSteamReady = compositionLocalOf { true }
private val LocalSteamExecutable = compositionLocalOf { "" }
private val LocalSteamMode = compositionLocalOf { "RealSteam" }

private data class BentoStatTileModel(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val accented: Boolean = false
)

private data class BentoActionTileModel(
    val icon: ImageVector,
    val label: String,
    val accented: Boolean = false,
    val onClick: () -> Unit
)

internal fun resolveDetailArtworkPath(
    artworkPath: String?,
    shortcutPath: String?,
    landscape: Boolean,
    externalStorageDir: File = Environment.getExternalStorageDirectory(),
    steamId: Int? = null,
    cacheDir: File? = null
): String? {
    if (!shortcutPath.isNullOrBlank()) {
        val baseName = FileUtils.getBasename(shortcutPath)
        if (baseName.isNotBlank()) {
            val userFile = File(externalStorageDir, "Winlator/icons/$baseName.user.png")
            if (userFile.isFile) return userFile.path
            val coverFile = File(externalStorageDir, "Winlator/covers/$baseName.png")
            val bannerFile = File(externalStorageDir, "Winlator/banners/$baseName.png")
            if (!landscape) {
                if (coverFile.isFile) return coverFile.path
            } else {
                if (bannerFile.isFile) return bannerFile.path
            }
        }
    }
    if (steamId != null && cacheDir != null) {
        val steamCover = File(cacheDir, "steam-art/$steamId-cover.jpg")
        val steamBanner = File(cacheDir, "steam-art/$steamId-banner.jpg")
        if (!landscape && steamCover.isFile) return steamCover.path
        if (landscape && steamBanner.isFile) return steamBanner.path
    }
    if (!artworkPath.isNullOrBlank() && File(artworkPath).isFile) return artworkPath
    if (!shortcutPath.isNullOrBlank()) {
        val baseName = FileUtils.getBasename(shortcutPath)
        if (baseName.isNotBlank()) {
            val fallbackFile = File(
                externalStorageDir,
                if (!landscape) "Winlator/banners/$baseName.png" else "Winlator/covers/$baseName.png"
            )
            if (fallbackFile.isFile) return fallbackFile.path
        }
    }
    return null
}

@Composable
private fun GameDetailScreen(
    title: String,
    subtitle: String,
    artworkPath: String?,
    fallback: Bitmap?,
    initialFavorite: Boolean,
    shortcut: Shortcut?,
    callbacks: GameDetailCallbacks,
    steamId: Int? = null
) {
    val activity = LocalContext.current as? MainActivity
    val context = LocalContext.current.applicationContext
    val cfg = LocalConfiguration.current
    val landscape = com.winlator.cmod.ui.PrismEdgeLayout.useTwoPaneLayout(cfg.screenWidthDp, cfg.screenHeightDp)
    if (landscape) KeepLandscapeChromeHidden(activity, restoreChromeOnPortrait = false)
    DisposableEffect(activity, landscape) {
        activity?.setBottomNavigationVisible(false)
        activity?.setMainToolbarVisible(false)
        onDispose { }
    }

    // Re-resolve artwork when LibraryImageCache / Steam artwork revision bumps or orientation changes:
    // portrait reuses the full-res downloaded cover (600x900) in a zero-crop showcase;
    // landscape prefers wide high-res heroes/banners (1920x620). Custom user artwork always takes priority.
    val artworkRevision = LibraryImageCache.revision
    val steamArtRevision = if (steamId != null) com.winlator.cmod.steam.SteamLibrary.artworkVersion else 0
    val effectiveArtworkPath = remember(artworkPath, shortcut?.file?.path, landscape, artworkRevision, steamId, steamArtRevision) {
        resolveDetailArtworkPath(
            artworkPath = artworkPath,
            shortcutPath = shortcut?.file?.path,
            landscape = landscape,
            steamId = steamId,
            cacheDir = context.cacheDir
        )
    }

    val key = LibraryImageCache.keyFor(effectiveArtworkPath)
    val artwork by produceState(LibraryImageCache.peek(key), key, effectiveArtworkPath, landscape, artworkRevision, steamArtRevision) {
        value = withContext(Dispatchers.IO) {
            LibraryImageCache.load(effectiveArtworkPath) ?: steamId?.let { id ->
                PrismOfficialArtworkFetcher.loadOfficialSteamBitmap(id, landscape)
            }
        }
    }

    var resumeSerial by remember { mutableIntStateOf(0) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeSerial++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val storeSize = LocalStoreSize.current
    val steamDataRevision = if (steamId != null) com.winlator.cmod.steam.SteamUserData.contentRevision.intValue else 0
    val detailTelemetry by produceState(GameStats() to 0, shortcut?.file?.path, title, steamId, steamDataRevision, resumeSerial) {
        // Let the 240ms fragment push transition finish before triggering secondary stat recompositions.
        if (resumeSerial == 0) delay(250L)
        val firstPass = withContext(Dispatchers.IO) {
            val loaded = shortcut?.let { GameStatsLoader.load(context, it) } ?: GameStats()
            val steamPlay = steamId?.let { com.winlator.cmod.steam.SteamUserData.game(context, it) }
            val fps = PrismGameFpsStore.getAvgFps(context, title)
            val cached = shortcut?.let { GameStatsLoader.cachedSize(context, it) }
            val fastSize = storeSize ?: if (cached?.fresh == true) cached.text else null
            val basic = loaded.copy(
                playtimeMillis = maxOf(
                    loaded.playtimeMillis,
                    steamPlay?.optLong("playtimeForever")?.coerceAtLeast(0L)?.times(60000L) ?: 0L
                ),
                lastPlayedMillis = maxOf(
                    loaded.lastPlayedMillis,
                    steamPlay?.optLong("rtimeLastPlayed")?.coerceAtLeast(0L)?.times(1000L) ?: 0L
                ),
                sizeText = fastSize
            )
            basic to fps
        }
        value = firstPass
        if (firstPass.first.sizeText == null) {
            val computedSize = withContext(Dispatchers.IO) {
                shortcut?.let { GameStatsLoader.sizeText(context, it) }
                    ?: steamId?.let { installedSteamSizeText(context, it) }
            }
            if (computedSize != null) {
                value = firstPass.first.copy(sizeText = computedSize) to firstPass.second
            }
        }
    }
    val stats = detailTelemetry.first
    val lastAvgFps = detailTelemetry.second

    val metadataRevision = GameDetailComposeHost.shortcutMetadataRevision.intValue
    val modeBadge = remember(shortcut, subtitle, resumeSerial, metadataRevision) {
        resolveDetailModeSummary(shortcut, subtitle)
    }

    var favorite by remember(initialFavorite) { mutableStateOf(initialFavorite) }
    val toggle = { favorite = !favorite; callbacks.onFavorite(favorite) }
    val configured = true
    val executable = shortcut?.getExtra("steamExecutable").orEmpty()

    CompositionLocalProvider(
        LocalSteamExecutable provides executable,
        LocalSteamInfoId provides steamId,
        LocalSteamDetail provides (steamId != null),
        LocalSteamReady provides configured,
        LocalSteamMode provides (steamId?.let { com.winlator.cmod.steam.SteamSettings.mode(context, it) } ?: "RealSteam")
    ) {
        if (landscape) {
            LandscapeBentoDetail(
                title = title,
                subtitle = subtitle,
                artwork = artwork,
                fallbackIcon = fallback,
                favorite = favorite,
                stats = stats,
                lastAvgFps = lastAvgFps,
                modeBadge = modeBadge,
                shortcut = shortcut,
                callbacks = callbacks,
                toggle = toggle
            )
        } else {
            PortraitBentoDetail(
                title = title,
                subtitle = subtitle,
                artwork = artwork,
                fallbackIcon = fallback,
                favorite = favorite,
                stats = stats,
                lastAvgFps = lastAvgFps,
                modeBadge = modeBadge,
                shortcut = shortcut,
                callbacks = callbacks,
                toggle = toggle
            )
        }
    }
}

private fun resolveDetailModeSummary(shortcut: Shortcut?, subtitle: String): String {
    val renderer = when {
        shortcut?.useDisplayX == true -> "DisplayX"
        shortcut?.rendererNative == true -> "EGL"
        subtitle.contains("DisplayX", ignoreCase = true) -> "DisplayX"
        subtitle.contains("EGL", ignoreCase = true) -> "EGL"
        else -> "Vulkan"
    }
    if (shortcut == null) return renderer
    val direct = "1" == shortcut.getExtra("simTouchScreen", shortcut.container?.getExtra("simTouchScreen", "0") ?: "0")
    val rel = !direct && "1" == shortcut.getExtra("enableRelativeMouse", "0")
    val control = when {
        direct -> "direct_touch"
        rel -> "relative_mouse"
        else -> "touchpad"
    }
    return "$control|$renderer"
}

@Composable
private fun formatModeSummary(encoded: String): String {
    val parts = encoded.split('|')
    if (parts.size == 2) {
        return "${resolveControlBadgeLabel(parts[0])} · ${parts[1]}"
    }
    return encoded
}

@Composable
private fun buildBentoStatTiles(
    stats: GameStats,
    lastAvgFps: Int,
    modeSummary: String
): List<BentoStatTileModel> {
    val unrecorded = uiStr(R.string.prism_detail_stat_unrecorded)
    val playtimeValue = if (stats.playtimeMillis > 0L) formatPlaytime(stats.playtimeMillis) else unrecorded
    val fpsValue = if (lastAvgFps > 0) "$lastAvgFps FPS" else unrecorded
    val thirdLabel = if (stats.sizeText != null) uiStr(R.string.prism_detail_stat_storage)
    else uiStr(R.string.prism_detail_stat_launches)
    val thirdValue = stats.sizeText
        ?: if (stats.playCount > 0) uiStr(R.string.prism_detail_stat_times, stats.playCount) else unrecorded
    val thirdIcon = if (stats.sizeText != null) Icons.Outlined.Storage else Icons.Outlined.SportsEsports

    return listOf(
        BentoStatTileModel(
            icon = Icons.Outlined.Schedule,
            label = uiStr(R.string.prism_detail_stat_playtime),
            value = playtimeValue
        ),
        BentoStatTileModel(
            icon = Icons.Outlined.Speed,
            label = uiStr(R.string.prism_detail_stat_avg_fps),
            value = fpsValue,
            accented = lastAvgFps > 0
        ),
        BentoStatTileModel(
            icon = thirdIcon,
            label = thirdLabel,
            value = thirdValue
        ),
        BentoStatTileModel(
            icon = Icons.Outlined.Tune,
            label = uiStr(R.string.prism_detail_stat_mode),
            value = formatModeSummary(modeSummary)
        )
    )
}

private tailrec fun Context.findHostActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
private fun buildBentoActions(
    callbacks: GameDetailCallbacks,
    shortcut: Shortcut?
): List<BentoActionTileModel> {
    val local = callbacks as? LocalGameDetailCallbacks
    val context = LocalContext.current
    fun openCompatRescue() {
        val target = shortcut ?: return
        val act = context.findHostActivity() ?: return
        com.winlator.cmod.core.PrismCrashRecovery.showForShortcut(
            act,
            target,
            GameDetailComposeHost::notifyShortcutMetadataChanged
        )
    }
    return buildList {
        add(BentoActionTileModel(Icons.Outlined.Settings, uiStr(R.string.ui_configure), onClick = callbacks::onConfigure))
        if (local != null) {
            add(BentoActionTileModel(Icons.Outlined.Extension, uiStr(R.string.prism_detail_action_runtimes), onClick = local::onRuntimes))
            add(BentoActionTileModel(Icons.Outlined.Backup, savesLabel(), onClick = callbacks::onSaves))
            add(BentoActionTileModel(Icons.Outlined.Photo, uiStr(R.string.prism_detail_action_artwork), onClick = local::onCustomArtwork))
            add(BentoActionTileModel(Icons.Outlined.Dns, uiStr(R.string.ui_enter_container), onClick = callbacks::onArguments))
            add(BentoActionTileModel(Icons.Outlined.Home, uiStr(R.string.prism_detail_action_export_home), onClick = callbacks::onHome))
            add(BentoActionTileModel(Icons.Outlined.FileUpload, uiStr(R.string.prism_detail_action_export_file), onClick = local::onExport))
            if (shortcut != null) {
                add(BentoActionTileModel(Icons.Outlined.Healing, uiStr(R.string.prism_detail_action_compat_rescue), onClick = ::openCompatRescue))
            }
        } else {
            add(BentoActionTileModel(Icons.Outlined.Dns, uiStr(R.string.ui_enter_container), onClick = callbacks::onArguments))
            add(BentoActionTileModel(Icons.Outlined.Backup, savesLabel(), onClick = callbacks::onSaves))
            add(BentoActionTileModel(Icons.Outlined.Home, uiStr(R.string.prism_detail_action_export_home), onClick = callbacks::onHome))
            if (shortcut?.container != null) {
                add(
                    BentoActionTileModel(
                        icon = Icons.Outlined.Extension,
                        label = uiStr(R.string.prism_detail_action_runtimes),
                        onClick = { com.winlator.cmod.components.WindowsComponents.show(context, shortcut.container) }
                    )
                )
                add(BentoActionTileModel(Icons.Outlined.Healing, uiStr(R.string.prism_detail_action_compat_rescue), onClick = ::openCompatRescue))
            }
        }
    }
}

@Composable
private fun DetailHeroMedia(
    title: String,
    subtitle: String,
    artwork: Bitmap?,
    fallbackIcon: Bitmap?,
    forceDark: Boolean,
    alignment: Alignment = Alignment.Center,
    applyMotion: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val darkStageBase = if (!tokens.isLight) tokens.heroScrimBase else Color.Black
    val dominantAccent = rememberDominantAccent("detail:$title", artwork ?: fallbackIcon)
    Box(modifier.clipToBounds().background(if (forceDark) darkStageBase else MaterialTheme.colorScheme.background)) {
        if (isHighResPosterBitmap(artwork)) {
            Image(
                bitmap = artwork!!.asImageBitmap(),
                contentDescription = null,
                modifier = if (applyMotion) Modifier.fillMaxSize().kenBurns() else Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = alignment
            )
        } else {
            PrismCartridgeCover(
                title = title,
                microTag = subtitle,
                iconBitmap = fallbackIcon,
                accentColor = dominantAccent,
                forceDark = forceDark,
                showTitleAndTag = false,
                modifier = Modifier.fillMaxSize()
            )
        }
        val glowAlpha = ambientGlowAlpha(isLightTheme = !forceDark && tokens.isLight)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        dominantAccent.copy(alpha = glowAlpha),
                        Color.Transparent,
                        if (forceDark) Color.Black.copy(alpha = 0.86f) else Color.Transparent
                    )
                )
            )
        )
    }
}

@Composable
private fun ArtControls(favorite: Boolean, toggle: () -> Unit) {
    val activity = LocalContext.current as? androidx.activity.ComponentActivity
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        ArtButton({ activity?.onBackPressedDispatcher?.onBackPressed() }) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.ui_back), Modifier.size(20.dp))
        }
        ArtButton(toggle, accented = favorite) {
            Icon(
                if (favorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                stringResource(R.string.ui_favorite),
                tint = if (favorite && !tokens.isProTitanium) legacyStageAccent else Color(0xFFF5F5F7),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ArtButton(onClick: () -> Unit, accented: Boolean = false, content: @Composable () -> Unit) {
    val tokens = LocalPrismVisualTokens.current
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val useSpectralRim = tokens.isProTitanium && accented
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(42.dp)
            .then(
                if (useSpectralRim) {
                    Modifier.prismSpectralBorder(CircleShape, width = 1.dp, alpha = 0.90f)
                } else {
                    Modifier
                }
            ),
        shape = CircleShape,
        color = Color(0xA6141416),
        contentColor = Color(0xFFF5F5F7),
        border = when {
            useSpectralRim -> null
            accented -> BorderStroke(0.75.dp, legacyStageAccent.copy(alpha = 0.55f))
            else -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
        }
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun PortraitBentoDetail(
    title: String,
    subtitle: String,
    artwork: Bitmap?,
    fallbackIcon: Bitmap?,
    favorite: Boolean,
    stats: GameStats,
    lastAvgFps: Int,
    modeBadge: String,
    shortcut: Shortcut?,
    callbacks: GameDetailCallbacks,
    toggle: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val configuration = LocalConfiguration.current
    val scrollState = rememberScrollState()
    val statTiles = buildBentoStatTiles(stats, lastAvgFps, modeBadge)
    val actions = buildBentoActions(callbacks, shortcut)
    val localCallbacks = callbacks as? LocalGameDetailCallbacks
    val bgColor = MaterialTheme.colorScheme.background
    val artworkAspectRatio = if (artwork != null && artwork.width > 0 && artwork.height > 0) {
        artwork.width.toFloat() / artwork.height.toFloat()
    } else {
        2f / 3f
    }
    val isTallOrSquareArtwork = isHighResPosterBitmap(artwork) && artworkAspectRatio < 1.25f
    val heroMinHeight = minOf(280f, (configuration.screenHeightDp * 0.56f).coerceAtLeast(190f))
    val heroHeight = (computePortraitPosterStageHeightDp(
        screenWidthDp = configuration.screenWidthDp,
        screenHeightDp = configuration.screenHeightDp,
        hasTallOrSquarePoster = isTallOrSquareArtwork,
        posterAspectRatio = artworkAspectRatio
    ) * if (isTallOrSquareArtwork) 0.94f else 0.86f).coerceIn(heroMinHeight, 620f).dp

    Column(
        Modifier
            .fillMaxSize()
            .background(bgColor)
            .verticalScroll(scrollState)
    ) {
        // Full-Bleed 2:3 Tall Poster Stage (matching Option 2 Portrait Library visual language)
        Box(
            Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clipToBounds()
                .background(bgColor)
        ) {
            DetailHeroMedia(
                title = title,
                subtitle = subtitle,
                artwork = artwork,
                fallbackIcon = fallbackIcon,
                forceDark = !tokens.isLight,
                alignment = if (isTallOrSquareArtwork) BiasAlignment(0f, -0.94f) else Alignment.Center,
                applyMotion = false,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = scrollState.value * 0.34f
                    }
            )
            // Subtle top scrim for Back/Favorite controls + smooth bottom dissolve into page bg
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.22f),
                                0.12f to Color.Transparent,
                                0.74f to Color.Transparent,
                                0.84f to bgColor.copy(alpha = 0.76f),
                                0.94f to bgColor.copy(alpha = 0.96f),
                                1.0f to bgColor
                            )
                        )
                    )
            )
            ArtControls(favorite, toggle)
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (tokens.isProTitanium) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall.technicalMonospace(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 2x2 Compact Tabular-Monospace Stat Bento Tiles
            BentoStatsGrid(tiles = statTiles, onArtwork = false)

            LocalSteamInfoId.current?.let { com.winlator.cmod.steam.SteamGameInfoPanel(it) }

            // 2. Prominent Full-Width Launch CTA Bar + Elevated Presets Bento Tile
            if (LocalStoreInstalled.current) {
                PlayButton(
                    click = callbacks::onPlay,
                    chooseMode = { mode -> (callbacks as? SteamDetailCallbacks)?.onSteamMode(mode) },
                    chooseExecutable = {
                        if (callbacks is StoreDetailCallbacks) callbacks.onStoreExecutable()
                        else (callbacks as? SteamDetailCallbacks)?.onSteamExecutable()
                    }
                )

                if (localCallbacks != null) {
                    BentoPresetFeaturedCard(
                        onArtwork = false,
                        onClick = localCallbacks::onPresets
                    )
                }

                // 3. Clean Graphical 2-Column Bento Action Grid
                AtelierSectionEyebrow(title = uiStr(R.string.prism_detail_section_actions))
                BentoActionGrid(
                    actions = actions,
                    onArtwork = false
                )

                // Destructive Remove / Uninstall Bento Strip
                BentoDestructiveStrip(
                    label = if (LocalSteamDetail.current || LocalStoreDetail.current) {
                        stringResource(R.string.steam_ui_uninstall)
                    } else {
                        stringResource(R.string.remove)
                    },
                    onArtwork = false,
                    onClick = callbacks::onRemove
                )
            } else {
                LocalStoreInstallOptions.current()
            }

            LocalStoreInformation.current()
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun LandscapeBentoDetail(
    title: String,
    subtitle: String,
    artwork: Bitmap?,
    fallbackIcon: Bitmap?,
    favorite: Boolean,
    stats: GameStats,
    lastAvgFps: Int,
    modeBadge: String,
    shortcut: Shortcut?,
    callbacks: GameDetailCallbacks,
    toggle: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val darkStageBase = if (!tokens.isLight) tokens.heroScrimBase else Color.Black
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val statTiles = buildBentoStatTiles(stats, lastAvgFps, modeBadge)
    val actions = buildBentoActions(callbacks, shortcut)
    val localCallbacks = callbacks as? LocalGameDetailCallbacks

    Box(Modifier.fillMaxSize().background(darkStageBase)) {
        DetailHeroMedia(
            title = title,
            subtitle = subtitle,
            artwork = artwork,
            fallbackIcon = fallbackIcon,
            forceDark = true,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    listOf(
                        darkStageBase.copy(alpha = 0.84f),
                        darkStageBase.copy(alpha = 0.52f),
                        darkStageBase.copy(alpha = 0.76f)
                    )
                )
            )
        )

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
            val spreadMaxHeight = maxHeight
            val compactSpread = spreadMaxHeight < 380.dp || maxWidth < 680.dp
            ArtControls(favorite, toggle)

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (compactSpread) 14.dp else 20.dp,
                        end = if (compactSpread) 14.dp else 20.dp,
                        top = if (spreadMaxHeight < 380.dp) 54.dp else 66.dp,
                        bottom = if (spreadMaxHeight < 380.dp) 10.dp else 16.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (compactSpread) 12.dp else 16.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                // Left Spread: Title + Subtitle + 2x2 Frosted Titanium Stat Bento Tiles + Store Info
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(
                        text = title,
                        color = Color(0xFFF5F5F7),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = if (tokens.isProTitanium) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = if (tokens.isProTitanium) Color(0xFFA1A1A6) else legacyStageAccent.copy(alpha = 0.88f),
                        style = MaterialTheme.typography.bodySmall.technicalMonospace(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(12.dp))
                    BentoStatsGrid(tiles = statTiles, onArtwork = true)
                    Spacer(Modifier.height(8.dp))
                    LocalStoreInformation.current()
                    LocalSteamInfoId.current?.let {
                        com.winlator.cmod.steam.SteamGameInfoPanel(it, landscape = true, onArtwork = true)
                    }
                }

                // Right Spread: Frosted Titanium Bento Action Card
                Surface(
                    modifier = Modifier
                        .weight(1.06f)
                        .heightIn(max = (spreadMaxHeight - 82.dp).coerceAtLeast(180.dp))
                        .atelierTopSpecular(
                            isLight = false,
                            cornerInsetDp = 22.dp,
                            specularColor = if (tokens.isProTitanium) Color.White.copy(alpha = 0.14f) else null
                        ),
                    shape = RoundedCornerShape(22.dp),
                    color = if (tokens.isProTitanium) Color(0xE0141416) else darkStageBase.copy(alpha = 0.88f),
                    contentColor = Color(0xFFF5F5F7),
                    border = BorderStroke(
                        0.75.dp,
                        if (tokens.isProTitanium) Color.White.copy(alpha = 0.12f) else legacyStageAccent.copy(alpha = 0.30f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (LocalStoreInstalled.current) {
                            PlayButton(
                                click = callbacks::onPlay,
                                chooseMode = { mode -> (callbacks as? SteamDetailCallbacks)?.onSteamMode(mode) },
                                chooseExecutable = {
                                    if (callbacks is StoreDetailCallbacks) callbacks.onStoreExecutable()
                                    else (callbacks as? SteamDetailCallbacks)?.onSteamExecutable()
                                },
                                forceDarkAccent = true
                            )
                            if (localCallbacks != null) {
                                BentoPresetFeaturedCard(
                                    onArtwork = true,
                                    onClick = localCallbacks::onPresets
                                )
                            }
                            BentoActionGrid(actions = actions, onArtwork = true)
                            BentoDestructiveStrip(
                                label = if (LocalSteamDetail.current || LocalStoreDetail.current) {
                                    stringResource(R.string.steam_ui_uninstall)
                                } else {
                                    stringResource(R.string.remove)
                                },
                                onArtwork = true,
                                onClick = callbacks::onRemove
                            )
                        } else {
                            LocalStoreInstallOptions.current()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoPresetFeaturedCard(
    onArtwork: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = !onArtwork && tokens.isLight
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val accentCol = if (onArtwork) legacyStageAccent else MaterialTheme.colorScheme.primary
    val interaction = remember { MutableInteractionSource() }
    val cardBg = when {
        onArtwork && tokens.isProTitanium -> Color(0xFF1E1E22)
        onArtwork -> accentCol.copy(alpha = 0.16f)
        tokens.isProTitanium -> MaterialTheme.colorScheme.surface
        else -> accentCol.copy(alpha = 0.10f)
    }
    val borderColor = when {
        onArtwork && tokens.isProTitanium -> Color.White.copy(alpha = 0.18f)
        onArtwork -> accentCol.copy(alpha = 0.45f)
        tokens.isProTitanium -> tokens.cardBorderColor
        else -> accentCol.copy(alpha = 0.42f)
    }
    val titleColor = when {
        onArtwork && tokens.isProTitanium -> Color(0xFFF5F5F7)
        onArtwork -> accentCol
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
        else -> accentCol
    }
    val chevronTint = if (onArtwork) Color(0xFFA1A1A6) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .atelierPressScale(interaction, 0.98f)
            .atelierTopSpecular(
                isLight = isLight,
                cornerInsetDp = 16.dp,
                specularColor = if (onArtwork && tokens.isProTitanium) Color.White.copy(alpha = 0.14f) else null
            ),
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(if (tokens.isProTitanium && !onArtwork) tokens.cardBorderWidth else 0.75.dp, borderColor),
        shadowElevation = if (!onArtwork) tokens.cardShadowElevation else 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (onArtwork) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = RoundedCornerShape(9.dp),
                    color = if (tokens.isProTitanium) Color(0xFFF5F5F7) else accentCol.copy(alpha = 0.22f),
                    border = if (tokens.isProTitanium) null else BorderStroke(0.5.dp, accentCol.copy(alpha = 0.32f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = if (tokens.isProTitanium) Color(0xFF000000) else accentCol,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                AtelierIconBadge(icon = Icons.Outlined.AutoAwesome, active = true, size = 34.dp)
            }

            Text(
                text = uiStr(R.string.prism_detail_action_presets),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = chevronTint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun BentoStatsGrid(
    tiles: List<BentoStatTileModel>,
    onArtwork: Boolean
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = !onArtwork && tokens.isLight
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val cardBg = if (onArtwork) Color(0xCC141416) else MaterialTheme.colorScheme.surface
    val borderCol = when {
        onArtwork && tokens.isProTitanium -> Color.White.copy(alpha = 0.12f)
        onArtwork -> legacyStageAccent.copy(alpha = 0.24f)
        else -> tokens.cardBorderColor
    }
    val labelCol = if (onArtwork) Color(0xFFA1A1A6) else MaterialTheme.colorScheme.onSurfaceVariant
    val valueCol = if (onArtwork) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface
    val accentCol = when {
        onArtwork && tokens.isProTitanium -> Color(0xFFF5F5F7)
        onArtwork -> legacyStageAccent
        else -> MaterialTheme.colorScheme.primary
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { tile ->
                    val badgeBg = when {
                        tokens.isProTitanium && onArtwork && tile.accented -> Color(0xFFF5F5F7)
                        tokens.isProTitanium && onArtwork -> Color.White.copy(alpha = 0.08f)
                        tokens.isProTitanium && tile.accented -> tokens.iconBadgeActiveBg
                        tokens.isProTitanium -> tokens.iconBadgeIdleBg
                        tile.accented -> accentCol.copy(alpha = 0.16f)
                        onArtwork -> Color.White.copy(alpha = 0.08f)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val badgeFg = when {
                        tokens.isProTitanium && onArtwork && tile.accented -> Color(0xFF000000)
                        tokens.isProTitanium && onArtwork -> Color(0xFFF5F5F7)
                        tokens.isProTitanium && tile.accented -> tokens.iconBadgeActiveFg
                        tokens.isProTitanium -> tokens.iconBadgeIdleFg
                        tile.accented -> accentCol
                        else -> labelCol
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .atelierTopSpecular(
                                isLight = isLight,
                                cornerInsetDp = 14.dp,
                                specularColor = if (onArtwork && tokens.isProTitanium) Color.White.copy(alpha = 0.12f) else null
                            ),
                        shape = RoundedCornerShape(15.dp),
                        color = cardBg,
                        border = BorderStroke(
                            width = if (tile.accented && !tokens.isProTitanium) 0.75.dp else tokens.cardBorderWidth,
                            color = if (tile.accented && !tokens.isProTitanium) accentCol.copy(alpha = 0.45f) else borderCol
                        ),
                        shadowElevation = if (!onArtwork) tokens.cardShadowElevation else 0.dp,
                        tonalElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(30.dp),
                                shape = RoundedCornerShape(9.dp),
                                color = badgeBg
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = tile.icon,
                                        contentDescription = null,
                                        tint = badgeFg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = tile.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = labelCol,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tile.value,
                                    style = MaterialTheme.typography.bodyMedium.technicalMonospace().copy(fontSize = 13.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (tile.accented) accentCol else valueCol,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (row.size < 2) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BentoActionGrid(
    actions: List<BentoActionTileModel>,
    onArtwork: Boolean
) {
    val tokens = LocalPrismVisualTokens.current
    val isLight = !onArtwork && tokens.isLight
    val legacyStageAccent = if (!tokens.isLight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val cardBg = if (onArtwork) Color(0xFF1C1C20) else MaterialTheme.colorScheme.surface
    val borderCol = if (onArtwork) Color.White.copy(alpha = 0.12f) else tokens.cardBorderColor
    val accentCol = when {
        onArtwork && tokens.isProTitanium -> Color(0xFFF5F5F7)
        onArtwork -> legacyStageAccent
        else -> MaterialTheme.colorScheme.primary
    }
    val textCol = if (onArtwork) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { action ->
                    val interaction = remember(action.label) { MutableInteractionSource() }
                    Surface(
                        onClick = action.onClick,
                        interactionSource = interaction,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .atelierPressScale(interaction, 0.965f)
                            .atelierTopSpecular(
                                isLight = isLight,
                                cornerInsetDp = 14.dp,
                                specularColor = if (onArtwork && tokens.isProTitanium) Color.White.copy(alpha = 0.10f) else null
                            ),
                        shape = RoundedCornerShape(15.dp),
                        color = if (action.accented && !tokens.isProTitanium) accentCol.copy(alpha = if (onArtwork) 0.16f else 0.10f) else cardBg,
                        border = BorderStroke(
                            width = if (action.accented && !tokens.isProTitanium) 0.8.dp else tokens.cardBorderWidth,
                            color = if (action.accented && !tokens.isProTitanium) accentCol.copy(alpha = 0.45f) else borderCol
                        ),
                        shadowElevation = if (!onArtwork) tokens.cardShadowElevation else 0.dp,
                        tonalElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            if (onArtwork) {
                                Surface(
                                    modifier = Modifier.size(32.dp),
                                    shape = RoundedCornerShape(9.dp),
                                    color = when {
                                        tokens.isProTitanium && action.accented -> Color(0xFFF5F5F7)
                                        tokens.isProTitanium -> Color(0xFF28282D)
                                        else -> accentCol.copy(alpha = if (action.accented) 0.22f else 0.12f)
                                    },
                                    border = if (tokens.isProTitanium) {
                                        if (action.accented) null else BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f))
                                    } else {
                                        BorderStroke(0.5.dp, accentCol.copy(alpha = 0.30f))
                                    }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            action.icon,
                                            null,
                                            tint = when {
                                                tokens.isProTitanium && action.accented -> Color(0xFF000000)
                                                tokens.isProTitanium -> Color(0xFFF5F5F7)
                                                else -> accentCol
                                            },
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            } else {
                                AtelierIconBadge(
                                    icon = action.icon,
                                    active = action.accented || !tokens.isProTitanium,
                                    size = 32.dp
                                )
                            }
                            Text(
                                text = action.label,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                fontWeight = if (action.accented) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (action.accented) accentCol else textCol,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (row.size < 2) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BentoDestructiveStrip(
    label: String,
    onArtwork: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val errColor = if (onArtwork && tokens.isLight) Color(0xFFFF453A) else MaterialTheme.colorScheme.error
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(44.dp),
        shape = RoundedCornerShape(14.dp),
        color = errColor.copy(alpha = if (onArtwork) 0.14f else 0.09f),
        contentColor = errColor,
        border = BorderStroke(0.6.dp, errColor.copy(alpha = 0.34f))
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun savesLabel(): String = if (LocalSteamDetail.current && LocalSteamMode.current == "RealSteam")
    stringResource(R.string.steam_cloud_saves) else stringResource(R.string.ui_saves)

@Composable
private fun PlayButton(
    click: () -> Unit,
    chooseMode: (String) -> Unit,
    chooseExecutable: () -> Unit,
    forceDarkAccent: Boolean = false
) {
    val tokens = LocalPrismVisualTokens.current
    val steam = LocalSteamDetail.current
    val mode = LocalSteamMode.current
    val modeProgress = LocalSteamInfoId.current?.let { com.winlator.cmod.steam.SteamLaunch.modeStatus(it) }
    val modeBusy = modeProgress?.busy == true
    var expanded by remember { mutableStateOf(false) }

    val containerCol = when {
        forceDarkAccent && tokens.isProTitanium -> Color(0xFFF5F5F7)
        forceDarkAccent && !tokens.isLight -> MaterialTheme.colorScheme.primary
        forceDarkAccent -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    val contentCol = when {
        forceDarkAccent && tokens.isProTitanium -> Color(0xFF000000)
        forceDarkAccent && !tokens.isLight -> MaterialTheme.colorScheme.onPrimary
        forceDarkAccent -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onPrimary
    }
    val btnColors = ButtonDefaults.buttonColors(
        containerColor = containerCol,
        contentColor = contentCol
    )

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = click,
                enabled = LocalSteamReady.current && !modeBusy,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = if (steam) 48.dp else 50.dp)
                    .then(
                        if (tokens.isProTitanium) {
                            Modifier.prismSpectralBorder(
                                shape = CircleShape,
                                width = 1.dp,
                                alpha = if (forceDarkAccent) 0.95f else 0.90f
                            )
                        } else {
                            Modifier
                        }
                    ),
                shape = CircleShape,
                colors = btnColors
            ) {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(21.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (!LocalSteamReady.current) stringResource(R.string.steam_ui_configure_first)
                    else if (steam) stringResource(if (mode == "RealSteam") R.string.steam_ui_client else R.string.steam_ui_offline)
                    else stringResource(if (LocalStoreDetail.current && LocalStoreExecutable.current.isBlank()) R.string.steam_ui_choose_exe else R.string.ui_play),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (steam || LocalStoreDetail.current) {
                IconButton(onClick = chooseExecutable, enabled = !modeBusy, modifier = Modifier.size(42.dp)) {
                    Icon(
                        Icons.Outlined.FolderOpen,
                        stringResource(R.string.steam_ui_choose_exe),
                        tint = if (forceDarkAccent) Color(0xFFF5F5F7) else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (steam) {
                Box {
                    FilledTonalIconButton(
                        onClick = { expanded = true },
                        enabled = !com.winlator.cmod.steam.SteamSession.gameActive && !modeBusy
                    ) {
                        Icon(Icons.Outlined.ArrowDropDown, stringResource(R.string.steam_ui_launch))
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        listOf("RealSteam" to R.string.steam_ui_client, "Goldberg" to R.string.steam_ui_offline).forEach { (value, label) ->
                            DropdownMenuItem(
                                text = { Text(stringResource(label)) },
                                onClick = { expanded = false; chooseMode(value) },
                                trailingIcon = { if (mode == value) Icon(Icons.Outlined.Check, null) }
                            )
                        }
                    }
                }
            }
        }
        if (modeProgress != null && modeBusy) {
            Spacer(Modifier.height(6.dp))
            if (modeProgress.total > 0) {
                LinearProgressIndicator(
                    progress = { (modeProgress.done.toFloat() / modeProgress.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                when (modeProgress.stage) {
                    "download" -> stringResource(R.string.steam_mode_downloading)
                    "verify" -> stringResource(R.string.steam_mode_verifying)
                    "extract" -> stringResource(R.string.steam_mode_extracting)
                    "client" -> stringResource(R.string.steam_mode_client)
                    else -> stringResource(R.string.steam_mode_preparing)
                },
                style = MaterialTheme.typography.labelSmall
            )
        } else if (modeProgress?.error?.isNotBlank() == true) {
            Text(modeProgress.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun installedSteamSizeText(context: Context, id: Int): String? = runCatching {
    val record = File(context.filesDir, "steam-library/$id.json")
    if (!record.isFile) return@runCatching null
    val dir = com.winlator.cmod.steam.SteamStorage.directory(context, JSONObject(record.readText()))
    if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) return@runCatching null
    val deadline = android.os.SystemClock.uptimeMillis() + 3000L
    var size = 0L
    var examined = 0
    for (file in dir.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }) {
        if (++examined > 150000 || android.os.SystemClock.uptimeMillis() > deadline) break
        if (file.isFile && !Files.isSymbolicLink(file.toPath())) size += file.length()
    }
    if (size > 0) formatBinarySize(size) else null
}.getOrNull()

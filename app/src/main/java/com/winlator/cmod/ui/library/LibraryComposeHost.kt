package com.winlator.cmod.ui.library

import com.winlator.cmod.steam.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import android.content.Intent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.winlator.cmod.steam.SteamActivity
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.winlator.cmod.MainActivity
import com.winlator.cmod.ui.LibraryToolbarActions
import com.winlator.cmod.ui.applyAppFullscreen
import com.winlator.cmod.ui.theme.WinZTheme
import java.util.concurrent.atomic.AtomicInteger

@Immutable
data class LibraryItem @JvmOverloads constructor(
    val id: String,
    val shortcutPath: String,
    val name: String,
    val containerName: String,
    val coverPath: String?,
    val bannerPath: String?,
    val iconPath: String?,
    val fallbackIcon: Bitmap?,
    val favorite: Boolean,
    val lastRunAt: Long,
    val wineVersion: String? = null,
    val renderer: String? = null,
    val steamAppId: Int? = null,
    val screenSize: String = "",
    val frameGenBadge: String = "",
    val controlBadge: String = "",
    val lastAvgFps: Int = 0,
    val epicAppName: String? = null
)

@Stable
interface LibraryCallbacks {
    fun onOpen(shortcutPath: String)
    fun onRun(shortcutPath: String)
    fun onGridViewChanged(gridView: Boolean)
    fun onAction(shortcutPath: String, action: String)
    fun onArtworkNeeded(shortcutPath: String, kind: String)
    fun onImportShortcut() {}
    fun onImportConfigCode(shortcutPath: String, payload: com.winlator.cmod.ui.report.PrismConfigPayload) {}
}

@Stable
class LibrarySearchState {
    val fieldValue = mutableStateOf(TextFieldValue(""))

    val text: String
        get() = fieldValue.value.text

    fun onValueChange(value: TextFieldValue) {
        fieldValue.value = value
    }

    fun setQuery(value: String?) {
        val normalized = value?.trim().orEmpty()
        val current = fieldValue.value
        if (current.text == normalized) return
        fieldValue.value = TextFieldValue(normalized, selection = TextRange(normalized.length))
    }

    fun clear() {
        val current = fieldValue.value
        if (current.text.isEmpty() && current.composition == null && current.selection == TextRange(0)) return
        fieldValue.value = TextFieldValue("")
    }
}

class LibraryComposeController internal constructor(
    private val context: Context,
    private val items: MutableState<List<LibraryItem>>,
    private val grid: MutableState<Boolean>,
    private val searchState: LibrarySearchState,
    private val selectedShortcutPath: MutableState<String?>,
    private val showAddGames: MutableState<Boolean>
) {
    private val statePreferences = context.getSharedPreferences("library_compose_state", Context.MODE_PRIVATE)
    private val metadataGeneration = AtomicInteger(0)
    private val mainHandler = Handler(Looper.getMainLooper())
    companion object { private val metadataWorker = java.util.concurrent.Executors.newSingleThreadExecutor() }

    fun setItems(value: List<LibraryItem>) {
        val snapshot = value.toList()
        items.value = snapshot
        val generation = metadataGeneration.incrementAndGet()
        metadataWorker.execute {
            if (metadataGeneration.get() != generation) return@execute
            val resolved = resolveLibraryEnvironmentLabels(context, snapshot)
            mainHandler.post {
                if (metadataGeneration.get() == generation) items.value = resolved
            }
        }
    }

    fun dispose() { metadataGeneration.incrementAndGet() }

    fun showAddGamesChooser() { showAddGames.value = true }
    fun setGridView(value: Boolean) { grid.value = value }
    fun setSearchQuery(value: String?) { searchState.setQuery(value) }

    fun setSelectedShortcutPath(value: String?) {
        selectedShortcutPath.value = value
        statePreferences.edit().apply {
            if (value.isNullOrEmpty()) remove("selected_shortcut_path")
            else putString("selected_shortcut_path", value)
        }.apply()
    }
}

class LibraryComposeBinding internal constructor(
    val view: ComposeView,
    val controller: LibraryComposeController
)

object LibraryComposeHost {
    const val ACTION_SETTINGS = "settings"
    const val ACTION_ICON = "icon"
    const val ACTION_CLONE = "clone"
    const val ACTION_HOME = "home"
    const val ACTION_EXPORT = "export"
    const val ACTION_REMOVE = "remove"
    const val ACTION_FAVORITE = "favorite"
    const val ACTION_EXPORT_CODE = "export_code"
    const val ACTION_TOGGLE_TOUCH = "toggle_touch"
    const val ACTION_RUNTIMES = "runtimes"

    @JvmStatic
    fun create(
        context: Context,
        initialGridView: Boolean,
        callbacks: LibraryCallbacks
    ): LibraryComposeBinding {
        val activity = context as? MainActivity
        applyAppFullscreen(activity)
        activity?.let(LibraryToolbarActions::install)

        val items = mutableStateOf<List<LibraryItem>>(emptyList())
        val grid = mutableStateOf(initialGridView)
        val searchState = LibrarySearchState()
        val showAddGames = mutableStateOf(false)
        val selectedShortcutPath = mutableStateOf(
            context.getSharedPreferences("library_compose_state", Context.MODE_PRIVATE)
                .getString("selected_shortcut_path", null)
        )
        val controller = LibraryComposeController(
            context.applicationContext,
            items,
            grid,
            searchState,
            selectedShortcutPath,
            showAddGames
        )
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZTheme {
                    val libraryPrefs = remember { context.getSharedPreferences("library_compose_state", 0) }
                    val showUninstalled = remember { mutableStateOf(libraryPrefs.getBoolean("show-uninstalled", false)) }
                    CompositionLocalProvider(LocalArtworkMotion provides rememberArtworkMotionEnabled(), LocalShowUninstalled provides showUninstalled) {
                        val steam = observeSteam()
                        val libraryOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                        val fpsRefreshTick = remember { androidx.compose.runtime.mutableIntStateOf(0) }
                        LaunchedEffect(libraryOwner) {
                            libraryOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                                fpsRefreshTick.intValue++
                                awaitCancellation()
                            }
                        }
                        val recordedFpsMap by produceState<Map<String, Int>>(emptyMap(), fpsRefreshTick.intValue) {
                            value = withContext(Dispatchers.IO) {
                                com.winlator.cmod.ui.report.PrismGameFpsStore.getAll(context)
                            }
                        }
                        val enabled = SteamSettings.enabled(context)
                        val steamFilterAvailable = steamLibraryFilterAvailable(enabled, steam.signedIn, steam.savedAccount)
                        LaunchedEffect(enabled) {
                            val saved = withContext(Dispatchers.IO) { enabled && SteamCredentials.load(context) != null }
                            if (saved) context.startForegroundService(Intent(context, SteamService::class.java))
                        }
                        val steamItems = rememberSteamLibrary(context, steam.library, enabled, mainLibraryOnly = !showUninstalled.value)
                        val epicEnabled = com.winlator.cmod.epic.EpicSettings.enabled(context)
                        val epicState by com.winlator.cmod.epic.EpicSession.state.collectAsState()
                        LaunchedEffect(epicEnabled) {
                            if (epicEnabled) com.winlator.cmod.epic.EpicSession.init(context)
                        }
                        val epicItems = com.winlator.cmod.epic.rememberEpicLibrary(
                            context, epicState.games, epicEnabled, mainLibraryOnly = !showUninstalled.value
                        )
                        val merged = remember(items.value, steamItems, epicItems, recordedFpsMap) {
                            val knownSteam = steamItems.mapNotNull { SteamLibrary.appId(it.shortcutPath) }.toSet()
                            val local = items.value.filter { it.steamAppId == null || it.steamAppId !in knownSteam }
                                .map { item ->
                                    item.steamAppId?.let { id ->
                                        item.copy(id = "steam-$id", shortcutPath = "steam://$id", containerName = "Steam · Installed")
                                    } ?: item
                                }.distinctBy { it.id }
                            val localEpicNames = local.mapNotNull { it.epicAppName }.toSet()
                            val remoteEpic = epicItems.filter { it.epicAppName == null || it.epicAppName !in localEpicNames }
                            (local + steamItems + remoteEpic).map { item ->
                                val recorded = recordedFpsMap[item.name.trim()] ?: 0
                                if (recorded > 0 && item.lastAvgFps != recorded) item.copy(lastAvgFps = recorded) else item
                            }
                        }
                        val combined = remember(context, callbacks) { object : LibraryCallbacks {
                            override fun onOpen(path: String) {
                                when {
                                    com.winlator.cmod.epic.EpicLibrary.appName(path) != null -> com.winlator.cmod.epic.EpicLibrary.open(context, path)
                                    SteamLibrary.appId(path) != null -> SteamLibrary.open(context, path)
                                    else -> callbacks.onOpen(path)
                                }
                            }
                            override fun onRun(path: String) {
                                when {
                                    com.winlator.cmod.epic.EpicLibrary.appName(path) != null -> com.winlator.cmod.epic.EpicLibrary.open(context, path)
                                    SteamLibrary.appId(path) != null -> SteamLibrary.open(context, path)
                                    else -> callbacks.onRun(path)
                                }
                            }
                            override fun onGridViewChanged(value: Boolean) = callbacks.onGridViewChanged(value)
                            override fun onAction(path: String, action: String) {
                                when {
                                    com.winlator.cmod.epic.EpicLibrary.appName(path) != null -> com.winlator.cmod.epic.EpicLibrary.open(context, path)
                                    SteamLibrary.appId(path) != null -> SteamLibrary.open(context, path)
                                    else -> callbacks.onAction(path, action)
                                }
                            }
                            override fun onArtworkNeeded(path: String, kind: String) {
                                when {
                                    com.winlator.cmod.epic.EpicLibrary.appName(path) != null -> com.winlator.cmod.epic.EpicLibrary.requestArtwork(context, path, kind)
                                    SteamLibrary.appId(path) != null -> SteamLibrary.requestArtwork(context, path, kind)
                                    else -> callbacks.onArtworkNeeded(path, kind)
                                }
                            }
                            override fun onImportShortcut() = callbacks.onImportShortcut()
                            override fun onImportConfigCode(path: String, payload: com.winlator.cmod.ui.report.PrismConfigPayload) = callbacks.onImportConfigCode(path, payload)
                        } }
                        Box(Modifier.fillMaxSize()) {
                            LibraryRootWithoutEmptyDescription(
                                items = merged,
                                grid = grid.value,
                                searchState = searchState,
                                selectedShortcutPath = selectedShortcutPath,
                                callbacks = combined,
                                showAddGames = showAddGames,
                                steamFilterAvailable = steamFilterAvailable,
                                downloadBanner = {
                                    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                                    if (configuration.screenWidthDp <= configuration.screenHeightDp) {
                                        SteamDownloadPanel(steam)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        return LibraryComposeBinding(view, controller)
    }
}

internal enum class LibraryFilter { All, Favorites, Recent, Steam }

internal fun steamLibraryFilterAvailable(enabled: Boolean, signedIn: Boolean, savedAccount: Boolean): Boolean =
    enabled && (signedIn || savedAccount)

internal fun filterLibraryItems(items: List<LibraryItem>, filter: LibraryFilter): List<LibraryItem> {
    return when (filter) {
        LibraryFilter.All -> items.sortedByDescending(::isInstalledLibraryItem)
        LibraryFilter.Favorites -> items.filter { it.favorite }
        LibraryFilter.Recent -> items.sortedByDescending { it.lastRunAt }
        LibraryFilter.Steam -> items.filter { SteamLibrary.appId(it.shortcutPath) != null }
    }
}

internal fun filterLibraryStores(items: List<LibraryItem>, mask: Int): List<LibraryItem> = items.filter {
    val bit = when {
        it.shortcutPath.startsWith("steam://") -> 2
        it.epicAppName != null -> 4
        else -> 1
    }
    mask and bit != 0
}

internal fun isStoreRemotePath(path: String): Boolean =
    path.startsWith("steam://") || path.startsWith("epic://")

internal fun isInstalledLibraryItem(item: LibraryItem): Boolean {
    val remote = isStoreRemotePath(item.shortcutPath)
    return !remote || item.containerName.endsWith("· Installed")
}

package com.winlator.cmod.epic

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.winlator.cmod.ui.library.LibraryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object EpicLibrary {
    private val images = Executors.newFixedThreadPool(2)
    private val requested = ConcurrentHashMap.newKeySet<String>()

    fun appName(path: String): String? =
        path.removePrefix("epic://").takeIf { path.startsWith("epic://") }?.takeIf { it.isNotBlank() }

    fun items(context: Context, games: List<EpicGame>, mainLibraryOnly: Boolean = false): List<LibraryItem> {
        val source = games.ifEmpty { EpicGames.loadCachedGames(context) }
        val installedRecords = EpicGames.recordsDir(context).listFiles().orEmpty()
            .filter { it.isFile && it.extension == "json" }
            .mapNotNull { runCatching { it.nameWithoutExtension }.getOrNull() }
            .toSet()
        return source.mapNotNull { game ->
            val installed = EpicGames.installed(context, game.appName)
            if (mainLibraryOnly && !installed && !EpicSettings.libraryAdded(context, game.appName)) return@mapNotNull null
            val cover = EpicGames.artworkFile(context, game.appName, cover = true).takeIf { it.isFile && it.length() > 0L }
            val banner = EpicGames.artworkFile(context, game.appName, cover = false).takeIf { it.isFile && it.length() > 0L }
            LibraryItem(
                id = "epic-${game.appName}",
                shortcutPath = "epic://${game.appName}",
                name = game.title,
                containerName = if (installed || game.appName in installedRecords) "Epic Games · Installed" else "Epic Games · Not installed",
                coverPath = cover?.path,
                bannerPath = banner?.path,
                iconPath = null,
                fallbackIcon = null,
                favorite = EpicSettings.favorite(context, game.appName),
                lastRunAt = 0L,
                epicAppName = game.appName
            )
        }
    }

    fun requestArtwork(context: Context, path: String, kind: String) {
        val appName = appName(path) ?: return
        val key = "$appName-${if (kind.contains("banner", true)) "banner" else "cover"}"
        if (!requested.add(key)) return
        val app = context.applicationContext
        images.execute {
            try {
                val game = EpicSession.state.value.games.firstOrNull { it.appName == appName }
                    ?: EpicGames.loadCachedGames(app).firstOrNull { it.appName == appName }
                    ?: return@execute
                val cover = EpicGames.artworkFile(app, appName, cover = true)
                val banner = EpicGames.artworkFile(app, appName, cover = false)
                if (key.endsWith("cover") && (!cover.isFile || cover.length() == 0L)) EpicGames.ensureArtwork(app, game)
                if (key.endsWith("banner") && (!banner.isFile || banner.length() == 0L)) EpicGames.ensureArtwork(app, game)
            } finally {
                requested.remove(key)
            }
        }
    }

    fun open(context: Context, path: String) {
        val appName = appName(path) ?: return
        context.startActivity(Intent(context, EpicActivity::class.java).putExtra("epic_app_name", appName))
    }
}

@Composable
fun rememberEpicLibrary(
    context: Context,
    games: List<EpicGame>,
    enabled: Boolean = true,
    mainLibraryOnly: Boolean = false
): List<LibraryItem> {
    val changes = EpicGames.version
    val artwork = EpicGames.artworkVersion
    val items by produceState(emptyList<LibraryItem>(), games, enabled, changes, artwork, mainLibraryOnly) {
        value = if (enabled) withContext(Dispatchers.IO) {
            EpicLibrary.items(context, games, mainLibraryOnly)
        } else emptyList()
    }
    return items
}

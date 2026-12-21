package com.winlator.cmod.epic

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.ui.library.LibraryImageCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

/** Local installation records, artwork cache and shortcut helpers for Epic games. */
object EpicGames {
    private val revision = mutableIntStateOf(0)
    val version get() = revision.intValue
    private val artworkRevision = mutableIntStateOf(0)
    val artworkVersion get() = artworkRevision.intValue

    fun changed() {
        revision.intValue++
    }

    fun notifyArtworkChanged() {
        artworkRevision.intValue++
        runCatching { LibraryImageCache.notifyArtworkChanged() }
    }

    fun safeName(appName: String): String = appName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "game" }

    fun recordsDir(context: Context): File = File(context.filesDir, "epic-library").apply { mkdirs() }
    fun recordFile(context: Context, appName: String): File = File(recordsDir(context), safeName(appName) + ".json")
    fun info(context: Context, appName: String): JSONObject? = runCatching {
        val file = recordFile(context, appName)
        if (file.isFile) JSONObject(file.readText()) else null
    }.getOrNull()
    fun installed(context: Context, appName: String): Boolean = recordFile(context, appName).isFile

    fun directory(context: Context, appName: String): File =
        info(context, appName)?.optString("installPath")?.takeIf { it.isNotBlank() }?.let(::File)?.canonicalFile
            ?: EpicSettings.downloadDirectory(context, appName)

    fun writeRecord(
        context: Context,
        game: EpicGame,
        manifest: EpicManifest,
        dir: File,
        executable: String,
        installedSize: Long
    ) {
        val record = JSONObject()
            .put("appName", game.appName)
            .put("title", game.title)
            .put("namespace", game.namespace)
            .put("catalogItemId", game.catalogItemId)
            .put("buildVersion", manifest.meta.buildVersion.ifBlank { game.buildVersion })
            .put("launchExe", manifest.meta.launchExe)
            .put("launchCommand", manifest.meta.launchCommand)
            .put("executable", executable)
            .put("installPath", dir.canonicalPath)
            .put("installRoot", EpicSettings.root(context).canonicalPath)
            .put("installedSize", installedSize)
            .put("installedAt", System.currentTimeMillis())
            .put("requiresOwnershipToken", game.requiresOwnershipToken)
            .put("metadataSynced", game.metadataSynced)
        val file = recordFile(context, game.appName)
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(record.toString())
        check(temp.renameTo(file)) { "Cannot save Epic installation record" }
        changed()
    }

    fun catalogCacheFile(context: Context): File = File(context.filesDir, "epic-catalog-cache.json")

    fun loadCachedGames(context: Context): List<EpicGame> = runCatching {
        val root = JSONObject(catalogCacheFile(context).readText())
        val array = root.optJSONArray("games") ?: return emptyList()
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(EpicGame::fromJson)
        }
    }.getOrDefault(emptyList())

    fun saveCachedGames(context: Context, games: List<EpicGame>) {
        runCatching {
            val file = catalogCacheFile(context)
            val temp = File(file.parentFile, file.name + ".tmp")
            val json = JSONObject().put("games", JSONArray().apply { games.forEach { put(it.toJson()) } })
            temp.writeText(json.toString())
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }

    fun artworkFile(context: Context, appName: String, cover: Boolean): File =
        File(context.cacheDir, "epic-art/${safeName(appName)}-${if (cover) "cover" else "banner"}.jpg")

    fun ensureArtwork(context: Context, game: EpicGame): Pair<File?, File?> {
        val coverFile = artworkFile(context, game.appName, cover = true)
        val bannerFile = artworkFile(context, game.appName, cover = false)
        var changed = false
        if (!coverFile.isFile || coverFile.length() == 0L) {
            if (downloadBestImage(game, cover = true, coverFile)) changed = true
        }
        if (!bannerFile.isFile || bannerFile.length() == 0L) {
            if (downloadBestImage(game, cover = false, bannerFile)) changed = true
        }
        if (changed) notifyArtworkChanged()
        return (coverFile.takeIf { it.isFile && it.length() > 0L }) to
            (bannerFile.takeIf { it.isFile && it.length() > 0L })
    }

    private fun downloadBestImage(game: EpicGame, cover: Boolean, destination: File): Boolean {
        val preferred = if (cover) {
            listOf("DieselStoreFrontTall", "OfferImageTall", "Thumbnail", "CodeRedemption_340x440",
                "DieselStoreFrontWide", "OfferImageWide", "Feature")
        } else {
            listOf("DieselStoreFrontWide", "OfferImageWide", "Feature", "Thumbnail", "DieselStoreFrontTall")
        }
        val candidates = preferred.flatMap { type ->
            game.images.filter { it.type.equals(type, ignoreCase = true) }
        } + game.images
        for (image in candidates.distinctBy { it.url }) {
            if (!image.url.startsWith("https://")) continue
            if (download(image.url, destination)) return true
        }
        return false
    }

    private fun download(url: String, destination: File): Boolean {
        destination.parentFile?.mkdirs()
        val temp = File(destination.parentFile, destination.name + ".tmp")
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", EpicApi.USER_AGENT)
            }
            if (connection.responseCode != 200) return false
            connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
            if (temp.length() <= 0L) return false
            if (destination.exists()) destination.delete()
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
            true
        } catch (_: Exception) {
            temp.delete()
            false
        } finally {
            connection?.disconnect()
        }
    }

    fun shortcut(context: Context, appName: String): Shortcut? {
        revision.intValue
        for (container in ContainerManager(context).containers) {
            val file = container.desktopDir.listFiles().orEmpty().firstOrNull { candidate ->
                candidate.extension == "desktop" && runCatching {
                    candidate.useLines { lines -> lines.any { it.trim() == "epicAppName=$appName" } }
                }.getOrDefault(false)
            } ?: continue
            return Shortcut(container, file)
        }
        return null
    }

    fun findExecutables(directory: File): List<String> {
        if (!directory.isDirectory) return emptyList()
        val root = directory.canonicalFile.toPath()
        return runCatching {
            directory.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
                .filter { it.isFile && it.extension.equals("exe", true) }
                .map { it.relativeTo(directory).invariantSeparatorsPath }
                .filter { File(directory, it).canonicalFile.toPath().startsWith(root) }
                .sorted().toList()
        }.getOrDefault(emptyList())
    }

    fun launchArguments(game: EpicGame): String =
        "-epicapp=${game.appName} -epicenv=Prod -EpicPortal -epicsandboxid=${game.namespace}"

    fun uninstall(context: Context, appName: String) {
        check(!EpicSession.downloading && !EpicSession.state.value.verifying) {
            "Pause the Epic download or verification before uninstalling"
        }
        val shortcuts = ContainerManager(context).loadShortcuts().filter { it.getExtra("epicAppName") == appName }
        val locked = mutableListOf<Int>()
        try {
            for (container in shortcuts.map { it.container }.distinctBy { it.id }) {
                check(ContainerSessionGate.edit(container.id)) { "Exit the container before uninstalling" }
                locked.add(container.id)
            }
            val dir = directory(context, appName)
            val root = EpicSettings.root(context).canonicalFile.toPath()
            val dirPath = dir.canonicalFile.toPath()
            check(dirPath.startsWith(root) && dirPath != root) { "Invalid Epic installation directory" }
            if (dir.exists()) {
                Files.walk(dirPath).use { paths ->
                    paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                }
            }
            recordFile(context, appName).delete()
            for (container in shortcuts.map { it.container }.distinctBy { it.id }) {
                val link = File(container.rootDir, ".wine/drive_c/EpicGames/${safeName(appName)}")
                runCatching { if (Files.isSymbolicLink(link.toPath())) Files.deleteIfExists(link.toPath()) }
            }
            shortcuts.forEach { shortcut ->
                runCatching { shortcut.file.delete() }
            }
            changed()
        } finally {
            locked.forEach { ContainerSessionGate.edited(it) }
        }
    }

    fun launchShortcut(context: Context, shortcut: Shortcut) {
        shortcut.putExtra("lastRunAt", System.currentTimeMillis().toString())
        shortcut.saveData()
        val intent = android.content.Intent(context, com.winlator.cmod.XServerDisplayActivity::class.java).apply {
            putExtra("container_id", shortcut.container.id)
            putExtra("shortcut_path", shortcut.file.path)
            putExtra("shortcut_name", shortcut.name)
            putExtra("disableXinput", shortcut.getExtra("disableXinput", "0"))
            putExtra("native_rendering", shortcut.rendererNative)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun writeDesktopShortcut(
        context: Context,
        container: Container,
        game: EpicGame,
        dir: File,
        executable: String
    ): File {
        check(EpicSettings.enabled(context)) { "Epic integration is disabled" }
        val exeFile = File(dir, executable).canonicalFile
        require(exeFile.isFile) { "Epic executable not found: $executable" }
        require(exeFile.toPath().startsWith(dir.canonicalFile.toPath())) { "Invalid Epic executable path" }
        val link = File(container.rootDir, ".wine/drive_c/EpicGames/${safeName(game.appName)}")
        link.parentFile?.mkdirs()
        if (!Files.exists(link.toPath())) {
            if (Files.isSymbolicLink(link.toPath())) link.delete()
            Files.createSymbolicLink(link.toPath(), dir.canonicalFile.toPath())
        }
        check(link.toPath().toRealPath() == dir.canonicalFile.toPath()) {
            "A different installation already occupies ${link.path}"
        }
        container.desktopDir.mkdirs()
        val existing = container.desktopDir.listFiles().orEmpty().firstOrNull { candidate ->
            candidate.extension == "desktop" && runCatching {
                candidate.useLines { lines -> lines.any { it.trim() == "epicAppName=${game.appName}" } }
            }.getOrDefault(false)
        }
        val isNew = existing == null
        val file = existing ?: File(container.desktopDir, "Epic-${safeName(game.appName)}.desktop")
        val target = "C:\\EpicGames\\${safeName(game.appName)}\\${executable.replace('/', '\\')}"
        val exec = "Exec=wine ${com.winlator.cmod.steam.SteamCatalog.desktopExecPath(target)}"
        if (file.isFile) {
            val lines = file.readLines().toMutableList()
            var replaced = false
            for (index in lines.indices) {
                if (lines[index].startsWith("Exec=")) {
                    lines[index] = exec
                    replaced = true
                }
            }
            if (!replaced) lines.add(1, exec)
            file.writeText(lines.joinToString("\n") + "\n")
        } else {
            val title = game.title.replace('\n', ' ').replace('\r', ' ')
            file.writeText("[Desktop Entry]\nName=$title\n$exec\nType=Application\n\n[Extra Data]\n")
        }
        val shortcut = Shortcut(container, file).apply {
            putExtra("epicAppName", game.appName)
            putExtra("epicNamespace", game.namespace)
            putExtra("epicCatalogItemId", game.catalogItemId)
            putExtra("ludashiStore", "epic")
            putExtra("storeDisplayName", "Epic Games")
            if (getExtra("execArgs").isBlank()) putExtra("execArgs", launchArguments(game))
            saveData()
        }
        if (isNew) {
            runCatching {
                com.winlator.cmod.core.PrismGameCompatEngine.applyAutoDetectionToNewShortcut(shortcut, exeFile)
            }
        }
        changed()
        return file
    }
}

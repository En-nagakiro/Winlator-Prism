package com.winlator.cmod.ui.library

import android.content.Context
import android.os.Environment
import com.winlator.cmod.container.Shortcut
import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// What the game page shows as stat chips. Playtime and play count are written by
// XServerDisplayActivity into the "playtime_stats" preferences (keyed by the shortcut name); the
// last launch is the shortcut's own lastRunAt; the size is measured off the game's folder.
data class GameStats(
    val playtimeMillis: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedMillis: Long = 0L,
    val sizeText: String? = null
) {
    val hasAny: Boolean
        get() = playtimeMillis > 0L || playCount > 0 || lastPlayedMillis > 0L || sizeText != null
}

/** A measured folder size as stored; fresh = no need to measure again. */
class CachedSize(val text: String?, val fresh: Boolean)

object GameStatsLoader {
    // Names of the folders an exe usually sits in below the real game folder
    // (Game/Binaries/Win64/Game.exe): the size is taken from above them.
    private val BINARY_DIRS = setOf("win64", "win32", "x64", "x86", "bin", "bin32", "bin64", "binaries", "shipping", "retail")

    // Folders that are unambiguously shared roots/hubs regardless of nesting depth.
    private val ALWAYS_BROAD_DIR_NAMES = setOf(
        "program files", "program files (x86)", "programdata", "steamapps", "common",
        "gog games", "epic games", "ludashi games", "games", "pcgames", "pc_games", "pc games",
        "galgame", "roms", "winlator",
        "download", "downloads", "documents", "desktop",
        "baidunetdisk", "quarkdownload", "quarkclouddrive", "ucdownloads", "ucbrowser",
        "qqbrowser", "thunderdownload", "123pan", "123yunpan", "123云盘",
        "tencent", "weixin", "wechat", "telegram", "mt2",
        "游戏", "单机游戏", "pc游戏", "电脑游戏", "下载", "网盘", "百度网盘",
        "夸克", "夸克网盘", "迅雷下载", "压缩包", "解压", "新建文件夹", "桌面", "文档"
    )

    // Ambiguous short names that are shared hubs only when directly under a storage/drive root (depth <= 1).
    private val DIRECT_CHILD_SHARED_DIR_NAMES = setOf(
        "game", "pc", "gal", "rom", "iso", "isos", "apps", "apk", "apks", "steam",
        "android", "dcim", "pictures", "movies", "music", "quark",
        "backup", "backups", "temp", "tmp", "compressed", "extracted", "unzip",
        "archives", "archive", "电脑", "备份"
    )

    private val ANDROID_STORAGE_ROOT_MARKERS = setOf(
        "android", "dcim", "pictures", "movies", "music", "download", "downloads",
        "documents", "notifications", "alarms", "ringtones", "miui", "tencent"
    )

    private val INTERNAL_GAME_SUBDIRS = setOf(
        "bin", "bin32", "bin64", "binaries", "engine", "data", "content", "assets",
        "resources", "mods", "mod", "dlc", "saves", "save", "support", "tools",
        "redist", "_commonredist", "commonredist", "directx", "vcredist", "dotnet",
        "prerequisites", "mono", "monobleedingedge", "il2cpp", "win64", "win32",
        "x64", "x86", "launcher", "updater", "crashreport", "crashhandler",
        "patch", "plugins", "locales", "shaders", "sound", "audio", "video",
        "movies", "music", "ost", "soundtrack", "artbook", "extras", "bonus",
        "config", "logs", "cache", "temp", "retail", "shipping"
    )

    private val UTILITY_EXE_PREFIXES = listOf(
        "unins", "setup", "vcredist", "dxsetup", "crash", "report",
        "updater", "helper", "redist", "install", "ue4prereq", "ueprereq", "unitycrashhandler"
    )

    private val ARCHIVE_PACKAGE_EXTS = setOf("7z", "rar", "iso", "apk", "xapk", "wcp", "tzst", "tar", "tgz", "zip")
    private val NON_GAME_PACKAGE_EXTS = setOf("7z", "rar", "iso", "apk", "xapk", "wcp", "tzst")

    private const val LARGE_ARCHIVE_BYTES = 100L * 1024L * 1024L
    private const val HUGE_NON_GAME_ARCHIVE_BYTES = 512L * 1024L * 1024L
    private const val MAX_SUBDIRS_TO_INSPECT = 40
    private const val MAX_ENTRIES = 250_000
    private const val MAX_SCAN_MS = 4_000L
    // A game folder rarely changes size: a stored size is reused for a day, or until the folder's
    // own entries change (its modification time moves), e.g. after an update was copied in.
    private const val STALE_MS = 24 * 60 * 60 * 1000L
    private const val PREFS = "game_size_cache"
    private const val CACHE_KEY_PREFIX = "v2:"

    // Cheap part (a few preference reads and one small file): safe to call off the main thread.
    fun load(context: Context, shortcut: Shortcut): GameStats {
        val prefs = context.getSharedPreferences("playtime_stats", Context.MODE_PRIVATE)
        val playtime = prefs.getLong(shortcut.name + "_playtime", 0L)
        val plays = prefs.getInt(shortcut.name + "_play_count", 0)
        // Read the file again: the Shortcut the screen holds was loaded before the last launch.
        val lastRun = runCatching {
            Shortcut(shortcut.container, shortcut.file).getExtra("lastRunAt", "0").toLongOrNull() ?: 0L
        }.getOrDefault(0L)
        return GameStats(playtime, plays, lastRun, null)
    }

    // The stored size of the game folder, without touching the folder's contents. Null when it was
    // never measured (or the folder can't be told apart from a broader place). Off the main thread.
    fun cachedSize(context: Context, shortcut: Shortcut): CachedSize? {
        val dir = gameFolder(shortcut) ?: return null
        if (isBroadFolder(shortcut, dir)) return CachedSize(null, true)
        val cacheKey = cacheKeyFor(dir)
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(cacheKey, null) ?: return null
        val parts = raw.split(';')
        if (parts.size < 3) return null
        val bytes = parts[0].toLongOrNull() ?: return null
        val truncated = parts[1] == "1"
        val measuredAt = parts[2].toLongOrNull() ?: return null
        val now = System.currentTimeMillis()
        val fresh = now - measuredAt < STALE_MS && dir.lastModified() <= measuredAt
        return CachedSize(textOf(bytes, truncated), fresh)
    }

    // Measures the game folder and stores the result: call it off the main thread. Null when the
    // folder can't be told apart from a place that holds more than the game (Downloads, a drive root, ...).
    fun sizeText(context: Context, shortcut: Shortcut): String? {
        val dir = gameFolder(shortcut) ?: return null
        if (isBroadFolder(shortcut, dir)) return null
        val measuredAt = System.currentTimeMillis()
        val (bytes, truncated) = folderSize(dir)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(cacheKeyFor(dir), "$bytes;${if (truncated) "1" else "0"};$measuredAt")
            .apply()
        return textOf(bytes, truncated)
    }

    private fun cacheKeyFor(dir: File): String = CACHE_KEY_PREFIX + canonicalPathOf(dir)

    private fun canonicalPathOf(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.path)

    private fun textOf(bytes: Long, truncated: Boolean): String? =
        if (bytes > 0L) formatBinarySize(bytes) + if (truncated) "+" else "" else null

    private fun resolveExeFile(shortcut: Shortcut): File? =
        resolveExePath(shortcut.path, shortcut.container)

    private fun resolveExePath(rawPath: String?, container: com.winlator.cmod.container.Container?): File? {
        val path = rawPath?.replace('\\', '/')?.trim()?.trim('"') ?: return null
        if (path.startsWith("/")) return File(path).takeIf { it.isFile }
        if (path.length < 3 || path[1] != ':' || path[2] != '/') return null
        val drive = path.substring(0, 1).lowercase(Locale.ROOT)
        val relative = path.substring(3)
        container?.let { c ->
            for (entry in c.drivesIterator()) {
                if (entry != null && entry.size >= 2 && entry[0]?.replace(":", "")?.trim()?.equals(drive, true) == true) {
                    File(entry[1], relative).takeIf { it.isFile }?.let { return it }
                }
            }
            if (drive == "c") File(c.rootDir, ".wine/drive_c/$relative").takeIf { it.isFile }?.let { return it }
        }
        val roots = when (drive) {
            "d" -> listOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), Environment.getExternalStorageDirectory())
            "z" -> listOf(File("/"))
            else -> emptyList()
        }
        return roots.map { File(it, relative) }.firstOrNull { it.isFile }
    }

    internal fun resolveGameDirectory(exe: File): File? {
        var dir = exe.parentFile ?: return null
        var up = 0
        while (up < 4 && dir.name.lowercase(Locale.ROOT) in BINARY_DIRS) {
            dir = dir.parentFile ?: break
            up++
        }
        return dir
    }

    private fun gameFolder(shortcut: Shortcut): File? {
        val exe = resolveExeFile(shortcut) ?: return null
        return resolveGameDirectory(exe)
    }

    private fun readExecPathFromDesktopFile(desktop: File): String? = runCatching {
        var inDesktopEntry = false
        desktop.bufferedReader().useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                if (line.startsWith("[")) {
                    inDesktopEntry = line == "[Desktop Entry]"
                } else if (inDesktopEntry && line.startsWith("Exec=")) {
                    val execArgs = line.substring("Exec=".length)
                    return@runCatching if (execArgs.contains("wine ")) {
                        com.winlator.cmod.core.StringUtils.unescape(
                            execArgs.substring(execArgs.lastIndexOf("wine ") + 4)
                        )
                    } else {
                        execArgs
                    }
                }
            }
        }
        null
    }.getOrNull()

    private fun collectSiblingExeFiles(shortcut: Shortcut): List<File> {
        val container = shortcut.container ?: return emptyList()
        val desktopDir = container.desktopDir ?: return emptyList()
        val selfPath = shortcut.file?.let(::canonicalPathOf)
        val files = desktopDir.listFiles { f -> f.isFile && f.name.endsWith(".desktop") } ?: return emptyList()
        val result = ArrayList<File>()
        for (desktop in files) {
            if (selfPath != null && canonicalPathOf(desktop) == selfPath) continue
            val execPath = readExecPathFromDesktopFile(desktop) ?: continue
            resolveExePath(execPath, container)?.let(result::add)
        }
        return result
    }

    private fun isBroadFolder(shortcut: Shortcut, dir: File): Boolean {
        val explicitBroad = ArrayList<File>()
        val storageRoots = ArrayList<File>()

        val extDir = Environment.getExternalStorageDirectory()
        val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val docDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        explicitBroad.add(extDir)
        explicitBroad.add(dlDir)
        explicitBroad.add(docDir)
        explicitBroad.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM))
        explicitBroad.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES))
        explicitBroad.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES))
        explicitBroad.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC))
        explicitBroad.add(Environment.getRootDirectory())
        storageRoots.add(extDir)
        storageRoots.add(dlDir)
        storageRoots.add(docDir)

        shortcut.container?.let { container ->
            container.rootDir?.let { root ->
                val wineDir = File(root, ".wine")
                val driveC = File(wineDir, "drive_c")
                explicitBroad.add(root)
                explicitBroad.add(wineDir)
                explicitBroad.add(File(wineDir, "dosdevices"))
                explicitBroad.add(driveC)
                explicitBroad.add(File(driveC, "Program Files"))
                explicitBroad.add(File(driveC, "Program Files (x86)"))
                explicitBroad.add(File(driveC, "ProgramData"))
                explicitBroad.add(File(driveC, "windows"))
                explicitBroad.add(File(driveC, "Games"))
                explicitBroad.add(File(driveC, "GOG Games"))
                explicitBroad.add(File(driveC, "Ludashi Games"))
                val usersDir = File(driveC, "users")
                explicitBroad.add(usersDir)
                usersDir.listFiles()?.filter { it.isDirectory }?.forEach { user ->
                    explicitBroad.add(user)
                    explicitBroad.add(File(user, "Desktop"))
                    explicitBroad.add(File(user, "Downloads"))
                    explicitBroad.add(File(user, "Documents"))
                    explicitBroad.add(File(user, "AppData"))
                    explicitBroad.add(File(user, "AppData/Local"))
                    explicitBroad.add(File(user, "AppData/Roaming"))
                }
                storageRoots.add(driveC)
            }
            for (entry in container.drivesIterator()) {
                if (entry != null && entry.size >= 2 && entry[1] != null) {
                    val driveDir = File(entry[1])
                    explicitBroad.add(driveDir)
                    storageRoots.add(driveDir)
                }
            }
        }
        return isBroadOrSharedDirectory(
            dir = dir,
            explicitBroadDirs = explicitBroad,
            storageRoots = storageRoots,
            siblingExeFiles = collectSiblingExeFiles(shortcut)
        )
    }

    internal fun isBroadOrSharedDirectory(
        dir: File,
        explicitBroadDirs: Collection<File>,
        storageRoots: Collection<File>,
        siblingExeFiles: Collection<File> = emptyList()
    ): Boolean {
        val canonicalDir = runCatching { dir.canonicalFile }.getOrDefault(dir)
        val targetPath = canonicalDir.path
        val normalizedTarget = targetPath.replace('\\', '/').trimEnd('/')
        if (normalizedTarget.isEmpty() || canonicalDir.parentFile == null) return true

        // System / Android volume container roots (including external SD / USB OTG roots)
        if (normalizedTarget in setOf("/storage", "/storage/emulated", "/mnt", "/mnt/media_rw", "/sdcard", "/data", "/system", "/vendor")) {
            return true
        }
        val parentNorm = canonicalDir.parentFile?.path?.replace('\\', '/')?.trimEnd('/').orEmpty()
        if (parentNorm in setOf("/storage", "/storage/emulated", "/mnt/media_rw")) {
            return true
        }

        if (explicitBroadDirs.any { canonicalPathOf(it) == targetPath }) return true

        val dirNameLower = canonicalDir.name.trim().lowercase(Locale.ROOT)
        if (dirNameLower in ALWAYS_BROAD_DIR_NAMES) return true

        if (dirNameLower in DIRECT_CHILD_SHARED_DIR_NAMES) {
            val depthFromRoot = minDepthUnderRoots(canonicalDir, storageRoots)
            if (depthFromRoot in 0..1 || isDirectChildOfRemovableVolume(normalizedTarget)) {
                return true
            }
        }

        // If another shortcut's exe lives in a dedicated subfolder under this dir, this dir holds multiple games.
        val prefix = targetPath.trimEnd(File.separatorChar) + File.separatorChar
        for (otherExe in siblingExeFiles) {
            val otherCanonical = runCatching { otherExe.canonicalFile }.getOrDefault(otherExe)
            val otherParent = otherCanonical.parentFile ?: continue
            if (otherParent.path == targetPath) continue
            if (otherCanonical.path.startsWith(prefix)) {
                val rel = otherCanonical.path.substring(prefix.length)
                val firstSegment = rel.substringBefore(File.separatorChar).lowercase(Locale.ROOT)
                if (firstSegment !in INTERNAL_GAME_SUBDIRS && !firstSegment.endsWith("_data")) {
                    return true
                }
            }
        }

        // Single-level content inspection (fast: direct children only, no recursive walk).
        val children = canonicalDir.listFiles() ?: return false
        var androidRootMarkers = 0
        var unityDataDirs = 0
        var siblingGameDirs = 0
        var largeArchives = 0
        var inspectedSubdirs = 0

        for (child in children) {
            val nameLower = child.name.lowercase(Locale.ROOT)
            if (child.isDirectory && !Files.isSymbolicLink(child.toPath())) {
                if (nameLower in ANDROID_STORAGE_ROOT_MARKERS) {
                    androidRootMarkers++
                    if (androidRootMarkers >= 2) return true
                }
                if (nameLower.endsWith("_data")) {
                    unityDataDirs++
                    if (unityDataDirs >= 2) return true
                }
                if (inspectedSubdirs < MAX_SUBDIRS_TO_INSPECT &&
                    !nameLower.startsWith(".") &&
                    nameLower !in INTERNAL_GAME_SUBDIRS &&
                    !nameLower.endsWith("_data")
                ) {
                    inspectedSubdirs++
                    if (directoryContainsPrimaryGameExe(child)) {
                        siblingGameDirs++
                        if (siblingGameDirs >= 2) return true
                    }
                }
            } else if (child.isFile && !Files.isSymbolicLink(child.toPath())) {
                val ext = child.extension.lowercase(Locale.ROOT)
                if (ext in ARCHIVE_PACKAGE_EXTS) {
                    val len = child.length()
                    if (ext in NON_GAME_PACKAGE_EXTS && len >= HUGE_NON_GAME_ARCHIVE_BYTES) {
                        return true
                    }
                    if (len >= LARGE_ARCHIVE_BYTES) {
                        largeArchives++
                        if (largeArchives >= 2) return true
                    }
                }
            }
        }
        return false
    }

    private fun minDepthUnderRoots(target: File, roots: Collection<File>): Int {
        val targetPath = target.path.replace('\\', '/').trimEnd('/')
        var best = Int.MAX_VALUE
        for (root in roots) {
            val rootPath = canonicalPathOf(root).replace('\\', '/').trimEnd('/')
            if (rootPath.isEmpty()) continue
            if (targetPath == rootPath) return 0
            if (targetPath.startsWith("$rootPath/")) {
                val rel = targetPath.substring(rootPath.length + 1)
                val depth = rel.count { it == '/' } + 1
                if (depth < best) best = depth
            }
        }
        return best
    }

    private fun isDirectChildOfRemovableVolume(normalizedTarget: String): Boolean {
        val parts = normalizedTarget.split('/').filter { it.isNotEmpty() }
        // /storage/<vol>/<dir>
        if (parts.size == 3 && parts[0] == "storage" && parts[1] != "emulated") return true
        // /mnt/media_rw/<vol>/<dir>
        if (parts.size == 4 && parts[0] == "mnt" && parts[1] == "media_rw") return true
        return false
    }

    private fun directoryContainsPrimaryGameExe(dir: File): Boolean {
        val entries = dir.listFiles() ?: return false
        for (entry in entries) {
            if (!entry.isFile) continue
            val nameLower = entry.name.lowercase(Locale.ROOT)
            if (!nameLower.endsWith(".exe")) continue
            if (UTILITY_EXE_PREFIXES.none { nameLower.startsWith(it) }) {
                return true
            }
        }
        return false
    }

    // One stat per entry (walkFileTree hands over the attributes), links are not followed, and
    // hardlinks sharing an inode/fileKey are counted once. Stops at MAX_ENTRIES or MAX_SCAN_MS ("+" shown).
    internal fun folderSize(root: File): Pair<Long, Boolean> {
        val canonicalRoot = runCatching { root.canonicalFile }.getOrDefault(root)
        val rootPath = canonicalRoot.toPath()
        var total = 0L
        var entries = 0
        var truncated = false
        val seenKeys = HashSet<Any>()
        val deadline = System.currentTimeMillis() + MAX_SCAN_MS
        fun tick(): FileVisitResult {
            if (++entries > MAX_ENTRIES || ((entries and 255) == 0 && System.currentTimeMillis() > deadline)) {
                truncated = true
                return FileVisitResult.TERMINATE
            }
            return FileVisitResult.CONTINUE
        }
        runCatching {
            Files.walkFileTree(rootPath, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (dir != rootPath && attrs.isSymbolicLink) return FileVisitResult.SKIP_SUBTREE
                    return tick()
                }
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isRegularFile && !attrs.isSymbolicLink) {
                        val key = attrs.fileKey()
                        if (key == null || seenKeys.add(key)) {
                            total += attrs.size()
                        }
                    }
                    return tick()
                }
                override fun visitFileFailed(file: Path, exc: java.io.IOException): FileVisitResult = FileVisitResult.CONTINUE
            })
        }
        return total to truncated
    }
}

internal fun formatBinarySize(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.size - 1) {
        value /= 1024.0
        unit++
    }
    return if (unit == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", value, units[unit])
}

internal fun formatPlaytime(playtimeMillis: Long): String {
    val totalMinutes = (playtimeMillis / 60000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
        hours > 0L -> "${hours}h"
        else -> "${minutes}m"
    }
}

internal fun formatLastPlayed(lastPlayedMillis: Long): String {
    val thisYear = Calendar.getInstance().get(Calendar.YEAR)
    val playedYear = Calendar.getInstance().apply { timeInMillis = lastPlayedMillis }.get(Calendar.YEAR)
    val pattern = if (playedYear == thisYear) "MMM d" else "MMM d, yyyy"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(lastPlayedMillis))
}

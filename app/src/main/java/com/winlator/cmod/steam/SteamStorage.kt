package com.winlator.cmod.steam

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Installation records stay private; content may live on any directly writable filesystem. */
object SteamStorage {
    fun root(context: Context): File = context.getSharedPreferences("steam-settings", 0).getString("download-root", null)
        ?.let(::File) ?: File(context.filesDir, "steam-library/common")
    fun normalizeManualFolderPath(rawPath: String, defaultBaseDir: File? = null): File? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return null
        val candidate = File(trimmed)
        val resolved = when {
            candidate.isAbsolute -> candidate
            defaultBaseDir != null -> File(defaultBaseDir, trimmed)
            else -> return null
        }
        return runCatching { resolved.canonicalFile }.getOrElse { resolved.absoluteFile }
    }

    fun suggestedExternalFolder(subfolderName: String = "WinlatorGames"): File {
        val downloads = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS
        )
        return File(downloads, subfolderName)
    }

    fun setRoot(context: Context, directory: File?) {
        check(!SteamSession.downloading && !SteamSession.gameActive) { "Pause downloads and close games first" }
        if (directory == null) { context.getSharedPreferences("steam-settings", 0).edit().remove("download-root").apply(); return }
        require(directory.isAbsolute) { "Choose an absolute filesystem path" }
        val baseDir = directory.canonicalFile
        val root = (if (baseDir.name == "LudashiSteam") baseDir else File(baseDir, "LudashiSteam")).apply {
            check(mkdirs() || isDirectory) { "Cannot create Steam library" }
        }
        val probe = File.createTempFile(".ludashi-write-", ".tmp", root)
        try { probe.writeText("Steam library") } finally { probe.delete() }
        context.getSharedPreferences("steam-settings", 0).edit().putString("download-root", root.path).apply()
    }
    private fun isWritableDirectory(dir: File): Boolean = runCatching {
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val probe = File.createTempFile(".ludashi-write-", ".tmp", dir)
        try {
            probe.writeText("ok")
            true
        } finally {
            probe.delete()
        }
    }.getOrDefault(false)

    private fun hasExistingContent(dir: File): Boolean =
        dir.isDirectory && dir.list()?.isNotEmpty() == true

    fun download(context: Context, id: Int, name: String): File {
        val prefs = context.getSharedPreferences("steam-settings", 0)
        val installed = File(context.filesDir, "steam-library/$id.json")
        if (installed.isFile) return directory(context, JSONObject(installed.readText()))
        val currentRoot = root(context).canonicalFile
        val legacy = File(context.filesDir, "steam-library/common/$name")

        val savedPendingRoot = prefs.getString("pending-root-$id", null)
            ?.let { runCatching { File(it).canonicalFile }.getOrNull() }
        val reusablePendingRoot = savedPendingRoot?.takeIf { pendingRoot ->
            val pendingTarget = runCatching { File(pendingRoot, name).canonicalFile }.getOrNull()
            if (pendingTarget == null || pendingTarget.parentFile != pendingRoot) {
                false
            } else if (pendingRoot == currentRoot) {
                isWritableDirectory(pendingTarget)
            } else {
                // Keep a paused download at its previous root only if it still has partial data and is writable;
                // otherwise discard the stale failed/empty path so switching download folders actually recovers.
                hasExistingContent(pendingTarget) && isWritableDirectory(pendingTarget)
            }
        }
        if (savedPendingRoot != null && reusablePendingRoot == null) {
            prefs.edit().remove("pending-root-$id").remove("pending-name-$id").apply()
        }

        val chosenRoot = reusablePendingRoot
            ?: (if (legacy.isDirectory) legacy.parentFile else currentRoot).canonicalFile
        val target = File(chosenRoot, name).canonicalFile
        require(target.parentFile == chosenRoot) { "Unsafe Steam download directory" }
        check(isWritableDirectory(target)) {
            "Cannot write to Steam download folder (${chosenRoot.path}). Check storage permission or switch to Default folder."
        }
        prefs.edit()
            .putString("pending-root-$id", chosenRoot.path)
            .putString("pending-name-$id", name)
            .commit()
        return target
    }
    fun record(info: JSONObject, dir: File, branch: String = "public", language: String = "english"): JSONObject =
        JSONObject(info.toString()).put("ludashiInstallPath", dir.canonicalPath)
            .put("ludashiInstallRoot", dir.canonicalFile.parent)
            .put("ludashiInstallBranch", branch).put("ludashiInstallLanguage", language)
    fun directory(context: Context, info: JSONObject): File = info.optString("ludashiInstallPath").takeIf { it.isNotBlank() }?.let(::File)?.canonicalFile
        ?: File(context.filesDir, "steam-library/common/${SteamCatalog.installName(info)}").canonicalFile
    fun installationRoot(context: Context, info: JSONObject): File = info.optString("ludashiInstallRoot").takeIf { it.isNotBlank() }?.let(::File)?.canonicalFile
        ?: File(context.filesDir, "steam-library/common").canonicalFile
    fun removePending(context: Context, id: Int, name: String) {
        check(id > 0 && name.isNotBlank()) { "Invalid paused Steam download" }
        val record = File(context.filesDir, "steam-library/$id.json")
        check(!record.isFile) { "Installed games cannot be deleted as a paused download" }
        val prefs = context.getSharedPreferences("steam-settings", 0)
        val stored = prefs.getString("pending-root-$id", null) ?: error("No paused download directory recorded")
        val root = File(stored).canonicalFile
        val targetDir = File(root, name).canonicalFile
        check(targetDir.parentFile == root && targetDir != root) { "Unsafe Steam download directory" }
        check(!java.nio.file.Files.isSymbolicLink(File(root, name).toPath())) { "Unsafe download symlink" }
        val installedRecords = File(context.filesDir, "steam-library").listFiles().orEmpty().filter {
            it.isFile && it.extension == "json" && it.nameWithoutExtension.toIntOrNull() != null
        }
        check(installedRecords.none { file ->
            runCatching { directory(context, JSONObject(file.readText())) == targetDir }.getOrDefault(false)
        }) { "Another installed Steam game uses this directory" }
        if (targetDir.exists()) {
            java.nio.file.Files.walk(targetDir.toPath()).use { stream ->
                stream.sorted(java.util.Comparator.reverseOrder()).forEach { java.nio.file.Files.delete(it) }
            }
        }
        prefs.edit().remove("pending-root-$id").remove("pending-name-$id").apply()
    }

}

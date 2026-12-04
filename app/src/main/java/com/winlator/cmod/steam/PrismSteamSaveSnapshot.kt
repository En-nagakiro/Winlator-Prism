package com.winlator.cmod.steam

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Container
import com.winlator.cmod.xenvironment.ImageFs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Rolling pre-sync local save snapshot manager for Steam Cloud pulls.
 *
 * Before any cloud-save download overwrites existing local save files for an [appId],
 * copies the existing local files into:
 *   `<filesDir>/prism_cloud_snapshots/<appId>/<timestamp-seq>/`
 * keeping the most recent [MAX_SNAPSHOTS_PER_GAME] snapshots per game and pruning older ones.
 */
object PrismSteamSaveSnapshot {
    private const val TAG = "PrismSteamSaveSnapshot"
    const val SNAPSHOT_ROOT_DIR = "prism_cloud_snapshots"
    const val MAX_SNAPSHOTS_PER_GAME = 5
    private const val MANIFEST_NAME = "manifest.json"
    private const val FILES_SUBDIR = "files"
    private const val MAX_FILE_BYTES = 64L * 1024L * 1024L
    private const val MAX_DISCOVERED_FILES = 1000

    private val sequence = AtomicInteger(0)

    data class SaveTarget(
        val file: File,
        val logicalName: String = file.name,
    )

    data class SnapshotEntry(
        val logicalName: String,
        val originalPath: String,
        val backupFile: String,
        val size: Long,
        val lastModified: Long,
    )

    data class SnapshotInfo(
        val appId: Int,
        val id: String,
        val directory: File,
        val createdAt: Long,
        val reason: String,
        val entries: List<SnapshotEntry>,
    ) {
        val fileCount: Int get() = entries.size
        val totalBytes: Long get() = entries.sumOf { it.size }
    }

    data class RestoreResult(
        val snapshotId: String,
        val restoredFiles: Int,
        val restoredPaths: List<String>,
    )

    fun appSnapshotRoot(filesDir: File, appId: Int): File {
        require(appId > 0) { "Invalid Steam appId: $appId" }
        return File(File(filesDir, SNAPSHOT_ROOT_DIR), appId.toString())
    }

    fun createSnapshot(
        context: Context,
        appId: Int,
        targets: List<SaveTarget>,
        reason: String = "cloud_pull",
        maxSnapshots: Int = MAX_SNAPSHOTS_PER_GAME,
        nowMs: Long = System.currentTimeMillis(),
    ): SnapshotInfo? = createSnapshot(context.filesDir, appId, targets, reason, maxSnapshots, nowMs)

    fun createSnapshotFromFiles(
        filesDir: File,
        appId: Int,
        files: List<File>,
        reason: String = "cloud_pull",
        maxSnapshots: Int = MAX_SNAPSHOTS_PER_GAME,
        nowMs: Long = System.currentTimeMillis(),
    ): SnapshotInfo? = createSnapshot(
        filesDir = filesDir,
        appId = appId,
        targets = files.map { SaveTarget(it, it.name) },
        reason = reason,
        maxSnapshots = maxSnapshots,
        nowMs = nowMs,
    )

    @Synchronized
    fun createSnapshot(
        filesDir: File,
        appId: Int,
        targets: List<SaveTarget>,
        reason: String = "cloud_pull",
        maxSnapshots: Int = MAX_SNAPSHOTS_PER_GAME,
        nowMs: Long = System.currentTimeMillis(),
    ): SnapshotInfo? {
        require(appId > 0) { "Invalid Steam appId: $appId" }
        require(maxSnapshots >= 1) { "maxSnapshots must be >= 1" }

        val seenPaths = LinkedHashSet<String>()
        val existingTargets = ArrayList<Pair<File, String>>()
        for (target in targets) {
            val file = target.file
            if (!file.isFile) continue
            if (Files.isSymbolicLink(file.toPath())) continue
            if (file.length() > MAX_FILE_BYTES) continue
            val canonical = runCatching { file.canonicalFile }.getOrNull() ?: continue
            if (seenPaths.add(canonical.path)) {
                existingTargets.add(canonical to target.logicalName.ifBlank { canonical.name })
            }
        }
        if (existingTargets.isEmpty()) return null

        val root = appSnapshotRoot(filesDir, appId)
        check(root.mkdirs() || root.isDirectory) { "Cannot create snapshot directory: ${root.path}" }

        val snapshotId = nextSnapshotId(root, nowMs)
        val snapshotDir = File(root, snapshotId)
        val filesDirOut = File(snapshotDir, FILES_SUBDIR)
        check(filesDirOut.mkdirs() || filesDirOut.isDirectory) {
            "Cannot create snapshot files directory: ${filesDirOut.path}"
        }

        val entries = ArrayList<SnapshotEntry>(existingTargets.size)
        val entriesJson = JSONArray()
        try {
            existingTargets.forEachIndexed { index, (sourceFile, logicalName) ->
                val relBackup = "$FILES_SUBDIR/$index.bak"
                val destFile = File(snapshotDir, relBackup)
                sourceFile.copyTo(destFile, overwrite = true)
                val size = destFile.length()
                val modified = sourceFile.lastModified()
                entries.add(
                    SnapshotEntry(
                        logicalName = logicalName,
                        originalPath = sourceFile.path,
                        backupFile = relBackup,
                        size = size,
                        lastModified = modified,
                    )
                )
                entriesJson.put(
                    JSONObject()
                        .put("index", index)
                        .put("logicalName", logicalName)
                        .put("originalPath", sourceFile.path)
                        .put("backupFile", relBackup)
                        .put("size", size)
                        .put("lastModified", modified)
                )
            }

            val manifestJson = JSONObject()
                .put("version", 1)
                .put("appId", appId)
                .put("id", snapshotId)
                .put("createdAt", nowMs)
                .put("reason", reason)
                .put("entries", entriesJson)

            val manifestFile = File(snapshotDir, MANIFEST_NAME)
            val tmpManifest = File(snapshotDir, "$MANIFEST_NAME.tmp")
            tmpManifest.writeText(manifestJson.toString())
            Files.move(tmpManifest.toPath(), manifestFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (error: Throwable) {
            deleteRecursively(snapshotDir)
            throw error
        }

        pruneOldSnapshots(filesDir, appId, maxSnapshots)
        return SnapshotInfo(
            appId = appId,
            id = snapshotId,
            directory = snapshotDir,
            createdAt = nowMs,
            reason = reason,
            entries = entries,
        )
    }

    fun listSnapshots(context: Context, appId: Int): List<SnapshotInfo> =
        listSnapshots(context.filesDir, appId)

    @Synchronized
    fun listSnapshots(filesDir: File, appId: Int): List<SnapshotInfo> {
        if (appId <= 0) return emptyList()
        val root = appSnapshotRoot(filesDir, appId)
        val dirs = root.listFiles()?.filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }
            ?: return emptyList()
        return dirs.mapNotNull { dir -> readSnapshot(dir, appId) }
            .sortedWith(compareByDescending<SnapshotInfo> { it.createdAt }.thenByDescending { it.id })
    }

    @Synchronized
    fun pruneOldSnapshots(
        filesDir: File,
        appId: Int,
        maxSnapshots: Int = MAX_SNAPSHOTS_PER_GAME,
    ): Int {
        require(maxSnapshots >= 1) { "maxSnapshots must be >= 1" }
        val all = listSnapshots(filesDir, appId)
        if (all.size <= maxSnapshots) return 0
        var removed = 0
        for (stale in all.drop(maxSnapshots)) {
            if (deleteRecursively(stale.directory)) removed++
        }
        return removed
    }

    fun restoreLatestSnapshot(
        filesDir: File,
        appId: Int,
        allowedRoot: File? = null,
    ): RestoreResult? {
        val latest = listSnapshots(filesDir, appId).firstOrNull() ?: return null
        return restoreSnapshot(latest, allowedRoot)
    }

    fun restoreSnapshot(
        filesDir: File,
        appId: Int,
        snapshotId: String,
        allowedRoot: File? = null,
    ): RestoreResult {
        val snapshot = listSnapshots(filesDir, appId).firstOrNull { it.id == snapshotId }
            ?: throw IllegalArgumentException("Snapshot not found: $snapshotId")
        return restoreSnapshot(snapshot, allowedRoot)
    }

    @Synchronized
    fun restoreSnapshot(snapshot: SnapshotInfo, allowedRoot: File? = null): RestoreResult {
        val snapshotRoot = snapshot.directory.canonicalFile
        val rootBoundary = allowedRoot?.canonicalFile
        val resolvedPairs = ArrayList<Pair<File, SnapshotEntry>>(snapshot.entries.size)

        // Pre-validate every backup and target path before modifying a single local file.
        for (entry in snapshot.entries) {
            val backup = File(snapshotRoot, entry.backupFile).canonicalFile
            require(backup.toPath().startsWith(snapshotRoot.toPath()) && backup.isFile) {
                "Corrupt snapshot backup file: ${entry.backupFile}"
            }
            val target = File(entry.originalPath).canonicalFile
            if (rootBoundary != null) {
                require(target.toPath().startsWith(rootBoundary.toPath())) {
                    "Snapshot restore path escapes allowed root: ${target.path}"
                }
            }
            resolvedPairs.add(backup to entry)
        }

        val restoredPaths = ArrayList<String>(resolvedPairs.size)
        for ((backup, entry) in resolvedPairs) {
            val target = File(entry.originalPath).canonicalFile
            target.parentFile?.let { parent ->
                check(parent.mkdirs() || parent.isDirectory) {
                    "Cannot create restore directory: ${parent.path}"
                }
            }
            val tmp = File(target.parentFile, "${target.name}.prism-restore-tmp")
            try {
                backup.copyTo(tmp, overwrite = true)
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                tmp.delete()
            }
            if (entry.lastModified > 0L) {
                target.setLastModified(entry.lastModified)
            }
            restoredPaths.add(target.path)
        }
        return RestoreResult(
            snapshotId = snapshot.id,
            restoredFiles = restoredPaths.size,
            restoredPaths = restoredPaths,
        )
    }

    /**
     * Best-effort discovery of existing local save files for [appId] in [container], used before
     * Wine Steam Client AutoCloud pulls or conflict resolutions overwrite local progress.
     */
    fun discoverLocalSaveTargets(
        context: Context,
        appId: Int,
        container: Container,
        steamId64: Long,
    ): List<SaveTarget> {
        val collected = ArrayList<SaveTarget>()
        val seen = HashSet<String>()

        fun addFile(file: File, logicalName: String) {
            if (collected.size >= MAX_DISCOVERED_FILES) return
            if (!file.isFile || Files.isSymbolicLink(file.toPath())) return
            if (file.name.equals("steam_autocloud.vdf", ignoreCase = true) ||
                file.name.endsWith(".ludashi-cloud-tmp") ||
                file.name.endsWith(".prism-restore-tmp")
            ) return
            if (file.length() > MAX_FILE_BYTES) return
            val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return
            if (seen.add(canonical.path)) {
                collected.add(SaveTarget(canonical, logicalName))
            }
        }

        fun scanDirectory(baseDir: File, prefix: String, recursive: Boolean, rule: SteamNativeCloud.CompiledUfsRule?) {
            if (!baseDir.isDirectory || Files.isSymbolicLink(baseDir.toPath())) return
            val candidates = if (recursive) {
                baseDir.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }.asSequence()
            } else {
                baseDir.listFiles().orEmpty().asSequence()
            }
            val dirIndexCache = HashMap<File, Map<String, List<File>>>()
            var visited = 0
            for (file in candidates) {
                if (++visited > 4000 || collected.size >= MAX_DISCOVERED_FILES) break
                if (!file.isFile) continue
                if (rule != null && !rule.primaryRegex.matches(file.name)) continue
                val rel = runCatching { file.relativeTo(baseDir).invariantSeparatorsPath }.getOrDefault(file.name)
                addFile(file, if (prefix.isBlank()) rel else "$prefix/$rel")
                if (rule != null && rule.siblingExtensions.isNotEmpty() && collected.size < MAX_DISCOVERED_FILES) {
                    for (sibling in SteamNativeCloud.resolveUfsSiblingFiles(file, rule.siblingExtensions, dirIndexCache)) {
                        if (collected.size >= MAX_DISCOVERED_FILES) break
                        val sibRel = runCatching { sibling.relativeTo(baseDir).invariantSeparatorsPath }
                            .getOrDefault(sibling.name)
                        addFile(sibling, if (prefix.isBlank()) sibRel else "$prefix/$sibRel")
                    }
                }
            }
        }

        val effectiveSteamId = steamId64.takeIf { it > 0L }
            ?: PrismSteamOffline.readCachedUserMetadata(context, appId).steamId64
        val roots = runCatching {
            SteamNativeCloud.roots(context, appId, container, effectiveSteamId)
        }.getOrNull()

        // 1. Primary Steam userdata/<account32>/<appId>/remote
        roots?.get("steamuserdata")?.let { remoteDir ->
            scanDirectory(remoteDir, "remote", recursive = true, rule = null)
        }

        // 2. Goldberg / GSE offline save folder in the same container (if user played offline)
        val gseRemote = File(
            container.rootDir,
            ".wine/drive_c/users/${ImageFs.USER}/AppData/Roaming/GSE Saves/$appId/remote",
        )
        scanDirectory(gseRemote, "gse-remote", recursive = true, rule = null)

        // 3. Explicit Windows UFS savefile patterns from steam-library/<appId>.json
        val info = PrismSteamOffline.readInstalledInfo(context, appId)
        val patterns = info?.optJSONObject("ufs")?.optJSONObject("savefiles")
        if (roots != null && patterns != null) {
            for (key in patterns.keys()) {
                val pattern = patterns.optJSONObject(key) ?: continue
                val rootKey = pattern.optString("root").trim('%').lowercase(Locale.ROOT)
                if (rootKey !in roots) continue
                val rawPath = pattern.optString("path").trim('/', '\\')
                val token = (if (rootKey == "steamuserdata") "" else "%${pattern.optString("root").trim('%')}%/") +
                    if (rawPath.isBlank()) "" else "$rawPath/"
                val folder = runCatching {
                    SteamNativeCloud.resolve(token + ".prism-probe", roots, effectiveSteamId).parentFile
                }.getOrNull() ?: continue
                val rule = runCatching { SteamNativeCloud.compileUfsRule(pattern) }.getOrNull() ?: continue
                val recursive = pattern.optString("recursive", "1") != "0"
                scanDirectory(folder, token.trimEnd('/'), recursive, rule)
            }
        }

        return collected
    }

    fun captureContainerSaves(
        context: Context,
        appId: Int,
        container: Container,
        steamId64: Long,
        reason: String,
    ): SnapshotInfo? = runCatching {
        val targets = discoverLocalSaveTargets(context, appId, container, steamId64)
        createSnapshot(context.filesDir, appId, targets, reason = reason)
    }.onFailure {
        Log.w(TAG, "Pre-sync local save snapshot failed for app=$appId ($reason)", it)
    }.getOrNull()

    private fun nextSnapshotId(root: File, nowMs: Long): String {
        val safeTs = nowMs.coerceAtLeast(0L)
        repeat(1000) {
            val seq = sequence.getAndIncrement() and 0x1FFF
            val candidate = String.format(Locale.US, "%013d-%04d", safeTs, seq)
            if (!File(root, candidate).exists()) return candidate
        }
        return "${safeTs}-${System.nanoTime()}"
    }

    private fun readSnapshot(dir: File, expectedAppId: Int): SnapshotInfo? {
        val manifestFile = File(dir, MANIFEST_NAME)
        if (!manifestFile.isFile) return null
        return runCatching {
            val json = JSONObject(manifestFile.readText())
            if (json.optInt("appId", -1) != expectedAppId) return null
            val id = json.optString("id").ifBlank { dir.name }
            val createdAt = json.optLong("createdAt", dir.lastModified())
            val reason = json.optString("reason", "cloud_pull")
            val array = json.optJSONArray("entries") ?: JSONArray()
            val entries = ArrayList<SnapshotEntry>(array.length())
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val originalPath = item.optString("originalPath")
                val backupFile = item.optString("backupFile")
                if (originalPath.isBlank() || backupFile.isBlank()) continue
                entries.add(
                    SnapshotEntry(
                        logicalName = item.optString("logicalName").ifBlank { File(originalPath).name },
                        originalPath = originalPath,
                        backupFile = backupFile,
                        size = item.optLong("size", 0L),
                        lastModified = item.optLong("lastModified", 0L),
                    )
                )
            }
            SnapshotInfo(
                appId = expectedAppId,
                id = id,
                directory = dir,
                createdAt = createdAt,
                reason = reason,
                entries = entries,
            )
        }.getOrNull()
    }

    private fun deleteRecursively(dir: File): Boolean {
        if (!dir.exists()) return false
        return runCatching {
            Files.walk(dir.toPath()).use { paths ->
                paths.sorted(java.util.Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
            !dir.exists()
        }.getOrDefault(false)
    }
}

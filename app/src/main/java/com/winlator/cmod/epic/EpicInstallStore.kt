package com.winlator.cmod.epic

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

data class EpicInstallOptions(
    val installTags: Set<String> = emptySet(),
    val includePrefixes: List<String> = emptyList(),
    val excludePrefixes: List<String> = emptyList(),
    val maxRetries: Int = 5,
    val chunkRequestTimeoutMs: Int = 30_000,
    val keepChunkCache: Boolean = false
)

data class EpicInstallJobInfo(
    val appName: String,
    val title: String,
    val namespace: String,
    val catalogItemId: String,
    val buildVersion: String,
    val manifestHash: String,
    val options: EpicInstallOptions = EpicInstallOptions(),
    val requiresOwnershipToken: Boolean = false
)

object EpicInstallFilter {
    fun filter(manifest: EpicManifest, options: EpicInstallOptions): List<EpicFileManifest> {
        val include = options.includePrefixes.mapNotNull(::normalizePrefix).filter { it.isNotEmpty() }
        val exclude = options.excludePrefixes.mapNotNull(::normalizePrefix).filter { it.isNotEmpty() }
        val tags = options.installTags.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        return manifest.files.filter { file ->
            val path = normalizePath(file.filename).lowercase(Locale.ROOT)
            if (include.isNotEmpty() && include.none { path.startsWith(it) }) return@filter false
            if (exclude.any { path.startsWith(it) }) return@filter false
            if (tags.isNotEmpty() && file.tags.isNotEmpty() &&
                file.tags.none { it.trim().lowercase(Locale.ROOT) in tags }
            ) return@filter false
            true
        }
    }

    private fun normalizePath(raw: String): String =
        raw.replace('\\', '/').trimStart('/')

    private fun normalizePrefix(raw: String): String? =
        normalizePath(raw.trim()).lowercase(Locale.ROOT)
}

data class EpicInstallJournal(
    val appName: String = "",
    val title: String = "",
    val namespace: String = "",
    val catalogItemId: String = "",
    val buildVersion: String = "",
    val manifestHash: String = "",
    val phase: String = "preparing",
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val totalFiles: Int = 0,
    val completedFiles: Int = 0,
    val updatedAt: Long = 0,
    val error: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("version", 1)
        .put("appName", appName)
        .put("title", title)
        .put("namespace", namespace)
        .put("catalogItemId", catalogItemId)
        .put("buildVersion", buildVersion)
        .put("manifestHash", manifestHash)
        .put("phase", phase)
        .put("totalBytes", totalBytes)
        .put("doneBytes", doneBytes)
        .put("totalFiles", totalFiles)
        .put("completedFiles", completedFiles)
        .put("updatedAt", updatedAt)
        .put("error", error)

    companion object {
        const val FILE_NAME = ".epic-install-journal.json"

        fun file(installDir: File): File = File(installDir, FILE_NAME)

        fun load(installDir: File): EpicInstallJournal? = runCatching {
            val json = JSONObject(file(installDir).readText())
            EpicInstallJournal(
                appName = json.optString("appName"),
                title = json.optString("title"),
                namespace = json.optString("namespace"),
                catalogItemId = json.optString("catalogItemId"),
                buildVersion = json.optString("buildVersion"),
                manifestHash = json.optString("manifestHash"),
                phase = json.optString("phase"),
                totalBytes = json.optLong("totalBytes"),
                doneBytes = json.optLong("doneBytes"),
                totalFiles = json.optInt("totalFiles"),
                completedFiles = json.optInt("completedFiles"),
                updatedAt = json.optLong("updatedAt"),
                error = json.optString("error")
            )
        }.getOrNull()

        fun write(installDir: File, journal: EpicInstallJournal) {
            if (!installDir.isDirectory && !installDir.mkdirs()) return
            val target = file(installDir)
            val temp = File(installDir, FILE_NAME + ".tmp")
            val json = journal.copy(updatedAt = System.currentTimeMillis()).toJson().toString()
            runCatching {
                FileOutputStream(temp).use { output ->
                    output.write(json.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            }.onFailure { temp.delete() }
        }

        fun delete(installDir: File) {
            file(installDir).delete()
            File(installDir, FILE_NAME + ".tmp").delete()
        }

        fun findRecoverable(root: File): Pair<File, EpicInstallJournal>? {
            if (!root.isDirectory) return null
            val candidates = root.listFiles().orEmpty().filter { it.isDirectory }
                .mapNotNull { dir -> load(dir)?.takeIf { it.appName.isNotBlank() && it.phase != "installed" }?.let { dir to it } }
            return candidates.maxByOrNull { it.second.updatedAt }
        }
    }
}

/** Persistent cross-file chunk cache (`<installDir>/.epic-chunk-cache`). */
class EpicChunkCache(private val installDir: File) {
    private val directory = File(installDir, ".epic-chunk-cache")

    fun directory(): File = directory

    private fun key(info: EpicChunkInfo): String = info.guidBytes.joinToString("") { "%02x".format(it) }

    fun has(info: EpicChunkInfo): Boolean {
        val file = File(directory, key(info) + ".chunk")
        return file.isFile && file.length() > 0L
    }

    fun fileFor(info: EpicChunkInfo): File = File(directory, key(info) + ".chunk")

    fun store(info: EpicChunkInfo, data: ByteArray): File {
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw EpicDownloadException("Cannot create Epic chunk cache")
        }
        val target = fileFor(info)
        val temp = File(directory, ".tmp-" + key(info) + "-" + System.nanoTime())
        try {
            FileOutputStream(temp).use { output ->
                output.write(data)
                output.fd.sync()
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                if (!temp.delete()) temp.deleteOnExit()
            }
            return target
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
    }

    fun invalidate(info: EpicChunkInfo) {
        fileFor(info).delete()
    }

    /**
     * Streams a slice of the cached chunk into [output] while verifying the chunk SHA-1.
     * Returns false when the cache entry is missing/corrupt (and removes it).
     */
    fun copyPart(info: EpicChunkInfo, offset: Int, size: Int, output: OutputStream): Boolean {
        val file = fileFor(info)
        if (!file.isFile) return false
        val start = offset.toLong()
        val end = start + size.toLong()
        if (offset < 0 || size < 0) return false
        var written = 0
        try {
            val digest = MessageDigest.getInstance("SHA-1")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var position = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                    val blockStart = position
                    val blockEnd = position + count
                    val from = maxOf(start, blockStart)
                    val to = minOf(end, blockEnd)
                    if (to > from) {
                        output.write(buffer, (from - blockStart).toInt(), (to - from).toInt())
                        written += (to - from).toInt()
                    }
                    position = blockEnd
                }
            }
            val expected = info.shaHash
            if (expected.any { it.toInt() != 0 } && !expected.contentEquals(digest.digest())) {
                invalidate(info)
                return false
            }
            if (written != size) return false
            return true
        } catch (_: Exception) {
            return false
        }
    }

    fun prune(keep: Set<String>) {
        if (!directory.isDirectory) return
        val expected = keep.map { it + ".chunk" }.toSet()
        directory.listFiles().orEmpty().forEach { file ->
            if (file.name !in expected) file.delete()
        }
    }

    fun clear() {
        if (directory.isDirectory) directory.deleteRecursively()
    }

    companion object {
        fun chunkKey(info: EpicChunkInfo): String =
            info.guidBytes.joinToString("") { "%02x".format(it) }
    }
}

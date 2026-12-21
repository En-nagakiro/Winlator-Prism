package com.winlator.cmod.epic

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class EpicCancelledException : Exception("Download paused")
class EpicDownloadException(message: String) : Exception(message)

private class EpicHttpStatusException(val status: Int, message: String) : Exception(message)

/**
 * Installs an Epic manifest into [installDir]. Completed files are verified and reused on resume;
 * chunks are validated, written to a persistent `.epic-chunk-cache` and streamed into `.epic-part`
 * files so interrupted downloads can resume without re-fetching already cached chunks.
 */
class EpicDownloader(
    private val manifest: EpicManifest,
    private val baseUrls: List<String>,
    private val installDir: File,
    private val concurrency: Int = 8,
    private val onProgress: (done: Long, total: Long, stage: String) -> Unit = { _, _, _ -> },
    private val isCancelled: () -> Boolean = { false },
    private val options: EpicInstallOptions = EpicInstallOptions(),
    private val jobInfo: EpicInstallJobInfo? = null
) {
    private val lock = Any()
    @Volatile private var lastReport = 0L
    private val chunkCache = EpicChunkCache(installDir)
    private val hostCooldownUntil = ConcurrentHashMap<String, Long>()

    fun install() {
        if (!installDir.isDirectory && !installDir.mkdirs()) throw EpicDownloadException("Cannot create Epic install folder")
        val rootPath = installDir.canonicalFile.toPath()
        val files = EpicInstallFilter.filter(manifest, options)
        val total = files.sumOf { it.fileSize.coerceAtLeast(0L) }
        val chunkRefs = HashMap<Long, Int>()
        val pending = ArrayList<EpicFileManifest>()
        var doneBytes = 0L
        var completedFiles = 0
        val shaCache = HashMap<String, Boolean>()

        for (file in files) {
            if (isCancelled()) throw EpicCancelledException()
            val target = resolveTarget(rootPath, file.filename)
            if (file.symlinkTarget.isNotBlank()) {
                runCatching {
                    target.parentFile?.mkdirs()
                    if (target.exists() || java.nio.file.Files.isSymbolicLink(target.toPath())) target.delete()
                    java.nio.file.Files.createSymbolicLink(target.toPath(), File(file.symlinkTarget).toPath())
                }
                completedFiles++
                continue
            }
            if (file.parts.isEmpty()) {
                runCatching {
                    target.parentFile?.mkdirs()
                    if (!target.exists()) target.createNewFile()
                }
                completedFiles++
                continue
            }
            if (target.isFile && target.length() == file.fileSize && matchesFileHash(target, file, shaCache)) {
                doneBytes += file.fileSize
                completedFiles++
                continue
            }
            pending.add(file)
            for (part in file.parts) {
                chunkRefs[part.guidNum] = (chunkRefs[part.guidNum] ?: 0) + 1
            }
        }

        val neededKeys = chunkRefs.keys.mapNotNull { guid ->
            manifest.chunk(guid)?.let(EpicChunkCache::chunkKey)
        }.toSet()
        if (!options.keepChunkCache) chunkCache.prune(neededKeys)
        writeJournal("downloading", total, doneBytes, files.size, completedFiles, force = true)
        report(doneBytes, total, "downloading", force = true)
        if (pending.isEmpty()) {
            finishInstall(files.size, total)
            return
        }

        val executor = Executors.newFixedThreadPool(concurrency.coerceIn(1, 16))
        var currentPart: File? = null
        try {
            for (file in pending) {
                if (isCancelled()) throw EpicCancelledException()
                val target = resolveTarget(rootPath, file.filename)
                val part = File(target.parentFile, target.name + ".epic-part")
                currentPart = part
                var success = false
                var lastError: Throwable? = null
                for (attempt in 0 until 2) {
                    if (isCancelled()) throw EpicCancelledException()
                    try {
                        val uniqueGuids = file.parts.map { it.guidNum }.distinct()
                        val needed = uniqueGuids.filter { guid ->
                            val info = manifest.chunk(guid)
                                ?: throw EpicDownloadException("Manifest is missing chunk $guid")
                            !chunkCache.has(info)
                        }
                        if (needed.isNotEmpty()) {
                            downloadChunks(needed, executor) { fraction ->
                                val approx = (doneBytes + (file.fileSize * fraction).toLong()).coerceAtMost(total)
                                report(approx, total, "downloading")
                            }
                        }
                        writeFile(file, part)
                        if (!matchesFileHash(part, file, shaCache)) {
                            throw EpicDownloadException("File verification failed: ${file.filename}")
                        }
                        target.parentFile?.mkdirs()
                        if (target.exists() && !target.delete()) {
                            throw EpicDownloadException("Cannot replace ${file.filename}")
                        }
                        if (!part.renameTo(target)) {
                            part.copyTo(target, overwrite = true)
                            if (!part.delete()) part.deleteOnExit()
                        }
                        success = true
                        break
                    } catch (error: EpicCancelledException) {
                        throw error
                    } catch (error: Throwable) {
                        lastError = error
                        part.delete()
                        if (attempt == 0) {
                            for (guid in file.parts.map { it.guidNum }.distinct()) {
                                manifest.chunk(guid)?.let(chunkCache::invalidate)
                            }
                        }
                    }
                }
                if (!success) throw EpicDownloadException(lastError?.message ?: "Failed to install ${file.filename}")
                currentPart = null
                doneBytes += file.fileSize
                completedFiles++
                for (partInfo in file.parts) {
                    val remaining = (chunkRefs[partInfo.guidNum] ?: 1) - 1
                    chunkRefs[partInfo.guidNum] = remaining
                    if (remaining <= 0 && !options.keepChunkCache) {
                        manifest.chunk(partInfo.guidNum)?.let(chunkCache::invalidate)
                    }
                }
                report(doneBytes, total, "downloading", force = true)
                writeJournal("downloading", total, doneBytes, files.size, completedFiles)
            }
            finishInstall(files.size, total)
        } catch (error: EpicCancelledException) {
            currentPart?.delete()
            writeJournal("paused", total, doneBytes, files.size, completedFiles, force = true)
            throw error
        } catch (error: Throwable) {
            currentPart?.delete()
            writeJournal(
                "failed", total, doneBytes, files.size, completedFiles,
                error = error.message ?: "Epic download failed", force = true
            )
            throw error
        } finally {
            if (isCancelled()) currentPart?.delete()
            executor.shutdownNow()
        }
    }

    private fun finishInstall(totalFiles: Int, total: Long) {
        if (!options.keepChunkCache) chunkCache.clear()
        writeJournal("complete", total, total, totalFiles, totalFiles, force = true)
        report(total, total, "complete", force = true)
    }

    fun verify(): List<String> {
        val rootPath = installDir.canonicalFile.toPath()
        val mismatches = ArrayList<String>()
        val files = EpicInstallFilter.filter(manifest, options)
        val total = files.sumOf { it.fileSize.coerceAtLeast(0L) }
        var done = 0L
        val shaCache = HashMap<String, Boolean>()
        for (file in files) {
            if (isCancelled()) throw EpicCancelledException()
            if (file.symlinkTarget.isBlank() && file.parts.isNotEmpty()) {
                val target = resolveTarget(rootPath, file.filename)
                val valid = target.isFile && target.length() == file.fileSize && matchesFileHash(target, file, shaCache)
                if (!valid) mismatches.add(file.filename)
            }
            done += file.fileSize
            report(done, total, "verifying")
        }
        return mismatches
    }

    private fun writeFile(file: EpicFileManifest, part: File) {
        part.parentFile?.mkdirs()
        if (part.exists()) part.delete()
        FileOutputStream(part).use { output ->
            for (chunkPart in file.parts) {
                val info = manifest.chunk(chunkPart.guidNum)
                    ?: throw EpicDownloadException("Missing chunk for ${file.filename}")
                if (!chunkCache.copyPart(info, chunkPart.offset, chunkPart.size, output)) {
                    throw EpicDownloadException("Chunk cache missing/corrupt for ${file.filename}")
                }
            }
            output.flush()
            output.fd.sync()
        }
    }

    private fun downloadChunks(
        needed: List<Long>,
        executor: java.util.concurrent.ExecutorService,
        onFraction: (Double) -> Unit
    ) {
        if (needed.isEmpty()) return
        val totalCompressed = needed.sumOf { manifest.chunk(it)?.fileSize?.coerceAtLeast(1L) ?: 1L }
        val completion = ExecutorCompletionService<Long>(executor)
        val futures = ArrayList<Future<Long>>(needed.size)
        var submitted = 0
        var completed = 0
        var completedBytes = 0L
        val window = concurrency.coerceIn(1, 16)
        try {
            while (completed < needed.size) {
                if (isCancelled()) throw EpicCancelledException()
                while (submitted < needed.size && submitted - completed < window) {
                    val guid = needed[submitted++]
                    val info = manifest.chunk(guid)
                        ?: throw EpicDownloadException("Manifest is missing chunk $guid")
                    futures.add(completion.submit(Callable {
                        val bytes = downloadChunk(info)
                        chunkCache.store(info, bytes)
                        guid
                    }))
                }
                val future = completion.poll(250, TimeUnit.MILLISECONDS) ?: continue
                val chunkBytes = try {
                    val id = future.get()
                    manifest.chunk(id)?.fileSize?.coerceAtLeast(1L) ?: 1L
                } catch (error: ExecutionException) {
                    val cause = error.cause ?: error
                    futures.forEach { it.cancel(true) }
                    if (cause is EpicCancelledException) throw cause
                    throw EpicDownloadException(cause.message ?: "Chunk download failed")
                }
                completed++
                completedBytes += chunkBytes
                onFraction((completedBytes.toDouble() / totalCompressed.coerceAtLeast(1L)).coerceIn(0.0, 1.0))
            }
        } finally {
            futures.forEach { if (!it.isDone) it.cancel(true) }
        }
    }

    private fun downloadChunk(info: EpicChunkInfo): ByteArray {
        if (baseUrls.isEmpty()) throw EpicDownloadException("No Epic CDN base URL available")
        var lastError: Throwable? = null
        val attempts = options.maxRetries.coerceIn(1, 10)
        for (attempt in 0 until attempts) {
            if (isCancelled()) throw EpicCancelledException()
            val base = chooseBaseUrl(info, attempt)
            val url = base.trimEnd('/') + "/" + info.path
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = options.chunkRequestTimeoutMs.coerceIn(5_000, 120_000)
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", EpicApi.USER_AGENT)
                }
                val status = connection.responseCode
                if (status != 200) {
                    connection.errorStream?.use { it.readBytes() }
                    throw EpicHttpStatusException(status, "HTTP $status")
                }
                val bytes = connection.inputStream.use { it.readBytes() }
                if (bytes.isEmpty()) throw EpicDownloadException("Empty chunk body")
                return EpicManifestParser.parseChunk(bytes, info.shaHash)
            } catch (error: Throwable) {
                if (error is EpicCancelledException || isCancelled()) throw EpicCancelledException()
                lastError = error
                if (attempt == attempts - 1) break
                val status = (error as? EpicHttpStatusException)?.status
                if (status in listOf(401, 403, 404)) {
                    // Permanent-looking client rejection: cool this base URL down and rotate instead
                    // of sleeping through a long retry loop against the same host.
                    hostCooldownUntil[base] = System.currentTimeMillis() + 30_000L
                    sleepInterruptible(120L + (0..120).random())
                } else {
                    val backoff = (300L * (1L shl attempt.coerceAtMost(4))).coerceAtMost(5_000L)
                    sleepInterruptible(backoff + (0..250).random())
                }
            } finally {
                connection?.disconnect()
            }
        }
        throw EpicDownloadException("Chunk ${info.path} failed: ${lastError?.message ?: "unknown error"}")
    }

    private fun chooseBaseUrl(info: EpicChunkInfo, attempt: Int): String {
        val start = (attempt + info.path.hashCode().and(Int.MAX_VALUE)) % baseUrls.size
        val now = System.currentTimeMillis()
        val ordered = (0 until baseUrls.size).map { baseUrls[(start + it) % baseUrls.size] }
        return ordered.firstOrNull { (hostCooldownUntil[it] ?: 0L) <= now } ?: ordered.first()
    }

    private fun sleepInterruptible(millis: Long) {
        var remaining = millis.coerceAtLeast(0L)
        while (remaining > 0) {
            if (isCancelled()) throw EpicCancelledException()
            val step = minOf(remaining, 120L)
            try {
                Thread.sleep(step)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw EpicCancelledException()
            }
            remaining -= step
        }
        if (isCancelled()) throw EpicCancelledException()
    }

    private fun resolveTarget(rootPath: java.nio.file.Path, rawName: String): File {
        val normalized = rawName.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) throw EpicDownloadException("Invalid empty file path")
        if (Regex("^[A-Za-z]:").containsMatchIn(normalized)) throw EpicDownloadException("Invalid absolute file path")
        val segments = normalized.split('/')
        if (segments.any { it == ".." || it.isBlank() } || segments.any { it == "." }) {
            throw EpicDownloadException("Invalid Epic file path: $rawName")
        }
        val first = segments.first()
        if (first == ".epic-install-journal.json" || first == ".epic-install-journal.json.tmp" ||
            first == ".epic-chunk-cache"
        ) {
            throw EpicDownloadException("Reserved Epic path: $rawName")
        }
        val target = File(installDir, normalized).canonicalFile
        val targetPath = target.toPath()
        if (!targetPath.startsWith(rootPath) || targetPath == rootPath) {
            throw EpicDownloadException("Epic file escapes install folder: $rawName")
        }
        return target
    }

    private fun matchesFileHash(file: File, manifestFile: EpicFileManifest, cache: MutableMap<String, Boolean>): Boolean {
        if (!file.isFile || file.length() != manifestFile.fileSize) return false
        val expected = manifestFile.shaHash
        if (expected.all { it.toInt() == 0 }) return true
        val key = file.path + "|" + file.length() + "|" + file.lastModified()
        cache[key]?.let { return it }
        val actual = try {
            val digest = MessageDigest.getInstance("SHA-1")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) digest.update(buffer, 0, count)
                }
            }
            digest.digest()
        } catch (_: Exception) {
            return false
        }
        val valid = actual.contentEquals(expected)
        cache[key] = valid
        return valid
    }

    private fun writeJournal(
        phase: String,
        total: Long,
        done: Long,
        totalFiles: Int,
        completedFiles: Int,
        error: String = "",
        force: Boolean = false
    ) {
        val info = jobInfo ?: return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (!force && now - lastJournalWrite < 1_000L) return
            lastJournalWrite = now
        }
        EpicInstallJournal.write(
            installDir,
            EpicInstallJournal(
                appName = info.appName,
                title = info.title,
                namespace = info.namespace,
                catalogItemId = info.catalogItemId,
                buildVersion = info.buildVersion,
                manifestHash = info.manifestHash,
                phase = phase,
                totalBytes = total,
                doneBytes = done,
                totalFiles = totalFiles,
                completedFiles = completedFiles,
                error = error
            )
        )
    }

    @Volatile private var lastJournalWrite = 0L

    private fun report(done: Long, total: Long, stage: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (!force && now - lastReport < 150L) return
            lastReport = now
        }
        onProgress(done, total, stage)
    }

    companion object {
        fun installSize(manifest: EpicManifest): Long = manifest.files.sumOf { it.fileSize.coerceAtLeast(0L) }
    }
}

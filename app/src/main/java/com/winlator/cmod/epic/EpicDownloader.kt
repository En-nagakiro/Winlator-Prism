package com.winlator.cmod.epic

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class EpicCancelledException : Exception("Download paused")
class EpicDownloadException(message: String) : Exception(message)

/**
 * Installs an Epic manifest into [installDir]. Completed files are verified and reused on resume;
 * chunks are downloaded with bounded concurrency and cached only while later files still need them.
 */
class EpicDownloader(
    private val manifest: EpicManifest,
    private val baseUrls: List<String>,
    private val installDir: File,
    private val concurrency: Int = 8,
    private val onProgress: (done: Long, total: Long, stage: String) -> Unit = { _, _, _ -> },
    private val isCancelled: () -> Boolean = { false }
) {
    private val lock = Any()
    @Volatile private var lastReport = 0L

    fun install() {
        if (!installDir.isDirectory && !installDir.mkdirs()) throw EpicDownloadException("Cannot create Epic install folder")
        val rootPath = installDir.canonicalFile.toPath()
        val total = manifest.files.sumOf { it.fileSize.coerceAtLeast(0L) }
        val chunkRefs = HashMap<Long, Int>()
        val pending = ArrayList<EpicFileManifest>()
        var doneBytes = 0L
        val shaCache = HashMap<String, Boolean>()

        for (file in manifest.files) {
            if (isCancelled()) throw EpicCancelledException()
            val target = resolveTarget(rootPath, file.filename)
            if (file.symlinkTarget.isNotBlank()) {
                runCatching {
                    target.parentFile?.mkdirs()
                    if (target.exists() || java.nio.file.Files.isSymbolicLink(target.toPath())) target.delete()
                    java.nio.file.Files.createSymbolicLink(target.toPath(), File(file.symlinkTarget).toPath())
                }
                continue
            }
            if (file.parts.isEmpty()) {
                runCatching {
                    target.parentFile?.mkdirs()
                    if (!target.exists()) target.createNewFile()
                }
                continue
            }
            if (target.isFile && target.length() == file.fileSize && matchesFileHash(target, file, shaCache)) {
                doneBytes += file.fileSize
                continue
            }
            pending.add(file)
            for (part in file.parts) {
                chunkRefs[part.guidNum] = (chunkRefs[part.guidNum] ?: 0) + 1
            }
        }
        report(doneBytes, total, "downloading", force = true)
        if (pending.isEmpty()) {
            report(total, total, "complete", force = true)
            return
        }

        val cache = HashMap<Long, ByteArray>()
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
                        val needed = file.parts.map { it.guidNum }.distinct().filter { it !in cache }
                        if (needed.isNotEmpty()) {
                            downloadChunks(needed, cache, executor) { fraction ->
                                val approx = (doneBytes + (file.fileSize * fraction).toLong()).coerceAtMost(total)
                                report(approx, total, "downloading")
                            }
                        }
                        writeFile(file, part, cache)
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
                                cache.remove(guid)
                            }
                        }
                    }
                }
                if (!success) throw EpicDownloadException(lastError?.message ?: "Failed to install ${file.filename}")
                currentPart = null
                doneBytes += file.fileSize
                for (partInfo in file.parts) {
                    val remaining = (chunkRefs[partInfo.guidNum] ?: 1) - 1
                    chunkRefs[partInfo.guidNum] = remaining
                    if (remaining <= 0) {
                        cache.remove(partInfo.guidNum)
                    }
                }
                report(doneBytes, total, "downloading", force = true)
            }
            report(total, total, "complete", force = true)
        } finally {
            if (isCancelled()) currentPart?.delete()
            executor.shutdownNow()
        }
    }

    fun verify(): List<String> {
        val rootPath = installDir.canonicalFile.toPath()
        val mismatches = ArrayList<String>()
        val total = manifest.files.sumOf { it.fileSize.coerceAtLeast(0L) }
        var done = 0L
        val shaCache = HashMap<String, Boolean>()
        for (file in manifest.files) {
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

    private fun writeFile(file: EpicFileManifest, part: File, cache: Map<Long, ByteArray>) {
        part.parentFile?.mkdirs()
        if (part.exists()) part.delete()
        FileOutputStream(part).use { output ->
            for (chunkPart in file.parts) {
                val chunk = cache[chunkPart.guidNum]
                    ?: throw EpicDownloadException("Missing chunk for ${file.filename}")
                val start = chunkPart.offset
                val end = start + chunkPart.size
                if (start < 0 || chunkPart.size < 0 || end > chunk.size) {
                    throw EpicDownloadException("Invalid chunk part in ${file.filename}")
                }
                output.write(chunk, start, chunkPart.size)
            }
            output.flush()
            output.fd.sync()
        }
    }

    private fun downloadChunks(
        needed: List<Long>,
        cache: MutableMap<Long, ByteArray>,
        executor: java.util.concurrent.ExecutorService,
        onFraction: (Double) -> Unit
    ) {
        val totalCompressed = needed.sumOf { manifest.chunk(it)?.fileSize?.coerceAtLeast(1L) ?: 1L }
        val completion = ExecutorCompletionService<Pair<Long, ByteArray>>(executor)
        val futures = ArrayList<Future<Pair<Long, ByteArray>>>(needed.size)
        for (guid in needed) {
            val info = manifest.chunk(guid) ?: throw EpicDownloadException("Manifest is missing chunk $guid")
            futures.add(completion.submit(Callable { guid to downloadChunk(info) }))
        }
        var completed = 0
        var completedBytes = 0L
        try {
            while (completed < needed.size) {
                if (isCancelled()) throw EpicCancelledException()
                val future = completion.poll(250, TimeUnit.MILLISECONDS) ?: continue
                val (guid, bytes) = try {
                    future.get()
                } catch (error: ExecutionException) {
                    val cause = error.cause ?: error
                    futures.forEach { it.cancel(true) }
                    if (cause is EpicCancelledException) throw cause
                    throw EpicDownloadException(cause.message ?: "Chunk download failed")
                }
                cache[guid] = bytes
                completed++
                completedBytes += manifest.chunk(guid)?.fileSize?.coerceAtLeast(1L) ?: 1L
                onFraction((completedBytes.toDouble() / totalCompressed.coerceAtLeast(1L)).coerceIn(0.0, 1.0))
            }
        } finally {
            futures.forEach { if (!it.isDone) it.cancel(true) }
        }
    }

    private fun downloadChunk(info: EpicChunkInfo): ByteArray {
        var lastError: Throwable? = null
        val attempts = 6
        for (attempt in 0 until attempts) {
            if (isCancelled()) throw EpicCancelledException()
            val base = baseUrls[(attempt + info.path.hashCode().and(Int.MAX_VALUE)) % baseUrls.size]
            val url = base.trimEnd('/') + "/" + info.path
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", EpicApi.USER_AGENT)
                }
                val status = connection.responseCode
                if (status != 200) {
                    connection.errorStream?.use { it.readBytes() }
                    throw EpicDownloadException("HTTP $status")
                }
                val bytes = connection.inputStream.use { it.readBytes() }
                return EpicManifestParser.parseChunk(bytes, info.shaHash)
            } catch (error: Throwable) {
                if (error is EpicCancelledException || isCancelled()) throw EpicCancelledException()
                lastError = error
                val delay = (300L * (attempt + 1)).coerceAtMost(2_000L)
                try {
                    Thread.sleep(delay)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw EpicCancelledException()
                }
            } finally {
                connection?.disconnect()
            }
        }
        throw EpicDownloadException("Chunk ${info.path} failed: ${lastError?.message ?: "unknown error"}")
    }

    private fun resolveTarget(rootPath: java.nio.file.Path, rawName: String): File {
        val normalized = rawName.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) throw EpicDownloadException("Invalid empty file path")
        if (Regex("^[A-Za-z]:").containsMatchIn(normalized)) throw EpicDownloadException("Invalid absolute file path")
        val segments = normalized.split('/')
        if (segments.any { it == ".." || it.isBlank() } || segments.any { it == "." }) {
            throw EpicDownloadException("Invalid Epic file path: $rawName")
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

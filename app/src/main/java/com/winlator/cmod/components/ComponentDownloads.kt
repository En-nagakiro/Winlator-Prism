package com.winlator.cmod.components

import android.content.Context
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.core.GitHubMirrorManager
import java.io.File
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Downloads for the component catalog; keep its fraction progress separate from the old percent API. */
object ComponentDownloads {
    private val transfers = java.util.concurrent.atomic.AtomicInteger()
    val busy get() = transfers.get() > 0
    private val client = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    fun cacheDir(context: Context): File {
        val cache = context.applicationContext?.cacheDir ?: context.cacheDir
        return ComponentDownloadCache.dirFor(cache)
    }

    fun downloadString(url: String): String? = runCatching {
        require(url.startsWith("https://"))
        GitHubMirrorManager.executeWithFallback(client, url).use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body?.string()
        }
    }.getOrNull()

    fun downloadFile(url: String, target: File, progress: (Float) -> Unit): Boolean {
        if (!ContainerSessionGate.transfer()) return false
        transfers.incrementAndGet()
        return try {
            require(url.startsWith("https://"))
            downloadNetwork(url, target, progress)
        } catch (e: Exception) {
            target.delete(); android.util.Log.w("ComponentDownloads", "Download failed", e); false
        } finally {
            transfers.decrementAndGet(); ContainerSessionGate.transferred()
        }
    }

    /**
     * Downloads a component package through the shared package cache. Only an explicit
     * install call reaches this method; cached packages are never applied to containers automatically.
     */
    fun downloadFileCached(
        context: Context,
        url: String,
        target: File,
        cacheVariant: String = "",
        expectedSha256: String? = null,
        progress: (Float) -> Unit = {}
    ): CachedDownloadResult {
        if (!ContainerSessionGate.transfer()) return CachedDownloadResult(ok = false)
        transfers.incrementAndGet()
        return try {
            require(url.startsWith("https://"))
            val cache = ComponentDownloadCache(cacheDir(context))
            cache.fetch(url, target, cacheVariant, expectedSha256, progress) { part, report ->
                downloadNetwork(url, part, report)
            }
        } catch (e: Exception) {
            target.delete(); android.util.Log.w("ComponentDownloads", "Cached download failed", e)
            CachedDownloadResult(ok = false)
        } finally {
            transfers.decrementAndGet(); ContainerSessionGate.transferred()
        }
    }

    private fun downloadNetwork(url: String, target: File, progress: (Float) -> Unit): Boolean {
        return try {
            GitHubMirrorManager.executeWithFallback(client, url).use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val body = response.body ?: error("Empty response")
                target.parentFile?.mkdirs()
                body.byteStream().use { input -> target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var count: Int; var copied = 0L
                    while (input.read(buffer).also { count = it } != -1) {
                        output.write(buffer, 0, count); copied += count
                        if (body.contentLength() > 0) progress(copied.toFloat() / body.contentLength())
                    }
                    check(body.contentLength() < 0 || copied == body.contentLength()) { "Incomplete download" }
                } }
            }
            progress(1f); true
        } catch (e: Exception) {
            target.delete(); android.util.Log.w("ComponentDownloads", "Download failed", e); false
        }
    }
}

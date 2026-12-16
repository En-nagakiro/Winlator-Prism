package com.winlator.cmod.core

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * China GitHub Mirror Accelerator with automatic fallback to direct GitHub.
 *
 * Targets GitHub file/release/raw endpoints only (Proton packages, Turnip/Adrenotools
 * drivers, Box64/FEXCore/DXVK/VKD3D contents). Never intercepts Steam/GOG/itch.io CDNs
 * or GitHub REST API JSON calls (api.github.com).
 */
object GitHubMirrorManager {
    private const val TAG = "GitHubMirror"
    private const val PREFS_NAME = "prism_mirror_prefs"
    private const val KEY_ENABLED = "mirror_enabled"
    private const val KEY_MODE = "mirror_mode"
    private const val KEY_CUSTOM_PREFIX = "mirror_custom_prefix"
    private const val KEY_FASTEST_NODE = "mirror_fastest_node"

    const val MODE_AUTO = "auto"
    const val MODE_CUSTOM = "custom"
    const val DEFAULT_STALL_TIMEOUT_MS = 15_000L
    const val DEFAULT_CONNECT_TIMEOUT_MS = 12_000
    const val UNHEALTHY_COOLDOWN_MS = 5L * 60L * 1000L
    private const val PROBE_URL = "https://raw.githubusercontent.com/StevenMXZ/Winlator-Ludashi/5.0/LICENSE"

    data class MirrorNode(val id: String, val label: String, val prefix: String)
    data class ProbeResult(val id: String, val label: String, val prefix: String, val ok: Boolean, val latencyMs: Long)

    @JvmField
    val BUILTIN_NODES: List<MirrorNode> = listOf(
        MirrorNode("gh-proxy-org", "gh-proxy.org", "https://gh-proxy.org/"),
        MirrorNode("hk-gh-proxy-org", "hk.gh-proxy.org", "https://hk.gh-proxy.org/"),
        MirrorNode("edgeone-gh-proxy-org", "edgeone.gh-proxy.org", "https://edgeone.gh-proxy.org/"),
        MirrorNode("ghfast-top", "ghfast.top", "https://ghfast.top/"),
        MirrorNode("gh-proxy-com", "gh-proxy.com", "https://gh-proxy.com/"),
    )

    private val ACCELERABLE_HOSTS = setOf(
        "github.com",
        "raw.githubusercontent.com",
        "codeload.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    private val unhealthyUntilMs = ConcurrentHashMap<String, Long>()

    @Volatile
    @androidx.annotation.VisibleForTesting
    var clockMs: () -> Long = { System.currentTimeMillis() }

    private val watchdogExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "PrismMirrorWatchdog").apply { isDaemon = true }
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    @JvmStatic
    fun init(context: Context?) {
        if (context != null && prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    @JvmStatic
    fun isEnabled(): Boolean = prefs?.getBoolean(KEY_ENABLED, true) ?: true

    @JvmStatic
    fun setEnabled(enabled: Boolean) {
        prefs?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
    }

    @JvmStatic
    fun getMode(): String = prefs?.getString(KEY_MODE, MODE_AUTO) ?: MODE_AUTO

    @JvmStatic
    fun setMode(mode: String) {
        prefs?.edit()?.putString(KEY_MODE, mode)?.apply()
    }

    @JvmStatic
    fun getCustomPrefix(): String = prefs?.getString(KEY_CUSTOM_PREFIX, "")?.trim().orEmpty()

    @JvmStatic
    fun setCustomPrefix(raw: String) {
        val normalized = normalizePrefix(raw)
        prefs?.edit()?.putString(KEY_CUSTOM_PREFIX, normalized)?.apply()
    }

    @JvmStatic
    fun getPreferredNodeId(): String = prefs?.getString(KEY_FASTEST_NODE, BUILTIN_NODES.first().id) ?: BUILTIN_NODES.first().id

    @JvmStatic
    fun setPreferredNodeId(id: String) {
        prefs?.edit()?.putString(KEY_FASTEST_NODE, id)?.apply()
    }

    fun normalizePrefix(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val withScheme = if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    @androidx.annotation.VisibleForTesting
    fun nodeHealthKey(candidateUrl: String, originalUrl: String): String? {
        if (candidateUrl == originalUrl) return null
        for (node in BUILTIN_NODES) {
            if (candidateUrl.startsWith(node.prefix)) return node.prefix
        }
        val custom = normalizePrefix(getCustomPrefix())
        if (custom.isNotEmpty() && candidateUrl.startsWith(custom)) return custom
        return runCatching {
            val parsed = URL(candidateUrl)
            val portPart = if (parsed.port != -1) ":${parsed.port}" else ""
            "${parsed.protocol.lowercase(Locale.US)}://${parsed.host.lowercase(Locale.US)}$portPart/"
        }.getOrNull()
    }

    @JvmStatic
    @JvmOverloads
    fun markCandidateUnhealthy(
        candidateUrl: String,
        originalUrl: String,
        cooldownMs: Long = UNHEALTHY_COOLDOWN_MS,
    ) {
        val key = nodeHealthKey(candidateUrl, originalUrl) ?: return
        unhealthyUntilMs[key] = clockMs() + cooldownMs
    }

    @JvmStatic
    fun markCandidateHealthy(candidateUrl: String, originalUrl: String) {
        val key = nodeHealthKey(candidateUrl, originalUrl) ?: return
        unhealthyUntilMs.remove(key)
        val matchedNode = BUILTIN_NODES.firstOrNull { it.prefix == key }
        if (matchedNode != null && getMode() == MODE_AUTO) {
            val currentPref = BUILTIN_NODES.firstOrNull { it.id == getPreferredNodeId() }
            if (currentPref == null || isPrefixUnhealthy(currentPref.prefix)) {
                setPreferredNodeId(matchedNode.id)
            }
        }
    }

    @JvmStatic
    fun isCandidateUnhealthy(candidateUrl: String, originalUrl: String): Boolean {
        val key = nodeHealthKey(candidateUrl, originalUrl) ?: return false
        return isPrefixUnhealthy(key)
    }

    private fun isPrefixUnhealthy(key: String): Boolean {
        val until = unhealthyUntilMs[key] ?: return false
        if (clockMs() >= until) {
            unhealthyUntilMs.remove(key, until)
            return false
        }
        return true
    }

    @JvmStatic
    fun clearUnhealthyNodes() {
        unhealthyUntilMs.clear()
    }

    @JvmStatic
    fun activeNodeLabel(): String {
        val mode = getMode()
        if (mode == MODE_CUSTOM) {
            val custom = getCustomPrefix()
            return if (custom.isNotEmpty()) custom.removePrefix("https://").removePrefix("http://").trimEnd('/') else "custom"
        }
        val explicit = BUILTIN_NODES.firstOrNull { it.id == mode }
        if (explicit != null) return explicit.label
        val healthy = orderedBuiltinNodes().firstOrNull { !isPrefixUnhealthy(it.prefix) }
        if (healthy != null) return healthy.label
        val fastest = BUILTIN_NODES.firstOrNull { it.id == getPreferredNodeId() } ?: BUILTIN_NODES.first()
        return fastest.label
    }

    @JvmStatic
    fun isAccelerableGitHubUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        return host in ACCELERABLE_HOSTS
    }

    @JvmStatic
    fun candidateUrls(originalUrl: String): List<String> {
        if (!isEnabled() || !isAccelerableGitHubUrl(originalUrl)) {
            return listOf(originalUrl)
        }
        val rawMirrors = LinkedHashSet<String>()
        val mode = getMode()

        when (mode) {
            MODE_CUSTOM -> {
                val custom = normalizePrefix(getCustomPrefix())
                if (custom.isNotEmpty()) {
                    rawMirrors.add(custom + originalUrl)
                }
                for (node in orderedBuiltinNodes()) {
                    rawMirrors.add(node.prefix + originalUrl)
                }
            }
            MODE_AUTO -> {
                for (node in orderedBuiltinNodes()) {
                    rawMirrors.add(node.prefix + originalUrl)
                }
            }
            else -> {
                val chosen = BUILTIN_NODES.firstOrNull { it.id == mode }
                if (chosen != null) rawMirrors.add(chosen.prefix + originalUrl)
                for (node in orderedBuiltinNodes()) {
                    rawMirrors.add(node.prefix + originalUrl)
                }
            }
        }

        val healthyMirrors = ArrayList<String>(rawMirrors.size)
        val unhealthyMirrors = ArrayList<String>()
        for (url in rawMirrors) {
            if (isCandidateUnhealthy(url, originalUrl)) unhealthyMirrors.add(url)
            else healthyMirrors.add(url)
        }

        val result = LinkedHashSet<String>(rawMirrors.size + 1)
        result.addAll(healthyMirrors)
        // Always guarantee direct GitHub before retrying temporarily unhealthy nodes
        result.add(originalUrl)
        result.addAll(unhealthyMirrors)
        return result.toList()
    }

    private fun orderedBuiltinNodes(): List<MirrorNode> {
        val preferred = getPreferredNodeId()
        val first = BUILTIN_NODES.filter { it.id == preferred }
        val rest = BUILTIN_NODES.filter { it.id != preferred }
        return first + rest
    }

    private val BINARY_ARCHIVE_EXTENSIONS = listOf(
        ".tar.xz", ".txz", ".xz",
        ".tar.zst", ".tzst", ".zst",
        ".tar.gz", ".tgz", ".gz",
        ".zip", ".7z", ".exe", ".msi", ".cab"
    )

    private val XZ_MAGIC = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00)
    private val ZSTD_MAGIC = byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte())
    private val GZIP_MAGIC = byteArrayOf(0x1F, 0x8B.toByte())
    private val SEVENZ_MAGIC = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
    private val ZIP_MAGICS = listOf(
        byteArrayOf(0x50, 0x4B, 0x03, 0x04),
        byteArrayOf(0x50, 0x4B, 0x05, 0x06),
        byteArrayOf(0x50, 0x4B, 0x07, 0x08)
    )

    private fun prefixMatches(buffer: ByteArray, length: Int, expected: ByteArray): Boolean {
        val checkLen = minOf(length, buffer.size, expected.size)
        if (checkLen <= 0) return false
        for (i in 0 until checkLen) {
            if (buffer[i] != expected[i]) return false
        }
        return true
    }

    private fun prefixMatchesZstd(buffer: ByteArray, length: Int): Boolean {
        if (prefixMatches(buffer, length, ZSTD_MAGIC)) return true
        val checkLen = minOf(length, buffer.size, 4)
        if (checkLen <= 0) return false
        if ((buffer[0].toInt() and 0xF0) != 0x50) return false
        if (checkLen >= 2 && buffer[1] != 0x2A.toByte()) return false
        if (checkLen >= 3 && buffer[2] != 0x4D.toByte()) return false
        if (checkLen >= 4 && buffer[3] != 0x18.toByte()) return false
        return true
    }

    @androidx.annotation.VisibleForTesting
    fun looksLikeMirrorHtmlError(originalUrl: String, contentType: String?): Boolean {
        if (contentType == null) return false
        val ct = contentType.lowercase(Locale.US)
        val cleanPath = originalUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        if (ct.contains("text/html")) {
            return !(cleanPath.endsWith(".html") || cleanPath.endsWith(".htm"))
        }
        if ((ct.contains("text/plain") || ct.contains("application/json"))
            && BINARY_ARCHIVE_EXTENSIONS.any { cleanPath.endsWith(it) }
        ) {
            return true
        }
        return false
    }

    @androidx.annotation.VisibleForTesting
    fun looksLikeCorruptArchivePayload(originalUrl: String, buffer: ByteArray, length: Int): Boolean {
        if (length <= 0) return false
        val cleanPath = originalUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            cleanPath.endsWith(".tar.xz") || cleanPath.endsWith(".txz") || cleanPath.endsWith(".xz") ->
                !prefixMatches(buffer, length, XZ_MAGIC)
            cleanPath.endsWith(".tar.zst") || cleanPath.endsWith(".tzst") || cleanPath.endsWith(".zst") ->
                !prefixMatchesZstd(buffer, length)
            cleanPath.endsWith(".zip") ->
                ZIP_MAGICS.none { prefixMatches(buffer, length, it) }
            cleanPath.endsWith(".tar.gz") || cleanPath.endsWith(".tgz") || cleanPath.endsWith(".gz") ->
                !prefixMatches(buffer, length, GZIP_MAGIC)
            cleanPath.endsWith(".7z") ->
                !prefixMatches(buffer, length, SEVENZ_MAGIC)
            else -> false
        }
    }

    @androidx.annotation.VisibleForTesting
    fun looksLikeHtmlInterceptionBody(originalUrl: String, buffer: ByteArray, length: Int): Boolean {
        if (length <= 0) return false
        val lowerUrl = originalUrl.lowercase(Locale.US)
        if (lowerUrl.endsWith(".html") || lowerUrl.endsWith(".htm")) return false

        val limit = minOf(length, buffer.size, 512)
        var offset = 0
        if (limit >= 3
            && (buffer[0].toInt() and 0xFF) == 0xEF
            && (buffer[1].toInt() and 0xFF) == 0xBB
            && (buffer[2].toInt() and 0xFF) == 0xBF
        ) {
            offset = 3
        }
        while (offset < limit && (buffer[offset].toInt() and 0xFF) <= 0x20) {
            offset++
        }
        if (offset >= limit) return false

        val snippet = String(buffer, offset, limit - offset, StandardCharsets.US_ASCII).lowercase(Locale.US)
        if (snippet.startsWith("<!doctype html")
            || snippet.startsWith("<html")
            || snippet.startsWith("<head")
            || snippet.startsWith("<title")
            || snippet.startsWith("<body")
            || snippet.startsWith("<script")
        ) {
            return true
        }
        return snippet.startsWith("<!--") && (snippet.contains("<html") || snippet.contains("<!doctype html"))
    }

    @JvmStatic
    @Throws(IOException::class)
    fun executeWithFallback(baseClient: OkHttpClient, originalUrl: String): Response {
        val candidates = candidateUrls(originalUrl)
        var lastException: IOException? = null
        val mirrorClient = baseClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(DEFAULT_STALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        for ((index, targetUrl) in candidates.withIndex()) {
            val isDirect = (targetUrl == originalUrl)
            val client = if (isDirect) baseClient else mirrorClient
            val req = try {
                Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Winlator-Prism/5.0")
                    .build()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Candidate URL invalid ($targetUrl): ${e.message}; falling back")
                markCandidateUnhealthy(targetUrl, originalUrl)
                lastException = IOException("Invalid URL $targetUrl", e)
                continue
            }

            val call = client.newCall(req)
            val timedOut = AtomicBoolean(false)
            val watchdog = if (!isDirect) {
                watchdogExecutor.schedule({
                    timedOut.set(true)
                    call.cancel()
                }, DEFAULT_STALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } else {
                null
            }

            try {
                Log.i(TAG, "Fetch [${index + 1}/${candidates.size}] ${if (isDirect) "DIRECT" else "MIRROR"} -> $targetUrl")
                val resp = call.execute()
                val ct = resp.header("Content-Type")
                val body = resp.body
                if (!resp.isSuccessful || body == null || looksLikeMirrorHtmlError(originalUrl, ct)) {
                    val code = resp.code
                    resp.close()
                    watchdog?.cancel(false)
                    markCandidateUnhealthy(targetUrl, originalUrl)
                    Log.w(TAG, "Candidate rejected (HTTP $code, ct=$ct) for $targetUrl; falling back")
                    lastException = IOException("HTTP $code from $targetUrl")
                    continue
                }

                // Peek initial payload bytes under watchdog to catch 0-byte stalls and disguised HTML pages
                val peekBytes = try {
                    resp.peekBody(512).bytes()
                } catch (peekError: IOException) {
                    resp.close()
                    throw peekError
                } finally {
                    watchdog?.cancel(false)
                }

                if (timedOut.get()) {
                    resp.close()
                    throw IOException("Mirror stalled at 0 bytes for $targetUrl")
                }
                if (looksLikeHtmlInterceptionBody(originalUrl, peekBytes, peekBytes.size)
                    || looksLikeCorruptArchivePayload(originalUrl, peekBytes, peekBytes.size)
                ) {
                    resp.close()
                    markCandidateUnhealthy(targetUrl, originalUrl)
                    Log.w(TAG, "Candidate returned disguised HTML or corrupt archive header ($targetUrl); falling back")
                    lastException = IOException("Mirror returned invalid archive/HTML payload from $targetUrl")
                    continue
                }
                val contentLength = body.contentLength()
                if (peekBytes.isEmpty() && contentLength != 0L) {
                    resp.close()
                    markCandidateUnhealthy(targetUrl, originalUrl)
                    Log.w(TAG, "Candidate returned empty 0-byte body ($targetUrl); falling back")
                    lastException = IOException("Empty response body from $targetUrl")
                    continue
                }

                markCandidateHealthy(targetUrl, originalUrl)
                val via = if (isDirect) "DIRECT" else (Uri.parse(targetUrl).host ?: "MIRROR")
                Log.i(TAG, "Success (${resp.code}) via $via")
                return resp
            } catch (e: IOException) {
                watchdog?.cancel(false)
                markCandidateUnhealthy(targetUrl, originalUrl)
                val msg = if (timedOut.get()) "0-byte stall timeout" else e.message
                Log.w(TAG, "Candidate failed ($targetUrl): $msg; falling back")
                lastException = if (timedOut.get()) IOException("Mirror stalled at 0 bytes ($targetUrl)", e) else e
            }
        }
        throw lastException ?: IOException("All download candidates failed for $originalUrl")
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun openConnectionWithFallback(
        originalUrl: String,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = 45_000,
    ): HttpURLConnection {
        val candidates = candidateUrls(originalUrl)
        var lastException: IOException? = null

        for ((index, targetUrl) in candidates.withIndex()) {
            val isDirect = (targetUrl == originalUrl)
            try {
                Log.i(TAG, "URLConn [${index + 1}/${candidates.size}] ${if (isDirect) "DIRECT" else "MIRROR"} -> $targetUrl")
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = if (isDirect) connectTimeoutMs else minOf(connectTimeoutMs, 10_000)
                    readTimeout = if (isDirect) readTimeoutMs else minOf(readTimeoutMs, DEFAULT_STALL_TIMEOUT_MS.toInt())
                    setRequestProperty("User-Agent", "Winlator-Prism/5.0")
                }
                val code = conn.responseCode
                val ct = conn.contentType
                if (code in 200..299 && !looksLikeMirrorHtmlError(originalUrl, ct)) {
                    markCandidateHealthy(targetUrl, originalUrl)
                    val via = if (isDirect) "DIRECT" else (Uri.parse(targetUrl).host ?: "MIRROR")
                    Log.i(TAG, "URLConn OK ($code) via $via")
                    return conn
                }
                conn.disconnect()
                markCandidateUnhealthy(targetUrl, originalUrl)
                Log.w(TAG, "URLConn rejected (HTTP $code, ct=$ct) for $targetUrl; falling back")
                lastException = IOException("HTTP $code from $targetUrl")
            } catch (e: IOException) {
                markCandidateUnhealthy(targetUrl, originalUrl)
                Log.w(TAG, "URLConn failed ($targetUrl): ${e.message}; falling back")
                lastException = e
            } catch (e: IllegalArgumentException) {
                markCandidateUnhealthy(targetUrl, originalUrl)
                Log.w(TAG, "URLConn URL invalid ($targetUrl): ${e.message}; falling back")
                lastException = IOException("Invalid URL $targetUrl", e)
            }
        }
        throw lastException ?: IOException("All HTTP candidates failed for $originalUrl")
    }

    @JvmStatic
    @JvmOverloads
    fun downloadStringWithFallback(
        originalUrl: String,
        stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ): String? {
        val bytes = downloadCandidatesToBytes(
            originalUrl = originalUrl,
            candidates = candidateUrls(originalUrl),
            stallTimeoutMs = stallTimeoutMs,
            connectTimeoutMs = connectTimeoutMs,
        )
        return bytes?.let { String(it, StandardCharsets.UTF_8) }
    }

    @JvmStatic
    @JvmOverloads
    fun downloadToFileWithFallback(
        originalUrl: String,
        destination: File,
        interruptRef: AtomicBoolean? = null,
        progressCallback: Callback<Int>? = null,
        stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ): Boolean {
        return downloadCandidatesToFile(
            originalUrl = originalUrl,
            candidates = candidateUrls(originalUrl),
            destination = destination,
            interruptRef = interruptRef,
            progressCallback = progressCallback,
            stallTimeoutMs = stallTimeoutMs,
            connectTimeoutMs = connectTimeoutMs,
        )
    }

    @androidx.annotation.VisibleForTesting
    fun downloadCandidatesToBytes(
        originalUrl: String,
        candidates: List<String>,
        stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ): ByteArray? {
        val safeStallMs = stallTimeoutMs.coerceAtLeast(100L)
        for ((index, targetUrl) in candidates.withIndex()) {
            val isDirect = (targetUrl == originalUrl)
            val connRef = AtomicReference<HttpURLConnection?>()
            val streamRef = AtomicReference<InputStream?>()
            val lastProgressMs = AtomicLong(clockMs())
            val stalled = AtomicBoolean(false)
            val done = AtomicBoolean(false)
            val checkPeriodMs = (safeStallMs / 4L).coerceIn(50L, 1_000L)
            val watchdog = watchdogExecutor.scheduleAtFixedRate({
                if (!done.get() && (clockMs() - lastProgressMs.get()) >= safeStallMs) {
                    if (stalled.compareAndSet(false, true)) {
                        runCatching { streamRef.get()?.close() }
                        runCatching { connRef.get()?.disconnect() }
                    }
                }
            }, checkPeriodMs, checkPeriodMs, TimeUnit.MILLISECONDS)

            try {
                Log.i(TAG, "GetString [${index + 1}/${candidates.size}] ${if (isDirect) "DIRECT" else "MIRROR"} -> $targetUrl")
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = if (isDirect) connectTimeoutMs else minOf(connectTimeoutMs, 10_000)
                    readTimeout = safeStallMs.toInt().coerceAtLeast(200)
                    setRequestProperty("User-Agent", "Winlator-Prism/5.0")
                }
                connRef.set(conn)
                val code = conn.responseCode
                val ct = conn.contentType
                if (code !in 200..299 || looksLikeMirrorHtmlError(originalUrl, ct)) {
                    throw IOException("HTTP $code (ct=$ct) from $targetUrl")
                }
                val expectedLength = conn.contentLengthLong
                val out = ByteArrayOutputStream()
                val rawStream = conn.inputStream
                streamRef.set(rawStream)
                BufferedInputStream(rawStream, 8192).use { input ->
                    val buffer = ByteArray(8192)
                    var firstChunkChecked = false
                    var totalRead = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (read == 0) continue
                        lastProgressMs.set(clockMs())
                        if (!firstChunkChecked) {
                            firstChunkChecked = true
                            if (looksLikeHtmlInterceptionBody(originalUrl, buffer, read)) {
                                throw IOException("Mirror returned HTML interception page from $targetUrl")
                            }
                        }
                        out.write(buffer, 0, read)
                        totalRead += read
                    }
                    if (stalled.get()) throw IOException("Download stalled for ${safeStallMs}ms")
                    if (expectedLength > 0L && totalRead != expectedLength) {
                        throw IOException("Incomplete download ($totalRead / $expectedLength bytes)")
                    }
                    if (totalRead == 0L && expectedLength != 0L) {
                        throw IOException("Empty 0-byte response from $targetUrl")
                    }
                }
                done.set(true)
                markCandidateHealthy(targetUrl, originalUrl)
                return out.toByteArray()
            } catch (e: Exception) {
                done.set(true)
                markCandidateUnhealthy(targetUrl, originalUrl)
                val reason = if (stalled.get()) "0-byte stall watchdog (${safeStallMs}ms)" else e.message
                Log.w(TAG, "GetString failed ($targetUrl): $reason; rotating")
            } finally {
                done.set(true)
                watchdog.cancel(false)
                runCatching { streamRef.get()?.close() }
                runCatching { connRef.get()?.disconnect() }
            }
        }
        return null
    }

    @androidx.annotation.VisibleForTesting
    fun downloadCandidatesToFile(
        originalUrl: String,
        candidates: List<String>,
        destination: File,
        interruptRef: AtomicBoolean? = null,
        progressCallback: Callback<Int>? = null,
        stallTimeoutMs: Long = DEFAULT_STALL_TIMEOUT_MS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ): Boolean {
        val safeStallMs = stallTimeoutMs.coerceAtLeast(100L)
        destination.parentFile?.mkdirs()
        val tempFile = File(destination.parentFile, "${destination.name}.part")

        for ((index, targetUrl) in candidates.withIndex()) {
            if (interruptRef?.get() == true) {
                tempFile.delete()
                return false
            }
            if (tempFile.exists()) tempFile.delete()

            val isDirect = (targetUrl == originalUrl)
            val connRef = AtomicReference<HttpURLConnection?>()
            val streamRef = AtomicReference<InputStream?>()
            val lastProgressMs = AtomicLong(clockMs())
            val stalled = AtomicBoolean(false)
            val done = AtomicBoolean(false)
            val checkPeriodMs = (safeStallMs / 4L).coerceIn(50L, 1_000L)
            val watchdog = watchdogExecutor.scheduleAtFixedRate({
                if (done.get()) return@scheduleAtFixedRate
                if (interruptRef?.get() == true) {
                    runCatching { streamRef.get()?.close() }
                    runCatching { connRef.get()?.disconnect() }
                    return@scheduleAtFixedRate
                }
                if ((clockMs() - lastProgressMs.get()) >= safeStallMs) {
                    if (stalled.compareAndSet(false, true)) {
                        Log.w(TAG, "Watchdog aborting stalled download (${safeStallMs}ms with 0 bytes): $targetUrl")
                        runCatching { streamRef.get()?.close() }
                        runCatching { connRef.get()?.disconnect() }
                    }
                }
            }, checkPeriodMs, checkPeriodMs, TimeUnit.MILLISECONDS)

            try {
                Log.i(TAG, "Download [${index + 1}/${candidates.size}] ${if (isDirect) "DIRECT" else "MIRROR"} -> $targetUrl")
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = if (isDirect) connectTimeoutMs else minOf(connectTimeoutMs, 10_000)
                    readTimeout = safeStallMs.toInt().coerceAtLeast(200)
                    setRequestProperty("User-Agent", "Winlator-Prism/5.0")
                }
                connRef.set(conn)
                val code = conn.responseCode
                val ct = conn.contentType
                if (code !in 200..299 || looksLikeMirrorHtmlError(originalUrl, ct)) {
                    throw IOException("HTTP $code (ct=$ct) from $targetUrl")
                }

                val contentLength = conn.contentLengthLong
                val rawStream = conn.inputStream
                streamRef.set(rawStream)
                var totalRead = 0L
                var lastReportedProgress = -1

                BufferedInputStream(rawStream, StreamUtils.BUFFER_SIZE).use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(8192)
                        var firstChunkChecked = false
                        while (true) {
                            if (interruptRef?.get() == true) break
                            val bytesRead = input.read(buffer)
                            if (bytesRead == -1) break
                            if (bytesRead == 0) continue
                            lastProgressMs.set(clockMs())
                            if (!firstChunkChecked) {
                                firstChunkChecked = true
                                if (looksLikeHtmlInterceptionBody(originalUrl, buffer, bytesRead)
                                    || looksLikeCorruptArchivePayload(originalUrl, buffer, bytesRead)
                                ) {
                                    throw IOException("Mirror returned invalid archive/HTML payload from $targetUrl")
                                }
                            }
                            output.write(buffer, 0, bytesRead)
                            totalRead += bytesRead
                            if (progressCallback != null && contentLength > 0L) {
                                val progress = ((totalRead * 100L) / contentLength).toInt().coerceIn(0, 100)
                                if (progress != lastReportedProgress) {
                                    lastReportedProgress = progress
                                    progressCallback.call(progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (interruptRef?.get() == true) {
                    tempFile.delete()
                    return false
                }
                if (stalled.get()) {
                    throw IOException("Download stalled with 0 bytes for ${safeStallMs}ms")
                }
                if (contentLength > 0L && totalRead != contentLength) {
                    throw IOException("Incomplete download ($totalRead / $contentLength bytes)")
                }
                if (totalRead == 0L && contentLength != 0L) {
                    throw IOException("Empty 0-byte response from $targetUrl")
                }

                replaceDestinationFile(tempFile, destination)
                done.set(true)
                markCandidateHealthy(targetUrl, originalUrl)
                if (progressCallback != null && lastReportedProgress < 100) {
                    progressCallback.call(100)
                }
                return true
            } catch (e: Exception) {
                done.set(true)
                tempFile.delete()
                if (interruptRef?.get() == true) {
                    return false
                }
                markCandidateUnhealthy(targetUrl, originalUrl)
                val reason = if (stalled.get()) "0-byte stall watchdog (${safeStallMs}ms)" else e.message
                Log.w(TAG, "Download attempt failed ($targetUrl): $reason; rotating to next candidate")
                if (index + 1 < candidates.size) {
                    progressCallback?.call(0)
                }
            } finally {
                done.set(true)
                watchdog.cancel(false)
                runCatching { streamRef.get()?.close() }
                runCatching { connRef.get()?.disconnect() }
            }
        }

        tempFile.delete()
        return false
    }

    private fun replaceDestinationFile(tempFile: File, destination: File) {
        try {
            Files.move(tempFile.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {
            if (destination.exists()) destination.delete()
            if (!tempFile.renameTo(destination)) {
                FileOutputStream(destination).use { out ->
                    tempFile.inputStream().use { input -> input.copyTo(out) }
                }
                tempFile.delete()
            }
        }
    }

    fun probeAllNodes(directLabel: String): List<ProbeResult> {
        clearUnhealthyNodes()
        val probeClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        val targets = ArrayList<Triple<String, String, String>>()
        for (node in BUILTIN_NODES) {
            targets.add(Triple(node.id, node.label, node.prefix))
        }
        val custom = normalizePrefix(getCustomPrefix())
        if (custom.isNotEmpty()) {
            targets.add(Triple(MODE_CUSTOM, custom.removePrefix("https://").removePrefix("http://").trimEnd('/'), custom))
        }
        targets.add(Triple("direct", directLabel, ""))

        val results = targets.map { (id, label, prefix) ->
            val url = if (prefix.isEmpty()) PROBE_URL else prefix + PROBE_URL
            val t0 = System.nanoTime()
            try {
                val req = Request.Builder().url(url).header("User-Agent", "Winlator-Prism/5.0").build()
                probeClient.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    val ok = resp.isSuccessful && bodyStr.contains("GNU GENERAL PUBLIC LICENSE")
                    val ms = (System.nanoTime() - t0) / 1_000_000L
                    Log.i(TAG, "Probe [$label]: ok=$ok code=${resp.code} latency=${ms}ms")
                    if (prefix.isNotEmpty()) {
                        if (ok) unhealthyUntilMs.remove(prefix) else unhealthyUntilMs[prefix] = clockMs() + UNHEALTHY_COOLDOWN_MS
                    }
                    ProbeResult(id, label, prefix, ok, ms)
                }
            } catch (e: Exception) {
                val ms = (System.nanoTime() - t0) / 1_000_000L
                Log.w(TAG, "Probe [$label] failed (${ms}ms): ${e.message}")
                if (prefix.isNotEmpty()) {
                    unhealthyUntilMs[prefix] = clockMs() + UNHEALTHY_COOLDOWN_MS
                }
                ProbeResult(id, label, prefix, false, ms)
            }
        }

        // Remember fastest working built-in node for smart auto mode
        results.filter { it.ok && BUILTIN_NODES.any { b -> b.id == it.id } }
            .minByOrNull { it.latencyMs }
            ?.let { setPreferredNodeId(it.id) }

        return results
    }
}

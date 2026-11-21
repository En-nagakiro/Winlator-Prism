package com.winlator.cmod.core

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * China GitHub Mirror Accelerator with automatic fallback to direct GitHub.
 *
 * Targets GitHub file/release/raw endpoints only (Proton packages, Turnip/Adrenotools
 * drivers, Box64/FEXCore/DXVK/VKD3D contents). Never intercepts Steam/GOG/itch.io CDNs
 * or GitHub REST API JSON calls (api.github.com).
 */
object GitHubMirrorManager {
    private const val TAG = "GitHubMirror"
    private const val PREFS_NAME = "leopard_mirror_prefs"
    private const val KEY_ENABLED = "mirror_enabled"
    private const val KEY_MODE = "mirror_mode"
    private const val KEY_CUSTOM_PREFIX = "mirror_custom_prefix"
    private const val KEY_FASTEST_NODE = "mirror_fastest_node"

    const val MODE_AUTO = "auto"
    const val MODE_CUSTOM = "custom"
    private const val PROBE_URL = "https://raw.githubusercontent.com/StevenMXZ/Winlator-Ludashi/5.0/LICENSE"

    data class MirrorNode(val id: String, val label: String, val prefix: String)
    data class ProbeResult(val id: String, val label: String, val prefix: String, val ok: Boolean, val latencyMs: Long)

    @JvmField
    val BUILTIN_NODES: List<MirrorNode> = listOf(
        MirrorNode("gh-proxy-org", "gh-proxy.org", "https://gh-proxy.org/"),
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

    @JvmStatic
    fun activeNodeLabel(): String {
        val mode = getMode()
        if (mode == MODE_CUSTOM) {
            val custom = getCustomPrefix()
            return if (custom.isNotEmpty()) custom.removePrefix("https://").removePrefix("http://").trimEnd('/') else "custom"
        }
        val explicit = BUILTIN_NODES.firstOrNull { it.id == mode }
        if (explicit != null) return explicit.label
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
        val candidates = LinkedHashSet<String>()
        val mode = getMode()

        when (mode) {
            MODE_CUSTOM -> {
                val custom = normalizePrefix(getCustomPrefix())
                if (custom.isNotEmpty()) {
                    candidates.add(custom + originalUrl)
                }
                // Secondary built-in fallback before direct GitHub
                for (node in orderedBuiltinNodes()) {
                    candidates.add(node.prefix + originalUrl)
                }
            }
            MODE_AUTO -> {
                for (node in orderedBuiltinNodes()) {
                    candidates.add(node.prefix + originalUrl)
                }
            }
            else -> {
                val chosen = BUILTIN_NODES.firstOrNull { it.id == mode }
                if (chosen != null) candidates.add(chosen.prefix + originalUrl)
                for (node in orderedBuiltinNodes()) {
                    candidates.add(node.prefix + originalUrl)
                }
            }
        }
        // Always guarantee direct GitHub as final fallback
        candidates.add(originalUrl)
        return candidates.toList()
    }

    private fun orderedBuiltinNodes(): List<MirrorNode> {
        val preferred = getPreferredNodeId()
        val first = BUILTIN_NODES.filter { it.id == preferred }
        val rest = BUILTIN_NODES.filter { it.id != preferred }
        return first + rest
    }

    private fun looksLikeMirrorHtmlError(originalUrl: String, contentType: String?): Boolean {
        if (contentType == null) return false
        val ct = contentType.lowercase(Locale.US)
        if (!ct.contains("text/html")) return false
        val lower = originalUrl.lowercase(Locale.US)
        return !(lower.endsWith(".html") || lower.endsWith(".htm"))
    }

    @JvmStatic
    @Throws(IOException::class)
    fun executeWithFallback(baseClient: OkHttpClient, originalUrl: String): Response {
        val candidates = candidateUrls(originalUrl)
        var lastException: IOException? = null
        val mirrorClient = baseClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        for ((index, targetUrl) in candidates.withIndex()) {
            val isDirect = (targetUrl == originalUrl)
            val client = if (isDirect) baseClient else mirrorClient
            try {
                Log.i(TAG, "Fetch [${index + 1}/${candidates.size}] ${if (isDirect) "DIRECT" else "MIRROR"} -> $targetUrl")
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Winlator-Leopard/5.0")
                    .build()
                val resp = client.newCall(req).execute()
                val ct = resp.header("Content-Type")
                if (resp.isSuccessful && resp.body != null && !looksLikeMirrorHtmlError(originalUrl, ct)) {
                    val via = if (isDirect) "DIRECT" else (Uri.parse(targetUrl).host ?: "MIRROR")
                    Log.i(TAG, "Success (${resp.code}) via $via")
                    return resp
                }
                val code = resp.code
                resp.close()
                Log.w(TAG, "Candidate rejected (HTTP $code, ct=$ct) for $targetUrl; falling back")
                lastException = IOException("HTTP $code from $targetUrl")
            } catch (e: IOException) {
                Log.w(TAG, "Candidate failed ($targetUrl): ${e.message}; falling back")
                lastException = e
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Candidate URL invalid ($targetUrl): ${e.message}; falling back")
                lastException = IOException("Invalid URL $targetUrl", e)
            }
        }
        throw lastException ?: IOException("All download candidates failed for $originalUrl")
    }

    @JvmStatic
    @Throws(IOException::class)
    fun openConnectionWithFallback(
        originalUrl: String,
        connectTimeoutMs: Int = 12_000,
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
                    readTimeout = readTimeoutMs
                    setRequestProperty("User-Agent", "Winlator-Leopard/5.0")
                }
                val code = conn.responseCode
                val ct = conn.contentType
                if (code in 200..299 && !looksLikeMirrorHtmlError(originalUrl, ct)) {
                    val via = if (isDirect) "DIRECT" else (Uri.parse(targetUrl).host ?: "MIRROR")
                    Log.i(TAG, "URLConn OK ($code) via $via")
                    return conn
                }
                conn.disconnect()
                Log.w(TAG, "URLConn rejected (HTTP $code, ct=$ct) for $targetUrl; falling back")
                lastException = IOException("HTTP $code from $targetUrl")
            } catch (e: IOException) {
                Log.w(TAG, "URLConn failed ($targetUrl): ${e.message}; falling back")
                lastException = e
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "URLConn URL invalid ($targetUrl): ${e.message}; falling back")
                lastException = IOException("Invalid URL $targetUrl", e)
            }
        }
        throw lastException ?: IOException("All HTTP candidates failed for $originalUrl")
    }

    fun probeAllNodes(directLabel: String): List<ProbeResult> {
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
                val req = Request.Builder().url(url).header("User-Agent", "Winlator-Leopard/5.0").build()
                probeClient.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    val ok = resp.isSuccessful && bodyStr.contains("GNU GENERAL PUBLIC LICENSE")
                    val ms = (System.nanoTime() - t0) / 1_000_000L
                    Log.i(TAG, "Probe [$label]: ok=$ok code=${resp.code} latency=${ms}ms")
                    ProbeResult(id, label, prefix, ok, ms)
                }
            } catch (e: Exception) {
                val ms = (System.nanoTime() - t0) / 1_000_000L
                Log.w(TAG, "Probe [$label] failed (${ms}ms): ${e.message}")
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

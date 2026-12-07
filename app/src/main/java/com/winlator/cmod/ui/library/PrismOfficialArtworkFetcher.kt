package com.winlator.cmod.ui.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.preference.PreferenceManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.steam.SteamArtwork
import com.winlator.cmod.steam.SteamStoreAssets
import com.winlator.cmod.ui.report.MatchReason
import com.winlator.cmod.ui.report.PrismGamePresets
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Official-first game artwork resolver and downloader:
 * 1. Resolves official Steam AppID cleanly:
 *    - Explicit shortcut extra `steamAppId`
 *    - Local `steam_appid.txt` next to the game executable (ignoring Valve test AppID 480)
 *    - Offline `PrismGamePresets` catalog match (high-confidence exact title / exe / folder match)
 *    - Persisted AppID lookup cache (with 7-day negative TTL)
 *    - Official Steam Store Search API (`store.steampowered.com/api/storesearch`) with CJK/EN support
 * 2. Resolves official Steam assets (both hashed 2024+ CDN paths via `IStoreBrowseService/GetItems/v1`
 *    and standard unhashed filenames) across multi-CDN fallback hosts (`shared.fastly.steamstatic.com`,
 *    `shared.steamstatic.com`, `shared.akamai.steamstatic.com`, `cdn.cloudflare.steamstatic.com`,
 *    `cdn.akamai.steamstatic.com`) with short timeouts, 404 fast-advance, and per-host failure cooldown.
 * 3. Tracks schema-versioned provenance in SharedPreferences (`prism_artwork_cache_v2`) so pre-existing
 *    auto-downloaded community SteamGridDB fan-art refreshes once to official artwork on upgrade while
 *    strictly preserving custom user artwork and never re-downloading in an infinite loop.
 */
object PrismOfficialArtworkFetcher {
    private const val TAG = "PrismOfficialArtwork"
    internal const val PREFS_NAME = "prism_artwork_cache_v2"
    internal const val CACHE_SCHEMA_VERSION = 2
    private const val CACHE_SCHEMA_NETWORK_FALLBACK = 1

    const val SOURCE_OFFICIAL_STEAM = "official_steam"
    const val SOURCE_OFFICIAL_GOG = "official_gog"
    const val SOURCE_STEAMGRID_FALLBACK = "steamgrid_fallback"
    const val SOURCE_STEAMGRID_NETWORK_FALLBACK = "steamgrid_network_fallback"
    const val SOURCE_STEAMGRID_PRESERVED = "steamgrid_preserved"
    const val SOURCE_THEGAMESDB_FALLBACK = "thegamesdb_fallback"

    private const val MAX_SAVED_WIDTH_PX = 1920
    private const val MIN_VALID_ARTWORK_DIM_PX = 100
    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
    private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val HOST_COOLDOWN_MS = 60_000L
    private const val NEGATIVE_APPID_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val SPACEWAR_TEST_APP_ID = 480
    private const val USER_AGENT = "WinlatorPrism/5.0"

    enum class ArtworkKind(val key: String) {
        COVER("cover"),
        BANNER("banner")
    }

    enum class OfficialFetchOutcome {
        DOWNLOADED_OFFICIAL,
        NO_OFFICIAL_FOUND,
        NETWORK_ERROR
    }

    internal data class HttpResult(
        val code: Int,
        val bytes: ByteArray? = null,
        val transportError: Boolean = false
    )

    internal sealed class AppIdLookupResult {
        data class Found(val appId: Int) : AppIdLookupResult()
        data object NotFound : AppIdLookupResult()
        data object NetworkError : AppIdLookupResult()
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4500, TimeUnit.MILLISECONDS)
            .readTimeout(7500, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // Injectable transport for unit tests; defaults to OkHttp with bounded reads and short timeouts.
    @Volatile
    internal var httpFetcher: (String, Int) -> HttpResult = ::defaultHttpGet

    @Volatile
    internal var nowMillisProvider: () -> Long = System::currentTimeMillis

    private val sessionChecked = ConcurrentHashMap.newKeySet<String>()
    private val hostCooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val storeAssetsCache = ConcurrentHashMap<Int, SteamStoreAssets>()
    private val appIdMemoryCache = ConcurrentHashMap<String, Int>()

    private val CJK_REGEX = Regex("""[\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF]""")
    private val BRACKET_NOISE_REGEX = Regex(
        """[\[\(【（][^\]\)】）]*(?:repack|fitgirl|dodi|gog|steam|build|ver\.?|v\d|portable|codex|rune|tenoke|plaza|flt|elamigos|x64|x86|win64|win32|cracked|中文|汉化|免安装|硬盘|完整|绿色|学习|破解|整合)[^\]\)】）]*[\]\)】）]""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_VERSION_REGEX = Regex("""(?:\s+|^)(?:v|ver\.?|version|build)\s*\d+(?:[._-]\d+)*[a-z]?\b""", RegexOption.IGNORE_CASE)
    private val NOISE_TOKEN_REGEX = Regex(
        """(?i)(?:\b(?:repack|fitgirl|dodi|codex|rune|tenoke|plaza|elamigos|portable|win64|win32|x64|x86|shipping|early\s+access)\b|免安装中文版|免安装版|汉化硬盘版|简体中文版|繁体中文版|中文版|汉化版|硬盘版|完整版|绿色版|学习版|破解版|整合版)"""
    )
    private val NORMALIZE_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}]+""")
    private val NON_GAME_EXTRA_REGEX = Regex(
        """(?i)(?:\b(?:soundtrack|original\s+score|ost|artbook|art\s+book|demo|playtest|free\s+trial|dedicated\s+server|season\s+pass|expansion\s+pass|wallpaper|sdk|editor)\b|原声带|原声集|试玩版|试玩|演示版|测试版|美术集|设定集)"""
    )
    private val GENERIC_FOLDERS = setOf(
        "bin", "bin32", "bin64", "binaries", "win32", "win64", "x64", "x86",
        "game", "games", "download", "downloads", "winlator", "desktop",
        "program files", "program files (x86)", "drive_c", "steamapps", "common",
        "pc游戏", "游戏", "quarkdownload", "baidunetdiskdownload", "users", "public"
    )

    internal fun resetCachesForTest() {
        sessionChecked.clear()
        hostCooldownUntilMs.clear()
        storeAssetsCache.clear()
        appIdMemoryCache.clear()
        httpFetcher = ::defaultHttpGet
        nowMillisProvider = System::currentTimeMillis
    }

    @JvmStatic
    fun isAutoDownloadEnabled(context: Context?): Boolean {
        if (context == null) return false
        return runCatching {
            PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
                .getBoolean("auto_download_game_artwork", true)
        }.getOrDefault(true)
    }

    private fun slotKey(kind: ArtworkKind, cacheKey: String): String = "${kind.key}:$cacheKey"

    private fun sessionKey(slot: String, fileExists: Boolean): String = "$slot|$fileExists"

    /**
     * Decides whether a shortcut cover/banner needs downloading or a one-time upgrade from
     * legacy community artwork to official storefront artwork.
     *
     * Guarantees:
     * - Never touches or triggers work when user-selected custom artwork (`*.user.png`) exists.
     * - Once an artwork slot is recorded at [CACHE_SCHEMA_VERSION] with an existing file, returns false
     *   permanently (no infinite re-downloads on launch, and preserves manually placed covers).
     * - Within a single process session, never retries the same slot in a loop.
     */
    @JvmStatic
    fun shouldFetchOrUpgrade(
        context: Context?,
        kind: ArtworkKind,
        cacheKey: String?,
        destFile: File?,
        userArtworkFile: File?
    ): Boolean {
        if (context == null || cacheKey.isNullOrBlank() || destFile == null) return false
        if (!isAutoDownloadEnabled(context)) return false
        if (userArtworkFile != null && userArtworkFile.isFile && userArtworkFile.length() > 0L) return false

        val exists = destFile.isFile && destFile.length() > 0L
        val slot = slotKey(kind, cacheKey)
        if (sessionChecked.contains(sessionKey(slot, exists))) return false
        if (!exists) return true

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val version = prefs.getInt("ver:$slot", 0)
        return version < CACHE_SCHEMA_VERSION
    }

    /**
     * Checks whether a cached Steam library image (`cacheDir/steam-art/<appId>-<kind>.jpg`) needs
     * initial download or one-time upgrade from a legacy 460x215 `header.jpg` banner to `library_hero`.
     */
    @JvmStatic
    fun shouldFetchOrUpgradeSteamCache(
        context: Context?,
        appId: Int,
        isBanner: Boolean,
        target: File
    ): Boolean {
        if (context == null || appId <= 0) return false
        val kind = if (isBanner) ArtworkKind.BANNER else ArtworkKind.COVER
        val slot = "steam_${kind.key}:$appId"
        val exists = target.isFile && target.length() > 0L
        if (sessionChecked.contains(sessionKey(slot, exists))) return false
        if (!exists) return true
        if (!isBanner) return false

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt("ver:$slot", 0) >= CACHE_SCHEMA_VERSION) return false

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(target.path, bounds)
        val isLegacyHeader = bounds.outWidth == 460 && bounds.outHeight == 215
        if (!isLegacyHeader) {
            prefs.edit()
                .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
                .putString("src:$slot", SOURCE_OFFICIAL_STEAM)
                .apply()
            sessionChecked.add(sessionKey(slot, true))
            return false
        }
        return true
    }

    @JvmStatic
    @JvmOverloads
    fun markOfficialSaved(
        context: Context?,
        kind: ArtworkKind,
        cacheKey: String?,
        destFile: File?,
        sourceTag: String = SOURCE_OFFICIAL_STEAM
    ) {
        if (context == null || cacheKey.isNullOrBlank()) return
        val slot = slotKey(kind, cacheKey)
        val exists = destFile != null && destFile.isFile && destFile.length() > 0L
        sessionChecked.add(sessionKey(slot, exists))
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
            .putString("src:$slot", sourceTag)
        if (exists && destFile != null) {
            editor.putString("sig:$slot", "${destFile.lastModified()}:${destFile.length()}")
        }
        editor.apply()
    }

    @JvmStatic
    fun markPreserved(
        context: Context?,
        kind: ArtworkKind,
        cacheKey: String?,
        destFile: File?
    ) {
        if (context == null || cacheKey.isNullOrBlank()) return
        val slot = slotKey(kind, cacheKey)
        val exists = destFile != null && destFile.isFile && destFile.length() > 0L
        sessionChecked.add(sessionKey(slot, exists))
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
            .putString("src:$slot", SOURCE_STEAMGRID_PRESERVED)
        if (exists && destFile != null) {
            editor.putString("sig:$slot", "${destFile.lastModified()}:${destFile.length()}")
        }
        editor.apply()
    }

    @JvmStatic
    @JvmOverloads
    fun markFallbackSaved(
        context: Context?,
        kind: ArtworkKind,
        cacheKey: String?,
        destFile: File?,
        definitiveNoOfficial: Boolean,
        sourceTag: String = SOURCE_STEAMGRID_FALLBACK
    ) {
        if (context == null || cacheKey.isNullOrBlank()) return
        val slot = slotKey(kind, cacheKey)
        val exists = destFile != null && destFile.isFile && destFile.length() > 0L
        sessionChecked.add(sessionKey(slot, exists))
        val schemaVersion = if (definitiveNoOfficial) CACHE_SCHEMA_VERSION else CACHE_SCHEMA_NETWORK_FALLBACK
        val effectiveSource = if (definitiveNoOfficial) sourceTag else SOURCE_STEAMGRID_NETWORK_FALLBACK
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("ver:$slot", schemaVersion)
            .putString("src:$slot", effectiveSource)
        if (exists && destFile != null) {
            editor.putString("sig:$slot", "${destFile.lastModified()}:${destFile.length()}")
        }
        editor.apply()
    }

    @JvmStatic
    fun markSessionChecked(kind: ArtworkKind, cacheKey: String?, destFile: File?) {
        if (cacheKey.isNullOrBlank()) return
        val exists = destFile != null && destFile.isFile && destFile.length() > 0L
        sessionChecked.add(sessionKey(slotKey(kind, cacheKey), exists))
    }

    /**
     * Fetches official artwork for a local [Shortcut] (portrait cover or landscape hero backdrop)
     * and atomically saves it as a PNG to [destFile].
     *
     * Must be invoked on a background worker thread.
     */
    @JvmStatic
    @JvmOverloads
    fun fetchOfficialArtwork(
        context: Context,
        shortcut: Shortcut?,
        kind: ArtworkKind,
        cacheKey: String,
        destFile: File,
        resolvedExeFile: File? = null
    ): OfficialFetchOutcome {
        if (shortcut == null) return OfficialFetchOutcome.NO_OFFICIAL_FOUND
        val appContext = context.applicationContext
        val explicitSteamId = shortcut.getExtra("steamAppId").trim().toIntOrNull()?.takeIf(::isValidSteamAppId)
        val gogGameId = shortcut.getExtra("gogGameId").trim().takeIf { it.isNotEmpty() }

        // If the shortcut explicitly belongs to GOG and already has official GOG cached artwork, reuse it first
        // when no explicit Steam AppID is present.
        if (explicitSteamId == null && gogGameId != null) {
            val gogArt = File(appContext.cacheDir, "gog-art/$gogGameId.jpg")
            if (gogArt.isFile && gogArt.length() > 0L && copyBitmapAsPngAtomic(gogArt, destFile)) {
                markOfficialSaved(appContext, kind, cacheKey, destFile, SOURCE_OFFICIAL_GOG)
                return OfficialFetchOutcome.DOWNLOADED_OFFICIAL
            }
        }

        val outcome = fetchOfficialArtworkByMetadata(
            context = appContext,
            gameTitle = shortcut.name,
            exePath = shortcut.path,
            explicitSteamAppId = explicitSteamId,
            resolvedExeFile = resolvedExeFile,
            kind = kind,
            cacheKey = cacheKey,
            destFile = destFile
        )
        return outcome
    }

    /**
     * Fetches official artwork using raw title / executable path metadata (used by PreloaderDialog
     * and BigPictureActivity where a Shortcut or only launch Intent extras may be available).
     */
    @JvmStatic
    fun fetchOfficialArtworkByMetadata(
        context: Context,
        gameTitle: String?,
        exePath: String?,
        explicitSteamAppId: Int? = null,
        resolvedExeFile: File? = null,
        kind: ArtworkKind,
        cacheKey: String,
        destFile: File
    ): OfficialFetchOutcome {
        val appContext = context.applicationContext
        val lookup = resolveSteamAppId(
            context = appContext,
            gameTitle = gameTitle,
            exePath = exePath,
            explicitSteamAppId = explicitSteamAppId,
            resolvedExeFile = resolvedExeFile
        )
        return when (lookup) {
            is AppIdLookupResult.Found -> {
                val downloadOutcome = downloadOfficialSteamArtworkToPng(lookup.appId, kind, destFile)
                if (downloadOutcome == OfficialFetchOutcome.DOWNLOADED_OFFICIAL) {
                    markOfficialSaved(appContext, kind, cacheKey, destFile, SOURCE_OFFICIAL_STEAM)
                }
                downloadOutcome
            }
            AppIdLookupResult.NotFound -> OfficialFetchOutcome.NO_OFFICIAL_FOUND
            AppIdLookupResult.NetworkError -> OfficialFetchOutcome.NETWORK_ERROR
        }
    }

    /**
     * Downloads official Steam artwork directly to a Steam library cache `.jpg` file
     * (`cacheDir/steam-art/<appId>-cover.jpg` or `<appId>-banner.jpg`) using the full
     * official asset chain (including hashed 2024+ assets via `GetItems`) and multi-CDN fallback.
     */
    @JvmStatic
    fun downloadSteamLibraryArtwork(
        context: Context,
        appId: Int,
        isBanner: Boolean,
        destFile: File
    ): OfficialFetchOutcome {
        if (appId <= 0) return OfficialFetchOutcome.NO_OFFICIAL_FOUND
        val appContext = context.applicationContext
        val kind = if (isBanner) ArtworkKind.BANNER else ArtworkKind.COVER
        val slot = "steam_${kind.key}:$appId"
        val existed = destFile.isFile && destFile.length() > 0L

        val dynamicAssets = fetchStoreAssetsMetadata(appId)
        val assetPaths = if (isBanner) {
            SteamArtwork.landscapeAssetPaths(dynamicAssets)
        } else {
            SteamArtwork.portraitAssetPaths(dynamicAssets)
        }

        // When upgrading an existing legacy 460x215 Steam banner, don't bother downloading header.jpg over itself.
        val filteredPaths = if (isBanner && existed) {
            assetPaths.filterNot { it.equals("header.jpg", ignoreCase = true) || it.endsWith("/header.jpg", ignoreCase = true) }
        } else {
            assetPaths
        }

        val outcome = downloadFirstValidAsset(appId, filteredPaths) { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth < MIN_VALID_ARTWORK_DIM_PX || bounds.outHeight < MIN_VALID_ARTWORK_DIM_PX) {
                return@downloadFirstValidAsset false
            }
            writeBytesAtomic(bytes, destFile)
        }

        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        when (outcome) {
            OfficialFetchOutcome.DOWNLOADED_OFFICIAL -> {
                prefs.edit()
                    .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
                    .putString("src:$slot", SOURCE_OFFICIAL_STEAM)
                    .apply()
                sessionChecked.add(sessionKey(slot, true))
            }
            OfficialFetchOutcome.NO_OFFICIAL_FOUND -> {
                if (existed) {
                    prefs.edit()
                        .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
                        .putString("src:$slot", SOURCE_OFFICIAL_STEAM)
                        .apply()
                }
                sessionChecked.add(sessionKey(slot, existed))
            }
            OfficialFetchOutcome.NETWORK_ERROR -> {
                sessionChecked.add(sessionKey(slot, existed))
            }
        }
        return outcome
    }

    /**
     * Loads an official Steam Bitmap directly in memory (used as fallback in GameDetailComposeHost
     * when local cached Steam artwork is not yet on disk).
     */
    @JvmStatic
    fun loadOfficialSteamBitmap(appId: Int, landscape: Boolean): Bitmap? {
        if (appId <= 0) return null
        val dynamicAssets = fetchStoreAssetsMetadata(appId)
        val assetPaths = if (landscape) {
            SteamArtwork.landscapeAssetPaths(dynamicAssets)
        } else {
            SteamArtwork.portraitAssetPaths(dynamicAssets)
        }
        var decoded: Bitmap? = null
        downloadFirstValidAsset(appId, assetPaths) { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth < MIN_VALID_ARTWORK_DIM_PX || bounds.outHeight < MIN_VALID_ARTWORK_DIM_PX) {
                return@downloadFirstValidAsset false
            }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_SAVED_WIDTH_PX) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (bmp != null && bmp.width >= MIN_VALID_ARTWORK_DIM_PX && bmp.height >= MIN_VALID_ARTWORK_DIM_PX) {
                decoded = bmp
                true
            } else {
                bmp?.recycle()
                false
            }
        }
        return decoded
    }

    internal fun downloadOfficialSteamArtworkToPng(
        appId: Int,
        kind: ArtworkKind,
        destFile: File
    ): OfficialFetchOutcome {
        if (!isValidSteamAppId(appId)) return OfficialFetchOutcome.NO_OFFICIAL_FOUND
        val dynamicAssets = fetchStoreAssetsMetadata(appId)
        val assetPaths = if (kind == ArtworkKind.BANNER) {
            SteamArtwork.landscapeAssetPaths(dynamicAssets)
        } else {
            SteamArtwork.portraitAssetPaths(dynamicAssets)
        }
        return downloadFirstValidAsset(appId, assetPaths) { bytes ->
            saveDecodedBytesAsPngAtomic(bytes, destFile)
        }
    }

    private fun downloadFirstValidAsset(
        appId: Int,
        assetPaths: List<String>,
        consumer: (ByteArray) -> Boolean
    ): OfficialFetchOutcome {
        var anyHostResponded = false
        var anyTransportError = false

        for (relativePath in assetPaths) {
            val urls = SteamArtwork.cdnUrlsForAsset(appId, relativePath)
            if (urls.isEmpty()) continue

            val orderedUrls = prioritizeHealthyHosts(urls)
            for (url in orderedUrls) {
                val host = extractHost(url)
                val result = httpFetcher(url, MAX_IMAGE_BYTES)
                if (result.transportError) {
                    anyTransportError = true
                    if (host != null) {
                        hostCooldownUntilMs[host] = nowMillisProvider() + HOST_COOLDOWN_MS
                    }
                    continue
                }
                // Host answered cleanly; clear any stale cooldown.
                if (host != null) hostCooldownUntilMs.remove(host)
                anyHostResponded = true

                if (result.code in 200..299 && result.bytes != null && result.bytes.isNotEmpty()) {
                    if (consumer(result.bytes)) {
                        Log.d(TAG, "Official Steam artwork fetched: appId=$appId asset=$relativePath host=$host")
                        return OfficialFetchOutcome.DOWNLOADED_OFFICIAL
                    }
                    // Corrupt/too-small payload for this asset; advance to next asset candidate.
                    break
                }
                if (result.code == 404 || result.code == 403 || result.code == 410) {
                    // Asset does not exist for this AppID; move immediately to next filename without retrying other mirrors.
                    break
                }
                // 5xx or unexpected status: try next CDN mirror for the same asset.
                if (result.code >= 500 && host != null) {
                    anyTransportError = true
                    hostCooldownUntilMs[host] = nowMillisProvider() + HOST_COOLDOWN_MS
                }
            }
        }

        return if (!anyHostResponded && anyTransportError) {
            OfficialFetchOutcome.NETWORK_ERROR
        } else {
            OfficialFetchOutcome.NO_OFFICIAL_FOUND
        }
    }

    private fun prioritizeHealthyHosts(urls: List<String>): List<String> {
        val now = nowMillisProvider()
        val healthy = ArrayList<String>(urls.size)
        val cooled = ArrayList<String>()
        for (url in urls) {
            val host = extractHost(url)
            val until = if (host != null) hostCooldownUntilMs[host] ?: 0L else 0L
            if (until > now) cooled.add(url) else healthy.add(url)
        }
        // If all hosts are currently in cooldown, probe the first one so recovery still works.
        return if (healthy.isNotEmpty()) healthy else urls.take(1)
    }

    internal fun resolveSteamAppId(
        context: Context?,
        gameTitle: String?,
        exePath: String?,
        explicitSteamAppId: Int? = null,
        resolvedExeFile: File? = null
    ): AppIdLookupResult {
        // 1. Explicit Steam AppID on shortcut
        if (isValidSteamAppId(explicitSteamAppId)) {
            return AppIdLookupResult.Found(explicitSteamAppId!!)
        }

        // 2. Local `steam_appid.txt` next to the game executable (instant, offline, exact)
        val fromDisk = readSteamAppIdFromDirectory(resolvedExeFile)
        if (fromDisk != null) {
            return AppIdLookupResult.Found(fromDisk)
        }

        // 3. Offline `PrismGamePresets` catalog match
        var multiAppPresetFallback: Int? = null
        val presetMatches = runCatching {
            PrismGamePresets.matchPresets(gameTitle = gameTitle, exePath = exePath, steamAppId = null)
        }.getOrDefault(emptyList())
        val topPreset = presetMatches.firstOrNull { it.preset.steamAppIds.isNotEmpty() }
        if (topPreset != null) {
            val appIds = topPreset.preset.steamAppIds.filter(::isValidSteamAppId)
            if (appIds.size == 1 && (topPreset.score >= 800 || topPreset.reason == MatchReason.FOLDER_NAME)) {
                return AppIdLookupResult.Found(appIds.first())
            } else if (appIds.size > 1 && topPreset.score >= 800) {
                val exeName = extractFileName(exePath)
                if (exeName.isNotEmpty() && topPreset.preset.exeNames.size == topPreset.preset.steamAppIds.size) {
                    val idx = topPreset.preset.exeNames.indexOfFirst { it.equals(exeName, ignoreCase = true) }
                    if (idx >= 0 && isValidSteamAppId(topPreset.preset.steamAppIds[idx])) {
                        return AppIdLookupResult.Found(topPreset.preset.steamAppIds[idx])
                    }
                }
                multiAppPresetFallback = appIds.first()
            }
        }

        // 4. Build cleaned search queries (primary shortcut title + optional distinct exe parent folder)
        val searchQueries = buildSearchQueries(gameTitle, exePath)
        if (searchQueries.isEmpty()) {
            return multiAppPresetFallback?.let { AppIdLookupResult.Found(it) } ?: AppIdLookupResult.NotFound
        }

        // 5. Check in-memory and SharedPreferences resolved AppID cache
        val primaryKey = normalizeForMatch(searchQueries.first())
        if (primaryKey.isNotEmpty()) {
            appIdMemoryCache[primaryKey]?.let { cached ->
                if (isValidSteamAppId(cached)) return AppIdLookupResult.Found(cached)
            }
            if (context != null) {
                val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val cachedId = prefs.getInt("appid:$primaryKey", 0)
                if (isValidSteamAppId(cachedId)) {
                    appIdMemoryCache[primaryKey] = cachedId
                    return AppIdLookupResult.Found(cachedId)
                }
                if (cachedId == -1) {
                    val cachedAt = prefs.getLong("appid_ts:$primaryKey", 0L)
                    if (nowMillisProvider() - cachedAt < NEGATIVE_APPID_TTL_MS) {
                        return multiAppPresetFallback?.let { AppIdLookupResult.Found(it) } ?: AppIdLookupResult.NotFound
                    }
                }
            }
        }

        // 6. Query official Steam Store Search API (`store.steampowered.com/api/storesearch`)
        var anyTransportError = false
        var anyCleanResponse = false
        for (query in searchQueries) {
            val locales = if (CJK_REGEX.containsMatchIn(query)) {
                listOf("schinese" to "cn", "english" to "us")
            } else {
                listOf("english" to "us")
            }
            for ((lang, cc) in locales) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = "https://store.steampowered.com/api/storesearch/?term=$encoded&l=$lang&cc=$cc"
                val result = httpFetcher(url, MAX_JSON_BYTES)
                if (result.transportError) {
                    anyTransportError = true
                    continue
                }
                if (result.code in 200..299 && result.bytes != null) {
                    anyCleanResponse = true
                    val body = String(result.bytes, StandardCharsets.UTF_8)
                    val matched = runCatching {
                        selectBestSteamSearchMatch(query, JSONObject(body).optJSONArray("items"))
                    }.getOrNull()
                    if (isValidSteamAppId(matched)) {
                        cacheResolvedAppId(context, primaryKey, matched!!)
                        return AppIdLookupResult.Found(matched)
                    }
                } else if (result.code >= 500 || result.code == 429) {
                    anyTransportError = true
                }
            }
        }

        // 7. Fall back to multi-AppID preset match if Store Search didn't find a more specific edition
        if (multiAppPresetFallback != null) {
            return AppIdLookupResult.Found(multiAppPresetFallback)
        }

        if (!anyCleanResponse && anyTransportError) {
            return AppIdLookupResult.NetworkError
        }

        if (anyCleanResponse && primaryKey.isNotEmpty()) {
            cacheResolvedAppId(context, primaryKey, -1)
        }
        return AppIdLookupResult.NotFound
    }

    private fun cacheResolvedAppId(context: Context?, normalizedKey: String, appId: Int) {
        if (normalizedKey.isEmpty()) return
        if (isValidSteamAppId(appId)) {
            appIdMemoryCache[normalizedKey] = appId
        }
        if (context == null) return
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("appid:$normalizedKey", appId)
            .putLong("appid_ts:$normalizedKey", nowMillisProvider())
            .apply()
    }

    /**
     * Queries Steam's public `IStoreBrowseService/GetItems/v1` endpoint (best-effort, cached per AppID)
     * to resolve hashed official asset paths used by modern 2024+ Steam releases.
     */
    internal fun fetchStoreAssetsMetadata(appId: Int): SteamStoreAssets? {
        if (!isValidSteamAppId(appId)) return null
        storeAssetsCache[appId]?.let { return it }

        val host = "api.steampowered.com"
        val cooldown = hostCooldownUntilMs[host] ?: 0L
        if (cooldown > nowMillisProvider()) return null

        val payload = """{"ids":[{"appid":$appId}],"context":{"language":"english","country_code":"US"},"data_request":{"include_assets":true}}"""
        val encoded = URLEncoder.encode(payload, "UTF-8")
        val url = "https://api.steampowered.com/IStoreBrowseService/GetItems/v1/?input_json=$encoded"
        val result = httpFetcher(url, MAX_JSON_BYTES)
        if (result.transportError || result.code >= 500) {
            hostCooldownUntilMs[host] = nowMillisProvider() + HOST_COOLDOWN_MS
            return null
        }
        hostCooldownUntilMs.remove(host)
        if (result.code !in 200..299 || result.bytes == null) return null

        val parsed = runCatching {
            parseStoreAssetsJson(String(result.bytes, StandardCharsets.UTF_8))
        }.getOrNull() ?: return null
        storeAssetsCache[appId] = parsed
        return parsed
    }

    internal fun parseStoreAssetsJson(jsonText: String): SteamStoreAssets? {
        val root = JSONObject(jsonText)
        val items = root.optJSONObject("response")?.optJSONArray("store_items") ?: return null
        if (items.length() == 0) return null
        val assets = items.optJSONObject(0)?.optJSONObject("assets") ?: return null
        fun optPath(key: String): String? = assets.optString(key).trim().takeIf { it.isNotEmpty() }
        val parsed = SteamStoreAssets(
            libraryCapsule2x = optPath("library_capsule_2x"),
            libraryCapsule = optPath("library_capsule"),
            heroCapsule2x = optPath("hero_capsule_2x"),
            heroCapsule = optPath("hero_capsule"),
            libraryHero2x = optPath("library_hero_2x"),
            libraryHero = optPath("library_hero"),
            rawPageBackground = optPath("raw_page_background"),
            mainCapsule2x = optPath("main_capsule_2x"),
            mainCapsule = optPath("main_capsule"),
            header2x = optPath("header_2x"),
            header = optPath("header")
        )
        return if (parsed == SteamStoreAssets()) null else parsed
    }

    internal fun readSteamAppIdFromDirectory(exeFile: File?): Int? {
        if (exeFile == null) return null
        val candidateDirs = ArrayList<File>(3)
        val immediate = if (exeFile.isDirectory) exeFile else exeFile.parentFile
        if (immediate != null && immediate.isDirectory) {
            candidateDirs.add(immediate)
            val parent = immediate.parentFile
            if (parent != null && parent.isDirectory && isBinarySubdirName(immediate.name)) {
                candidateDirs.add(parent)
                val grandParent = parent.parentFile
                if (grandParent != null && grandParent.isDirectory && isBinarySubdirName(parent.name)) {
                    candidateDirs.add(grandParent)
                }
            }
        }
        for (dir in candidateDirs) {
            val marker = File(dir, "steam_appid.txt")
            if (!marker.isFile || marker.length() <= 0L || marker.length() > 64L) continue
            val parsed = runCatching {
                marker.readText(StandardCharsets.UTF_8)
                    .trim()
                    .lineSequence()
                    .firstOrNull()
                    ?.trim()
                    ?.toIntOrNull()
            }.getOrNull()
            if (isValidSteamAppId(parsed)) return parsed
        }
        return null
    }

    internal fun cleanTitleForSearch(raw: String?): String {
        val original = raw?.trim().orEmpty()
        if (original.isEmpty()) return ""
        var cleaned = original
            .replace(Regex("""(?i)\.(exe|desktop|lnk|bat)$"""), "")
            .replace(BRACKET_NOISE_REGEX, " ")
            .replace(TRAILING_VERSION_REGEX, " ")
            .replace(NOISE_TOKEN_REGEX, " ")
            .replace('_', ' ')
            .replace(Regex("""\s*[-–—]\s*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) cleaned = original
        return cleaned
    }

    internal fun buildSearchQueries(gameTitle: String?, exePath: String?): List<String> {
        val result = ArrayList<String>(2)
        val cleanedTitle = cleanTitleForSearch(gameTitle)
        if (cleanedTitle.length >= 2) result.add(cleanedTitle)

        val folderCandidate = extractMeaningfulFolderName(exePath)?.let(::cleanTitleForSearch)
        if (!folderCandidate.isNullOrBlank() && folderCandidate.length >= 2) {
            val folderNorm = normalizeForMatch(folderCandidate)
            val titleNorm = normalizeForMatch(cleanedTitle)
            if (folderNorm.isNotEmpty() && folderNorm != titleNorm) {
                result.add(folderCandidate)
            }
        }
        return result
    }

    private fun extractMeaningfulFolderName(exePath: String?): String? {
        if (exePath.isNullOrBlank()) return null
        val segments = exePath.trim().trim('"', '\'').replace('\\', '/').split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        for (i in segments.size - 2 downTo 0) {
            val seg = segments[i].trim()
            if (seg.endsWith(":")) continue
            val lower = seg.lowercase(Locale.ROOT)
            if (lower in GENERIC_FOLDERS) continue
            if (lower.endsWith("_data")) continue
            if (seg.length >= 2) return seg
        }
        return null
    }

    private fun extractFileName(exePath: String?): String {
        if (exePath.isNullOrBlank()) return ""
        val clean = exePath.trim().trim('"', '\'').replace('\\', '/')
        return clean.substringAfterLast('/')
    }

    /**
     * Scores Steam Store Search API `items` to pick the true base game AppID while rejecting
     * unrelated search noise and penalizing soundtracks, demos, artbooks, and DLC packs.
     */
    internal fun selectBestSteamSearchMatch(query: String, items: JSONArray?): Int? {
        if (items == null || items.length() == 0) return null
        val normQuery = normalizeForMatch(query)
        if (normQuery.length < 2) return null
        val queryTokens = tokenizeForMatch(query)
        val queryWantsExtra = NON_GAME_EXTRA_REGEX.containsMatchIn(query)

        var bestId: Int? = null
        var bestScore = 0

        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optInt("id", -1)
            if (!isValidSteamAppId(id)) continue
            val type = item.optString("type", "app").trim()
            if (type.isNotEmpty() && !type.equals("app", ignoreCase = true)) continue
            val name = item.optString("name").trim()
            if (name.isEmpty()) continue

            val normCand = normalizeForMatch(name)
            if (normCand.isEmpty()) continue
            val candTokens = tokenizeForMatch(name)

            var score = when {
                normCand == normQuery -> 1000
                normCand.startsWith(normQuery) && normQuery.length >= 2 -> {
                    val extraChars = (normCand.length - normQuery.length).coerceAtMost(40)
                    860 - extraChars * 2
                }
                normQuery.startsWith(normCand) && normCand.length >= 2 -> {
                    val extraChars = (normQuery.length - normCand.length).coerceAtMost(40)
                    760 - extraChars * 2
                }
                matchesAcronym(normQuery, candTokens) -> 720
                else -> computeTokenOverlapScore(normQuery, queryTokens, normCand, candTokens)
            }

            if (!queryWantsExtra && NON_GAME_EXTRA_REGEX.containsMatchIn(name)) {
                score -= 500
            }

            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }

        return if (bestScore >= 500) bestId else null
    }

    private fun computeTokenOverlapScore(
        normQuery: String,
        queryTokens: List<String>,
        normCand: String,
        candTokens: List<String>
    ): Int {
        if (CJK_REGEX.containsMatchIn(normQuery)) {
            if (normQuery.length >= 2 && normCand.contains(normQuery)) return 680
            if (normCand.length >= 2 && normQuery.contains(normCand)) return 620
            return 0
        }
        if (queryTokens.isEmpty() || candTokens.isEmpty()) return 0
        val candSet = candTokens.toSet()
        val matched = queryTokens.count { it in candSet }
        if (matched == 0) return 0
        val recall = matched.toFloat() / queryTokens.size.toFloat()
        val precision = matched.toFloat() / candTokens.size.toFloat()
        if (recall < 0.60f) return 0
        if (queryTokens.size == 1 && precision < 0.34f) return 0
        return (420 + (recall * 240f) + (precision * 140f)).toInt()
    }

    private fun matchesAcronym(normQuery: String, candTokens: List<String>): Boolean {
        if (normQuery.length !in 3..8 || candTokens.size < 3) return false
        if (!normQuery.all { it in 'a'..'z' || it in '0'..'9' }) return false
        val initials = buildString {
            for (token in candTokens) {
                if (token.isNotEmpty()) append(token[0])
            }
        }
        return initials == normQuery || initials.startsWith(normQuery)
    }

    internal fun normalizeForMatch(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val stripped = text.trim()
            .replace("™", "")
            .replace("®", "")
            .replace("©", "")
            .lowercase(Locale.ROOT)
        return NORMALIZE_ALNUM_REGEX.replace(stripped, "")
    }

    private fun tokenizeForMatch(text: String): List<String> {
        val stripped = text.trim()
            .replace("™", "")
            .replace("®", "")
            .replace("©", "")
            .lowercase(Locale.ROOT)
        return NORMALIZE_ALNUM_REGEX.split(stripped).filter { it.isNotEmpty() }
    }

    private fun isValidSteamAppId(id: Int?): Boolean =
        id != null && id >= 10 && id <= 99_999_999 && id != SPACEWAR_TEST_APP_ID

    private fun isBinarySubdirName(name: String?): Boolean {
        val lower = name?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return lower in setOf("bin", "bin32", "bin64", "binaries", "win32", "win64", "x64", "x86")
    }

    private fun extractHost(url: String): String? =
        runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull()

    private fun copyBitmapAsPngAtomic(sourceFile: File, destFile: File): Boolean {
        val bytes = runCatching { sourceFile.readBytes() }.getOrNull() ?: return false
        return saveDecodedBytesAsPngAtomic(bytes, destFile)
    }

    private fun saveDecodedBytesAsPngAtomic(bytes: ByteArray, destFile: File): Boolean {
        var bmp: Bitmap? = null
        var toSave: Bitmap? = null
        return try {
            bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
            if (bmp.width < MIN_VALID_ARTWORK_DIM_PX || bmp.height < MIN_VALID_ARTWORK_DIM_PX) {
                return false
            }
            toSave = if (bmp.width > MAX_SAVED_WIDTH_PX) {
                val targetH = maxOf(1, Math.round(bmp.height * (MAX_SAVED_WIDTH_PX.toFloat() / bmp.width.toFloat())))
                Bitmap.createScaledBitmap(bmp, MAX_SAVED_WIDTH_PX, targetH, true)
            } else {
                bmp
            }
            destFile.parentFile?.mkdirs()
            val pending = File(destFile.parentFile, destFile.name + ".download")
            try {
                FileOutputStream(pending).use { fos ->
                    if (!toSave.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                        throw IOException("Could not encode PNG artwork")
                    }
                    fos.flush()
                }
                replaceFileAtomic(pending, destFile)
            } finally {
                if (pending.exists()) pending.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving official artwork PNG: ${e.message}")
            false
        } finally {
            if (toSave != null && toSave !== bmp) toSave.recycle()
            bmp?.recycle()
        }
    }

    private fun writeBytesAtomic(bytes: ByteArray, destFile: File): Boolean {
        return try {
            destFile.parentFile?.mkdirs()
            val pending = File(destFile.parentFile, destFile.name + ".download")
            try {
                FileOutputStream(pending).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                replaceFileAtomic(pending, destFile)
            } finally {
                if (pending.exists()) pending.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing official artwork cache: ${e.message}")
            false
        }
    }

    private fun replaceFileAtomic(pending: File, destFile: File): Boolean {
        if (pending.renameTo(destFile)) return true
        // Windows / some FAT-backed SD filesystems refuse renameTo over an existing file.
        val backup = File(destFile.parentFile, destFile.name + ".bak")
        if (backup.exists()) backup.delete()
        val hadExisting = destFile.exists()
        if (hadExisting && !destFile.renameTo(backup)) return false
        return if (pending.renameTo(destFile)) {
            if (backup.exists()) backup.delete()
            true
        } else {
            if (hadExisting && backup.exists()) backup.renameTo(destFile)
            false
        }
    }

    private fun defaultHttpGet(url: String, maxBytes: Int): HttpResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .get()
            .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code !in 200..299) {
                    return HttpResult(code = code, bytes = null, transportError = false)
                }
                val stream = response.body?.byteStream()
                    ?: return HttpResult(code = code, bytes = null, transportError = false)
                val bytes = readBounded(stream, maxBytes)
                    ?: return HttpResult(code = code, bytes = null, transportError = false)
                HttpResult(code = code, bytes = bytes, transportError = false)
            }
        } catch (e: Exception) {
            Log.d(TAG, "HTTP transport failure for $url: ${e.message}")
            HttpResult(code = 0, bytes = null, transportError = true)
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

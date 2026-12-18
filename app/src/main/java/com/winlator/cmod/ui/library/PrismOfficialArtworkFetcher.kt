package com.winlator.cmod.ui.library

import android.content.Context
import android.content.SharedPreferences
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
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Official-first game artwork resolver and downloader:
 * 1. Resolves official Steam AppID strictly (zero loose substring/ancestor-folder hijacks):
 *    - Explicit shortcut extra `steamAppId`
 *    - Local `steam_appid.txt` next to the game executable (ignoring Valve test AppID 480)
 *    - Offline `PrismGamePresets` catalog match (strict AppID / unique-exe / exact-title match;
 *      folder match only when shortcut title is blank/generic; multi-AppID presets only when exe maps 1:1)
 *    - Persisted per-query AppID lookup cache (`appid_v3:*`, with 7-day negative TTL)
 *    - Official Steam Store Search API (`store.steampowered.com/api/storesearch`) with strict
 *      NFKC/NFD normalization, installment-number veto, DLC/extra rejection, and boundary checks
 * 2. Resolves official Steam assets (hashed 2024+ CDN paths via `IStoreBrowseService/GetItems/v1`
 *    and standard unhashed filenames) across multi-CDN fallback hosts with short timeouts, 404
 *    fast-advance, and per-host failure cooldown.
 * 3. Tracks schema-versioned provenance (`CACHE_SCHEMA_VERSION = 3`) in SharedPreferences
 *    (`prism_artwork_cache_v2`) so stale v2 misidentified auto-art can be refreshed or safely evicted
 *    while strictly preserving `*.user.png` and user-placed artwork.
 */
object PrismOfficialArtworkFetcher {
    private const val TAG = "PrismOfficialArtwork"
    internal const val PREFS_NAME = "prism_artwork_cache_v2"
    internal const val CACHE_SCHEMA_VERSION = 3
    internal const val STEAM_CACHE_SCHEMA_VERSION = 2
    private const val CACHE_SCHEMA_NETWORK_FALLBACK = 1

    const val SOURCE_OFFICIAL_STEAM = "official_steam"
    const val SOURCE_OFFICIAL_GOG = "official_gog"
    const val SOURCE_OFFICIAL_EPIC = "official_epic"
    const val SOURCE_STEAMGRID_FALLBACK = "steamgrid_fallback"
    const val SOURCE_STEAMGRID_NETWORK_FALLBACK = "steamgrid_network_fallback"
    const val SOURCE_STEAMGRID_PRESERVED = "steamgrid_preserved"
    const val SOURCE_THEGAMESDB_FALLBACK = "thegamesdb_fallback"
    const val SOURCE_NO_OFFICIAL_MATCH = "no_official_match"

    private val AUTO_GENERATED_SOURCES = setOf(
        SOURCE_OFFICIAL_STEAM,
        SOURCE_OFFICIAL_GOG,
        SOURCE_OFFICIAL_EPIC,
        SOURCE_STEAMGRID_FALLBACK,
        SOURCE_STEAMGRID_NETWORK_FALLBACK,
        SOURCE_THEGAMESDB_FALLBACK
    )

    private const val MAX_SAVED_WIDTH_PX = 1920
    private const val MIN_VALID_ARTWORK_DIM_PX = 100
    private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
    private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val HOST_COOLDOWN_MS = 60_000L
    private const val NEGATIVE_APPID_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val SPACEWAR_TEST_APP_ID = 480
    private const val USER_AGENT = "WinlatorPrism/6.0"
    private const val MIN_ACCEPTABLE_TITLE_SCORE = 600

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
    private val DIACRITIC_REGEX = Regex("""\p{Mn}+""")
    private val BRACKET_NOISE_REGEX = Regex(
        """[\[\(【（][^\]\)】）]*(?:repack|fitgirl|dodi|gog|steam|build|ver\.?|v\d|portable|codex|rune|tenoke|plaza|flt|elamigos|x64|x86|win64|win32|cracked|中文|汉化|免安装|硬盘|完整|绿色|学习|破解|整合)[^\]\)】）]*[\]\)】）]""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_VERSION_REGEX = Regex(
        """(?:\s+|^)(?:(?:ver\.?|version|build)\s*\d+(?:[._-]\d+)*[a-z]?|v\s*\d+[._-]\d+(?:[._-]\d+)*[a-z]?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val NOISE_TOKEN_REGEX = Regex(
        """(?i)(?:\b(?:repack|fitgirl|dodi|codex|rune|tenoke|plaza|elamigos|portable|win64|win32|x64|x86|shipping|early\s+access)\b|免安装中文版|免安装版|汉化硬盘版|简体中文版|繁体中文版|中文版|汉化版|硬盘版|完整版|绿色版|学习版|破解版|整合版)"""
    )
    private val NORMALIZE_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}]+""")
    private val SEGMENT_SPLIT_REGEX = Regex("""[:：\-—–/()（）【】\[\]\|·•]+""")
    private val NON_GAME_EXTRA_REGEX = Regex(
        """(?i)(?:\b(?:soundtrack|original\s+score|ost|artbook|art\s+book|demo|playtest|free\s+trial|dedicated\s+server|season\s+pass|expansion\s+pass|wallpaper|sdk|editor|dlc|upgrade|supporter\s+pack|starter\s+pack|booster\s+pack|content\s+pack|expansion(?:\s+pack)?|toolkit|benchmark|mod\s+tools|bonus\s+content|(?:skin|costume|voice|weapon|character|music)\s+pack|collector'?s\s+upgrade|digital\s+deluxe\s+upgrade)\b|原声带|原声集|原声音乐集|试玩版|试玩|演示版|测试版|测试服|美术集|数字美术|设定集|扩展包|资料片|终极包|升级包|季票|工具包|外观包|服装包|皮肤包|支援包)"""
    )
    private val GENERIC_TITLE_NORMS = setOf(
        "game", "launcher", "start", "play", "client", "main", "setup", "app", "run",
        "shipping", "win64", "win32", "binaries", "bin", "bin64", "bin32",
        "游戏", "启动器", "开始游戏", "主程序"
    )
    private val GENERIC_SINGLE_WORDS = setOf(
        "the", "war", "star", "game", "hero", "dark", "soul", "souls", "dead", "evil",
        "life", "world", "city", "tale", "tales", "rpg", "sim", "pro", "new", "old",
        "super", "ultra", "mega", "mini", "demo", "beta", "play", "start", "main",
        "run", "app", "test", "red", "blue", "black", "white", "gold", "iron", "fire"
    )
    private val EDITION_LATIN_TOKENS = setOf(
        "remastered", "remake", "definitive", "edition", "goty", "complete", "ultimate",
        "enhanced", "special", "deluxe", "anniversary", "legacy", "director", "directors",
        "cut", "final", "hd", "dx", "pk", "pc", "standard", "royal", "gold", "platinum",
        "pristine", "scholar", "first", "sin", "collection", "trilogy", "s", "the", "of",
        "game", "year", "ver", "version", "plus", "re", "reboot", "hou"
    )
    private val EDITION_CJK_MODIFIERS = listOf(
        "重制版", "高清重制版", "终极版", "决定版", "特别版", "高清版", "年度版", "完全版",
        "增强版", "完整版", "最终剪辑版", "剪辑版", "终极合辑", "合集", "合辑", "传承版",
        "威力加强版", "重制", "高清", "精选集", "英文增强版", "典藏版", "豪华版", "皇家版"
    )
    private val ROMAN_NUMERALS = mapOf(
        "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8,
        "ix" to 9, "x" to 10, "xi" to 11, "xii" to 12, "xiii" to 13, "xiv" to 14, "xv" to 15, "xvi" to 16
    )
    private val CJK_NUMERALS = mapOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10
    )
    private val SPINOFF_DISTINCT_TAGS = setOf(
        "silksong", "ragnarok", "replicant", "automata", "kiwami", "village", "infinite",
        "vegas", "asylum", "knight", "origins", "odyssey", "valhalla", "brotherhood",
        "revelations", "deltarune", "sanandreas", "vicecity", "sc", "3rd", "gaiden",
        "ishin", "tactics", "丝之歌", "诸神黄昏", "人工生命", "机械纪元",
        "新维加斯", "无限", "疯人院", "阿卡姆骑士", "异世劫", "异世录", "绘卷", "崛起", "暗影"
    )
    private val GENERIC_FOLDERS = setOf(
        "bin", "bin32", "bin64", "binaries", "win32", "win64", "x64", "x86", "media",
        "game", "games", "download", "downloads", "winlator", "desktop",
        "program files", "program files (x86)", "drive_c", "steamapps", "common",
        "pc游戏", "游戏", "quarkdownload", "baidunetdiskdownload", "users", "public",
        "retro", "strategy", "indie", "galgame", "vn", "shortcuts", "favorites", "roms", "pc"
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

    @JvmStatic
    fun buildShortcutIdentity(
        displayTitle: String?,
        exePath: String?,
        explicitSteamAppId: Int? = null
    ): String {
        val normTitle = normalizeForMatch(cleanTitleForSearch(displayTitle))
        val exeName = extractFileName(exePath).lowercase(Locale.ROOT)
        val validAppId = explicitSteamAppId?.takeIf(::isValidSteamAppId) ?: 0
        return "$normTitle|$exeName|$validAppId"
    }

    private fun slotKey(kind: ArtworkKind, cacheKey: String): String = "${kind.key}:$cacheKey"

    private fun sessionKey(slot: String, fileExists: Boolean): String = "$slot|$fileExists"

    private fun fileSignature(file: File): String = "${file.lastModified()}:${file.length()}"

    internal fun isPrismAutoGeneratedFile(
        prefs: SharedPreferences,
        slot: String,
        file: File?
    ): Boolean {
        if (file == null || !file.isFile || file.length() <= 0L) return false
        if (file.name.endsWith(".user.png", ignoreCase = true)) return false
        val version = prefs.getInt("ver:$slot", 0)
        if (version < 1) return false
        val source = prefs.getString("src:$slot", null) ?: return false
        if (source !in AUTO_GENERATED_SOURCES) return false
        val recordedSig = prefs.getString("sig:$slot", null) ?: return false
        return recordedSig == fileSignature(file)
    }

    /**
     * Decides whether a shortcut cover/banner needs downloading, a one-time schema upgrade
     * (v2 -> v3 to re-validate legacy auto-fetched artwork), or refresh after shortcut rename/re-target.
     *
     * Guarantees:
     * - Never touches or triggers work when user-selected custom artwork (`*.user.png`) exists.
     * - Once an artwork slot is recorded at [CACHE_SCHEMA_VERSION] with matching identity, returns false
     *   (no infinite re-downloads on launch, and preserves manually placed covers).
     * - When an auto-generated cover was evicted (`SOURCE_NO_OFFICIAL_MATCH`), respects the negative TTL
     *   unless the shortcut identity changes.
     */
    @JvmStatic
    @JvmOverloads
    fun shouldFetchOrUpgrade(
        context: Context?,
        kind: ArtworkKind,
        cacheKey: String?,
        destFile: File?,
        userArtworkFile: File?,
        identity: String? = null
    ): Boolean {
        if (context == null || cacheKey.isNullOrBlank() || destFile == null) return false
        if (!isAutoDownloadEnabled(context)) return false
        if (userArtworkFile != null && userArtworkFile.isFile && userArtworkFile.length() > 0L) return false

        val exists = destFile.isFile && destFile.length() > 0L
        val slot = slotKey(kind, cacheKey)
        if (sessionChecked.contains(sessionKey(slot, exists))) return false

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val version = prefs.getInt("ver:$slot", 0)
        val savedIdentity = prefs.getString("identity:$slot", "").orEmpty()
        val identityChanged = !identity.isNullOrBlank() && savedIdentity.isNotEmpty() && savedIdentity != identity

        if (!exists) {
            if (!identityChanged &&
                version >= CACHE_SCHEMA_VERSION &&
                prefs.getString("src:$slot", null) == SOURCE_NO_OFFICIAL_MATCH
            ) {
                val cachedAt = prefs.getLong("no_match_ts:$slot", 0L)
                if (nowMillisProvider() - cachedAt < NEGATIVE_APPID_TTL_MS) {
                    return false
                }
            }
            return true
        }

        if (version < CACHE_SCHEMA_VERSION) return true
        if (identityChanged && isPrismAutoGeneratedFile(prefs, slot, destFile)) return true
        return false
    }

    /**
     * Safely evicts a stale Prism auto-generated artwork file (e.g. a v2 misidentified cover/banner
     * when v3 strict matching returns NO_OFFICIAL_FOUND).
     *
     * Strictly verifies provenance (`ver >= 1`, `src in AUTO_GENERATED_SOURCES`, and exact
     * `lastModified:length` signature) and NEVER deletes `*.user.png` or user-placed files.
     *
     * Accepts either a full slot key (`cover:<base>` / `banner:<base>`) or a bare `<base>` key
     * (inferring `BANNER` when `file.parentFile.name == "banners"`, otherwise `COVER`).
     */
    @JvmStatic
    fun evictAutoGeneratedArtworkIfStale(
        context: Context?,
        key: String?,
        file: File?
    ): Boolean {
        if (context == null || key.isNullOrBlank() || file == null) return false
        val trimmedKey = key.trim()
        val kind = when {
            trimmedKey.startsWith("banner:") -> ArtworkKind.BANNER
            trimmedKey.startsWith("cover:") -> ArtworkKind.COVER
            file.parentFile?.name.equals("banners", ignoreCase = true) -> ArtworkKind.BANNER
            else -> ArtworkKind.COVER
        }
        val bareKey = trimmedKey.removePrefix("banner:").removePrefix("cover:")
        return evictAutoGeneratedArtworkIfStale(context, kind, bareKey, file)
    }

    @JvmStatic
    @JvmOverloads
    fun evictAutoGeneratedArtworkIfStale(
        context: Context?,
        kind: ArtworkKind,
        key: String?,
        file: File?,
        identity: String? = null
    ): Boolean {
        if (context == null || key.isNullOrBlank() || file == null) return false
        if (file.name.endsWith(".user.png", ignoreCase = true)) return false

        val slot = slotKey(kind, key.trim())
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!isPrismAutoGeneratedFile(prefs, slot, file)) return false

        val deleted = runCatching { file.delete() }.getOrDefault(false)
        if (!deleted && file.exists()) return false

        val editor = prefs.edit()
            .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
            .putString("src:$slot", SOURCE_NO_OFFICIAL_MATCH)
            .putLong("no_match_ts:$slot", nowMillisProvider())
            .remove("sig:$slot")
            .remove("resolved_appid:$slot")
        if (!identity.isNullOrBlank()) {
            editor.putString("identity:$slot", identity)
        }
        editor.apply()

        sessionChecked.remove(sessionKey(slot, true))
        sessionChecked.add(sessionKey(slot, false))
        return true
    }

    /**
     * Purges persisted and in-memory artwork provenance + AppID lookup caches for a shortcut
     * (used on shortcut rename, deletion, cover removal, or manual "Re-fetch Auto Artwork").
     */
    @JvmStatic
    @JvmOverloads
    fun clearArtworkCacheForShortcut(
        context: Context?,
        shortcutKey: String?,
        displayTitle: String? = null,
        resolvedExeName: String? = null
    ) {
        if (context == null) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()

        val cleanKey = shortcutKey?.trim().orEmpty()
        if (cleanKey.isNotEmpty()) {
            for (kind in ArtworkKind.entries) {
                val slot = slotKey(kind, cleanKey)
                editor.remove("ver:$slot")
                editor.remove("src:$slot")
                editor.remove("sig:$slot")
                editor.remove("identity:$slot")
                editor.remove("resolved_appid:$slot")
                editor.remove("no_match_ts:$slot")
                sessionChecked.remove(sessionKey(slot, true))
                sessionChecked.remove(sessionKey(slot, false))
            }
        }

        val queryKeys = LinkedHashSet<String>()
        val cleanedTitle = cleanTitleForSearch(displayTitle)
        if (cleanedTitle.isNotEmpty()) {
            val norm = normalizeForMatch(cleanedTitle)
            if (norm.isNotEmpty()) queryKeys.add(norm)
        }
        val exeStem = resolvedExeName?.trim()
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.let(::cleanTitleForSearch)
            .orEmpty()
        if (exeStem.isNotEmpty()) {
            val norm = normalizeForMatch(exeStem)
            if (norm.isNotEmpty()) queryKeys.add(norm)
        }
        for (qKey in queryKeys) {
            appIdMemoryCache.remove(qKey)
            editor.remove("appid_v3:$qKey")
            editor.remove("appid_v3_ts:$qKey")
            editor.remove("appid:$qKey")
            editor.remove("appid_ts:$qKey")
        }

        editor.apply()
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
        if (prefs.getInt("ver:$slot", 0) >= STEAM_CACHE_SCHEMA_VERSION) return false

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(target.path, bounds)
        val isLegacyHeader = bounds.outWidth == 460 && bounds.outHeight == 215
        if (!isLegacyHeader) {
            prefs.edit()
                .putInt("ver:$slot", STEAM_CACHE_SCHEMA_VERSION)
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
        sourceTag: String = SOURCE_OFFICIAL_STEAM,
        identity: String? = null,
        resolvedAppId: Int? = null
    ) {
        if (context == null || cacheKey.isNullOrBlank()) return
        val slot = slotKey(kind, cacheKey)
        val exists = destFile != null && destFile.isFile && destFile.length() > 0L
        sessionChecked.add(sessionKey(slot, exists))
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
            .putString("src:$slot", sourceTag)
            .remove("no_match_ts:$slot")
        if (exists && destFile != null) {
            editor.putString("sig:$slot", fileSignature(destFile))
        }
        if (!identity.isNullOrBlank()) {
            editor.putString("identity:$slot", identity)
        }
        if (resolvedAppId != null && isValidSteamAppId(resolvedAppId)) {
            editor.putInt("resolved_appid:$slot", resolvedAppId)
        }
        editor.apply()
    }

    @JvmStatic
    @JvmOverloads
    fun markPreserved(
        context: Context?,
        kind: ArtworkKind,
        cacheKey: String?,
        destFile: File?,
        identity: String? = null
    ) {
        if (context == null || cacheKey.isNullOrBlank()) return
        val slot = slotKey(kind, cacheKey)
        val exists = destFile != null && destFile.isFile && destFile.length() > 0L
        sessionChecked.add(sessionKey(slot, exists))
        val editor = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("ver:$slot", CACHE_SCHEMA_VERSION)
            .putString("src:$slot", SOURCE_STEAMGRID_PRESERVED)
        if (exists && destFile != null) {
            editor.putString("sig:$slot", fileSignature(destFile))
        }
        if (!identity.isNullOrBlank()) {
            editor.putString("identity:$slot", identity)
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
        sourceTag: String = SOURCE_STEAMGRID_FALLBACK,
        identity: String? = null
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
            editor.putString("sig:$slot", fileSignature(destFile))
        }
        if (!identity.isNullOrBlank()) {
            editor.putString("identity:$slot", identity)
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
        val epicAppName = shortcut.getExtra("epicAppName").trim().takeIf { it.isNotEmpty() }
        val identity = buildShortcutIdentity(shortcut.name, shortcut.path, explicitSteamId)

        // If the shortcut explicitly belongs to GOG and already has official GOG cached artwork, reuse it first
        // when no explicit Steam AppID is present.
        if (explicitSteamId == null && gogGameId != null) {
            val gogArt = File(appContext.cacheDir, "gog-art/$gogGameId.jpg")
            if (gogArt.isFile && gogArt.length() > 0L && copyBitmapAsPngAtomic(gogArt, destFile)) {
                markOfficialSaved(appContext, kind, cacheKey, destFile, SOURCE_OFFICIAL_GOG, identity)
                return OfficialFetchOutcome.DOWNLOADED_OFFICIAL
            }
        }

        if (explicitSteamId == null && epicAppName != null) {
            val game = com.winlator.cmod.epic.EpicSession.state.value.games.firstOrNull { it.appName == epicAppName }
                ?: com.winlator.cmod.epic.EpicGames.loadCachedGames(appContext).firstOrNull { it.appName == epicAppName }
            if (game != null) {
                com.winlator.cmod.epic.EpicGames.ensureArtwork(appContext, game)
                val epicArt = com.winlator.cmod.epic.EpicGames.artworkFile(appContext, epicAppName, cover = kind == ArtworkKind.COVER)
                if (epicArt.isFile && epicArt.length() > 0L && copyBitmapAsPngAtomic(epicArt, destFile)) {
                    markOfficialSaved(appContext, kind, cacheKey, destFile, SOURCE_OFFICIAL_EPIC, identity)
                    return OfficialFetchOutcome.DOWNLOADED_OFFICIAL
                }
            }
        }

        return fetchOfficialArtworkByMetadata(
            context = appContext,
            gameTitle = shortcut.name,
            exePath = shortcut.path,
            explicitSteamAppId = explicitSteamId,
            resolvedExeFile = resolvedExeFile,
            kind = kind,
            cacheKey = cacheKey,
            destFile = destFile
        )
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
        val identity = buildShortcutIdentity(gameTitle, exePath, explicitSteamAppId)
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
                    markOfficialSaved(
                        context = appContext,
                        kind = kind,
                        cacheKey = cacheKey,
                        destFile = destFile,
                        sourceTag = SOURCE_OFFICIAL_STEAM,
                        identity = identity,
                        resolvedAppId = lookup.appId
                    )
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
                    .putInt("ver:$slot", STEAM_CACHE_SCHEMA_VERSION)
                    .putString("src:$slot", SOURCE_OFFICIAL_STEAM)
                    .apply()
                sessionChecked.add(sessionKey(slot, true))
            }
            OfficialFetchOutcome.NO_OFFICIAL_FOUND -> {
                if (existed) {
                    prefs.edit()
                        .putInt("ver:$slot", STEAM_CACHE_SCHEMA_VERSION)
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
                if (host != null) hostCooldownUntilMs.remove(host)
                anyHostResponded = true

                if (result.code in 200..299 && result.bytes != null && result.bytes.isNotEmpty()) {
                    if (consumer(result.bytes)) {
                        Log.d(TAG, "Official Steam artwork fetched: appId=$appId asset=$relativePath host=$host")
                        return OfficialFetchOutcome.DOWNLOADED_OFFICIAL
                    }
                    break
                }
                if (result.code == 404 || result.code == 403 || result.code == 410) {
                    break
                }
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

        // 3. Offline `PrismGamePresets` catalog match (strict: never short-circuit on folder name
        //    when the shortcut already carries a non-generic game title, and never guess appIds.first()
        //    for multi-AppID bundles).
        val cleanedTitle = cleanTitleForSearch(gameTitle)
        val titleIsGeneric = isGenericOrEmptyTitle(cleanedTitle)
        val presetMatches = runCatching {
            PrismGamePresets.matchPresets(gameTitle = gameTitle, exePath = exePath, steamAppId = null)
        }.getOrDefault(emptyList())
        val topPreset = presetMatches.firstOrNull { it.preset.steamAppIds.isNotEmpty() }
        if (topPreset != null) {
            val reasonAllowed = when (topPreset.reason) {
                MatchReason.STEAM_APP_ID, MatchReason.EXE_NAME, MatchReason.TITLE_EXACT -> true
                MatchReason.FOLDER_NAME -> titleIsGeneric
                MatchReason.FUZZY_ALIAS, MatchReason.ENGINE_CATEGORY -> false
            }
            if (reasonAllowed) {
                val appIds = topPreset.preset.steamAppIds.filter(::isValidSteamAppId)
                if (appIds.size == 1) {
                    return AppIdLookupResult.Found(appIds.first())
                } else if (appIds.size > 1) {
                    val exeName = extractFileName(exePath)
                    if (exeName.isNotEmpty()) {
                        val mappedId = topPreset.preset.resolveSteamAppIdForExe(exeName)
                        if (isValidSteamAppId(mappedId)) {
                            return AppIdLookupResult.Found(mappedId!!)
                        }
                    }
                    // Do NOT guess appIds.first() for multi-AppID presets; fall through to Steam Store Search.
                }
            }
        }

        // 4. Build cleaned search queries (primary shortcut title; only add dedicated game folder when
        //    title is empty, generic, or an obscure compact exe stem).
        val searchQueries = buildSearchQueries(gameTitle, exePath)
        if (searchQueries.isEmpty()) {
            return AppIdLookupResult.NotFound
        }

        val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val primaryQueryKey = normalizeForMatch(searchQueries.first())

        // 5. Query cache & Steam Store Search per query (never cross-contaminate title cache with folder hits!)
        var anyTransportError = false
        var anyCleanResponse = false
        for (query in searchQueries) {
            val queryKey = normalizeForMatch(query)
            if (queryKey.isEmpty()) continue

            // Check per-query v3 cache first
            appIdMemoryCache[queryKey]?.let { cached ->
                if (isValidSteamAppId(cached)) return AppIdLookupResult.Found(cached)
            }
            if (prefs != null) {
                val cachedId = prefs.getInt("appid_v3:$queryKey", 0)
                if (isValidSteamAppId(cachedId)) {
                    appIdMemoryCache[queryKey] = cachedId
                    return AppIdLookupResult.Found(cachedId)
                }
                if (cachedId == -1) {
                    val cachedAt = prefs.getLong("appid_v3_ts:$queryKey", 0L)
                    if (nowMillisProvider() - cachedAt < NEGATIVE_APPID_TTL_MS) {
                        anyCleanResponse = true
                        continue
                    }
                }
            }

            val locales = if (CJK_REGEX.containsMatchIn(query)) {
                listOf("schinese" to "cn", "english" to "us")
            } else {
                listOf("english" to "us")
            }
            var queryCleanResponse = false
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
                    queryCleanResponse = true
                    val body = String(result.bytes, StandardCharsets.UTF_8)
                    val matched = runCatching {
                        selectBestSteamSearchMatch(query, JSONObject(body).optJSONArray("items"))
                    }.getOrNull()
                    if (isValidSteamAppId(matched)) {
                        // Cache ONLY under this exact query's key (never pollute primary title key with folder hit)
                        cacheResolvedAppId(context, queryKey, matched!!)
                        return AppIdLookupResult.Found(matched)
                    }
                } else if (result.code >= 500 || result.code == 429) {
                    anyTransportError = true
                }
            }
            if (queryCleanResponse) {
                cacheResolvedAppId(context, queryKey, -1)
            }
        }

        if (!anyCleanResponse && anyTransportError) {
            return AppIdLookupResult.NetworkError
        }

        if (anyCleanResponse && primaryQueryKey.isNotEmpty()) {
            cacheResolvedAppId(context, primaryQueryKey, -1)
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
            .putInt("appid_v3:$normalizedKey", appId)
            .putLong("appid_v3_ts:$normalizedKey", nowMillisProvider())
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

    private fun isGenericOrEmptyTitle(cleanedTitle: String): Boolean {
        val norm = normalizeForMatch(cleanedTitle)
        if (norm.length < 2) return true
        return norm in GENERIC_TITLE_NORMS
    }

    private fun looksLikeObscureExeStem(cleanedTitle: String, exePath: String?): Boolean {
        if (isGenericOrEmptyTitle(cleanedTitle)) return true
        if (CJK_REGEX.containsMatchIn(cleanedTitle)) return false
        val hasSpaces = cleanedTitle.contains(' ')
        if (!hasSpaces && cleanedTitle.length <= 6) return true
        val exeStem = cleanTitleForSearch(extractFileName(exePath))
        if (!hasSpaces && exeStem.isNotEmpty() && cleanedTitle.equals(exeStem, ignoreCase = true) &&
            cleanedTitle.all { it.isLetterOrDigit() || it == '-' }
        ) {
            return true
        }
        return false
    }

    internal fun buildSearchQueries(gameTitle: String?, exePath: String?): List<String> {
        val result = ArrayList<String>(2)
        val cleanedTitle = cleanTitleForSearch(gameTitle)
        val hasUsableTitle = !isGenericOrEmptyTitle(cleanedTitle)
        if (hasUsableTitle) {
            result.add(cleanedTitle)
        }

        // Only consult the dedicated game folder when the shortcut title is missing, generic,
        // or looks like an obscure compact exe stem (e.g., "ed8", "fata", "bhd", "JH").
        if (!hasUsableTitle || looksLikeObscureExeStem(cleanedTitle, exePath)) {
            val folderCandidate = extractDedicatedGameFolder(exePath)?.let(::cleanTitleForSearch)
            if (!folderCandidate.isNullOrBlank() && !isGenericOrEmptyTitle(folderCandidate)) {
                val folderNorm = normalizeForMatch(folderCandidate)
                val titleNorm = normalizeForMatch(cleanedTitle)
                if (folderNorm.isNotEmpty() && folderNorm != titleNorm) {
                    result.add(folderCandidate)
                }
            }
        }
        return result
    }

    /**
     * Extracts ONLY the single dedicated game root folder immediately enclosing the executable
     * (stepping out of at most 2 binary subdirectories like `Binaries/Win64` or `bin/x64`),
     * never climbing into arbitrary ancestor hub directories like `D:\Retro` or `D:\Shortcuts`.
     */
    internal fun extractDedicatedGameFolder(exePath: String?): String? {
        if (exePath.isNullOrBlank()) return null
        val segments = exePath.trim().trim('"', '\'').replace('\\', '/').split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        var idx = segments.size - 2
        var stepped = 0
        while (idx >= 0 && stepped < 2) {
            val seg = segments[idx].trim()
            val lower = seg.lowercase(Locale.ROOT)
            if (isBinarySubdirName(lower) || lower == "media" || lower == "defed" || lower == "release") {
                idx--
                stepped++
            } else {
                break
            }
        }
        if (idx < 0) return null
        val candidate = segments[idx].trim()
        if (candidate.endsWith(":")) return null
        val lower = candidate.lowercase(Locale.ROOT)
        if (lower in GENERIC_FOLDERS || lower.endsWith("_data")) return null
        return candidate.takeIf { it.length >= 2 }
    }

    private fun extractFileName(exePath: String?): String {
        if (exePath.isNullOrBlank()) return ""
        val clean = exePath.trim().trim('"', '\'').replace('\\', '/')
        return clean.substringAfterLast('/')
    }

    /**
     * Public shared title verification guard for external fallback sources (SteamGridDB, TheGamesDB).
     * Rejects unrelated autocomplete guesses, sequel mismatches, DLC/soundtrack extras, and short
     * substring hijacks (e.g. `太吾异世录` vs `太吾绘卷`).
     */
    @JvmStatic
    fun isAcceptableExternalTitleMatch(queryTitle: String?, candidateTitle: String?): Boolean {
        val cleanedQuery = cleanTitleForSearch(queryTitle)
        val rawCandidate = candidateTitle?.trim().orEmpty()
        if (cleanedQuery.isEmpty() || rawCandidate.isEmpty()) return false
        if (isGenericOrEmptyTitle(cleanedQuery)) return false
        val queryWantsExtra = NON_GAME_EXTRA_REGEX.containsMatchIn(cleanedQuery)
        if (!queryWantsExtra && NON_GAME_EXTRA_REGEX.containsMatchIn(rawCandidate)) return false
        return scoreTitleMatch(cleanedQuery, rawCandidate) >= MIN_ACCEPTABLE_TITLE_SCORE
    }

    /**
     * Scores Steam Store Search API `items` to pick the true base game AppID while rejecting
     * unrelated search noise, sequel mismatches, and soundtracks/demos/artbooks/DLC packs.
     */
    internal fun selectBestSteamSearchMatch(query: String, items: JSONArray?): Int? {
        if (items == null || items.length() == 0) return null
        val cleanedQuery = cleanTitleForSearch(query)
        val normQuery = normalizeForMatch(cleanedQuery)
        if (normQuery.length < 2) return null
        val queryWantsExtra = NON_GAME_EXTRA_REGEX.containsMatchIn(cleanedQuery)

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

            var score = scoreTitleMatch(cleanedQuery, name)
            if (score <= 0) continue

            if (!queryWantsExtra && NON_GAME_EXTRA_REGEX.containsMatchIn(name)) {
                score -= 500
            }

            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }

        return if (bestScore >= MIN_ACCEPTABLE_TITLE_SCORE) bestId else null
    }

    internal fun scoreTitleMatch(query: String, candidate: String): Int {
        val normQuery = normalizeForMatch(query)
        val normCand = normalizeForMatch(candidate)
        if (normQuery.length < 2 || normCand.isEmpty()) return 0

        val normQueryCanonical = normalizeCjkDigitsInString(normQuery)
        val normCandCanonical = normalizeCjkDigitsInString(normCand)

        // 1. Exact normalized match (including NFKC/NFD diacritic & CJK-digit equivalence)
        if (normCand == normQuery || normCandCanonical == normQueryCanonical) {
            return 1000
        }

        val queryTokens = tokenizeForMatch(query)
        val candTokens = tokenizeForMatch(candidate)

        // 2. Strict full-acronym match (e.g. GTAV -> Grand Theft Auto V, P5R -> Persona 5 Royal)
        if (matchesAcronym(query, normQuery, candTokens)) {
            return 720
        }

        // 3. Hard installment-number & distinct spin-off veto
        if (hasInstallmentOrSpinoffConflict(query, candidate, queryTokens, candTokens)) {
            return 0
        }

        val queryHasCjk = CJK_REGEX.containsMatchIn(query)
        val candHasCjk = CJK_REGEX.containsMatchIn(candidate)

        // 4. Exact segment match on bilingual / subtitled titles:
        //    - Bilingual pure CN + EN title with no subtitle separator (e.g. "暖雪 Warm Snow") -> 960
        //    - Separator-delimited main segment (e.g. "Demon Slayer -Kimetsu no Yaiba-...") -> 900
        //      (preserves Steam relevance order on ties so base game beats subtitled DLCs!)
        val (bilingualHalves, sepSegments) = extractTitleSegmentsClassified(candidate)
        val allowSingleWordSegment = queryHasCjk || queryTokens.size >= 2 ||
            (queryTokens.size == 1 && queryTokens[0].length >= 5 && queryTokens[0] !in GENERIC_SINGLE_WORDS)
        if (allowSingleWordSegment) {
            if (bilingualHalves.any { seg ->
                    seg == normQuery || normalizeCjkDigitsInString(seg) == normQueryCanonical
                }
            ) {
                return 960
            }
            if (sepSegments.any { seg ->
                    seg == normQuery || normalizeCjkDigitsInString(seg) == normQueryCanonical ||
                        stripLeadingArticle(seg) == stripLeadingArticle(normQuery)
                }
            ) {
                return 900
            }
        }

        // 5. CJK branch: NO raw substring contains; allow boundary-safe prefix or edition-modifier equivalence only
        if (queryHasCjk || candHasCjk) {
            return scoreCjkTitleMatch(query, candidate, normQueryCanonical, normCandCanonical)
        }

        // 6. Latin/English word-boundary prefix matches
        if (queryTokens.isNotEmpty() && candTokens.isNotEmpty()) {
            val singleShortOrGenericQuery = queryTokens.size == 1 &&
                (queryTokens[0].length < 5 || queryTokens[0] in GENERIC_SINGLE_WORDS)

            // Candidate starts with full query tokens (e.g. "Ghost of Tsushima" vs "Ghost of Tsushima DIRECTOR'S CUT")
            if (!singleShortOrGenericQuery &&
                candTokens.size > queryTokens.size &&
                tokensStartWith(candTokens, queryTokens)
            ) {
                val extraChars = (normCand.length - normQuery.length).coerceAtMost(40)
                return 860 - extraChars * 2
            }

            // Query starts with full candidate tokens ONLY if the extra tokens in query are edition modifiers
            if (queryTokens.size > candTokens.size &&
                candTokens.size >= 2 &&
                tokensStartWith(queryTokens, candTokens)
            ) {
                val trailingQueryTokens = queryTokens.drop(candTokens.size)
                if (trailingQueryTokens.all { it in EDITION_LATIN_TOKENS }) {
                    val extraChars = (normQuery.length - normCand.length).coerceAtMost(40)
                    return 760 - extraChars * 2
                }
            }

            // 7. Strict Latin token overlap (recall >= 0.75 & precision >= 0.60, or full recall on 2+ tokens & precision >= 0.50)
            if (!singleShortOrGenericQuery) {
                val candSet = candTokens.toSet()
                val matched = queryTokens.count { it in candSet }
                if (matched > 0) {
                    val recall = matched.toFloat() / queryTokens.size.toFloat()
                    val precision = matched.toFloat() / candTokens.size.toFloat()
                    if ((recall >= 0.75f && precision >= 0.60f) ||
                        (queryTokens.size >= 2 && recall == 1.0f && precision >= 0.50f)
                    ) {
                        return (440 + (recall * 240f) + (precision * 160f)).toInt()
                    }
                }
            }
        }

        return 0
    }

    private fun scoreCjkTitleMatch(
        rawQuery: String,
        rawCand: String,
        normQuery: String,
        normCand: String
    ): Int {
        // Edition-stripped exact match (e.g. "神界：原罪 2 终极版" vs "神界：原罪 2")
        val strippedQuery = stripCjkEditionModifiers(normQuery)
        val strippedCand = stripCjkEditionModifiers(normCand)
        if (strippedQuery.length >= 2 && strippedQuery == strippedCand) {
            return 840
        }

        // Strict boundary-checked CJK prefix: candidate starts with query ONLY if followed by separator/space/Latin
        // (allows "只狼" -> "只狼：影逝二度" and "暖雪" -> "暖雪 Warm Snow",
        //  BLOCKS "太吾" -> "太吾异世劫"/"太吾绘卷" and "蔚蓝" -> "蔚蓝档案").
        val foldQuery = foldUnicode(rawQuery).trim()
        val foldCand = foldUnicode(rawCand).trim()
        if (foldQuery.length >= 2 && foldCand.length > foldQuery.length &&
            foldCand.startsWith(foldQuery, ignoreCase = true)
        ) {
            val nextChar = foldCand[foldQuery.length]
            val atSafeBoundary = !nextChar.isLetterOrDigit() ||
                (CJK_REGEX.containsMatchIn(foldQuery.last().toString()) && nextChar.code < 128)
            if (atSafeBoundary) {
                val extra = (normCand.length - normQuery.length).coerceAtMost(40)
                return 840 - extra * 2
            }
        }

        // Query starts with candidate ONLY when the trailing remainder of query is purely edition modifiers
        if (normQuery.length > normCand.length && normCand.length >= 2 && normQuery.startsWith(normCand)) {
            val remainder = normQuery.substring(normCand.length)
            if (stripCjkEditionModifiers(remainder).isEmpty()) {
                return 760
            }
        }

        return 0
    }

    private fun extractTitleSegmentsClassified(raw: String): Pair<List<String>, List<String>> {
        val folded = foldUnicode(raw).trim()
        val bilingual = LinkedHashSet<String>()
        val sep = LinkedHashSet<String>()

        // Pure bilingual check on full title without colon/dash subtitle separator (e.g. "暖雪 Warm Snow", "鬼谷八荒 Tale of Immortal")
        if (!SEGMENT_SPLIT_REGEX.containsMatchIn(folded)) {
            val cjkRuns = Regex("""[\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF0-9]+""").findAll(folded)
                .map { it.value }.joinToString("")
            val latinRuns = Regex("""[A-Za-z0-9]+""").findAll(folded)
                .map { it.value.lowercase(Locale.ROOT) }.joinToString("")
            if (cjkRuns.length >= 2 && latinRuns.length >= 3) {
                bilingual.add(cjkRuns.lowercase(Locale.ROOT))
                bilingual.add(latinRuns)
            }
        }

        for (part in SEGMENT_SPLIT_REGEX.split(folded)) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val normPart = normalizeForMatch(trimmed)
            if (normPart.length >= 2) sep.add(normPart)

            val cjkRuns = Regex("""[\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF0-9]+""").findAll(trimmed)
                .map { it.value }.joinToString("")
            val latinRuns = Regex("""[A-Za-z0-9]+""").findAll(trimmed)
                .map { it.value.lowercase(Locale.ROOT) }.joinToString("")
            if (cjkRuns.length >= 2 && latinRuns.length >= 3) {
                sep.add(cjkRuns.lowercase(Locale.ROOT))
                sep.add(latinRuns)
            }
        }
        return bilingual.toList() to sep.toList()
    }

    private fun stripLeadingArticle(norm: String): String =
        if (norm.startsWith("the") && norm.length >= 7) norm.removePrefix("the") else norm

    private fun stripCjkEditionModifiers(norm: String): String {
        var cur = norm
        var changed = true
        while (changed) {
            changed = false
            for (mod in EDITION_CJK_MODIFIERS) {
                if (cur.endsWith(mod)) {
                    cur = cur.removeSuffix(mod)
                    changed = true
                }
            }
        }
        return cur
    }

    private fun tokensStartWith(full: List<String>, prefix: List<String>): Boolean {
        if (full.size < prefix.size) return false
        for (i in prefix.indices) {
            if (full[i] != prefix[i]) return false
        }
        return true
    }

    private fun hasInstallmentOrSpinoffConflict(
        rawQuery: String,
        rawCand: String,
        queryTokens: List<String>,
        candTokens: List<String>
    ): Boolean {
        val qNums = extractInstallmentNumbers(rawQuery, queryTokens)
        val cNums = extractInstallmentNumbers(rawCand, candTokens)
        if (qNums != cNums) {
            // Allow explicit "1" to match implicit base installment (empty) ONLY when the other has no >=2 number
            val onlyOneVsImplicit = (qNums == setOf(1) && cNums.isEmpty()) || (cNums == setOf(1) && qNums.isEmpty())
            if (!onlyOneVsImplicit) return true
        }

        val qTags = extractSpinoffTags(rawQuery, queryTokens)
        val cTags = extractSpinoffTags(rawCand, candTokens)
        if (qTags != cTags) return true

        return false
    }

    private fun extractInstallmentNumbers(raw: String, tokens: List<String>): Set<Int> {
        val nums = LinkedHashSet<Int>()
        for (token in tokens) {
            // Standalone Arabic installment number (0..20; ignore years like 2013/2018/2077 or 999)
            val asInt = token.toIntOrNull()
            if (asInt != null) {
                if (asInt in 0..20) nums.add(asInt)
                continue
            }
            // Standalone Roman numeral token (II..XVI)
            val roman = ROMAN_NUMERALS[token]
            if (roman != null) {
                nums.add(roman)
                continue
            }
            // Trailing digits attached to word/CJK token (e.g. "hades2", "re3", "黑魂2", "神之亵渎2", "ds2", "bg3", "如龙0")
            val trailingDigitMatch = Regex("""^(?:[a-z\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF]+)(\d{1,2})$""").matchEntire(token)
            if (trailingDigitMatch != null) {
                val v = trailingDigitMatch.groupValues[1].toIntOrNull()
                if (v != null && v in 0..20) nums.add(v)
            }
        }
        // Trailing Chinese numeral at end of CJK title or before 代/部 (e.g., "仙剑奇侠传七", "三国志十一")
        val folded = foldUnicode(raw)
        val cjkTail = Regex("""[\u4E00-\u9FFF]([一二三四五六七八九十])(?:\s|$|[：:\-—–/代部章版])""").findAll(folded)
        for (m in cjkTail) {
            val ch = m.groupValues[1].firstOrNull() ?: continue
            CJK_NUMERALS[ch]?.let { nums.add(it) }
        }
        return nums
    }

    private fun extractSpinoffTags(raw: String, tokens: List<String>): Set<String> {
        val found = LinkedHashSet<String>()
        for (token in tokens) {
            if (token in SPINOFF_DISTINCT_TAGS) found.add(token)
        }
        val foldedLower = foldUnicode(raw).lowercase(Locale.ROOT)
        for (tag in SPINOFF_DISTINCT_TAGS) {
            if (CJK_REGEX.containsMatchIn(tag) && foldedLower.contains(tag)) {
                found.add(tag)
            }
        }
        return found
    }

    private fun matchesAcronym(rawQuery: String, normQuery: String, candTokens: List<String>): Boolean {
        val trimmed = rawQuery.trim()
        if (trimmed.length !in 3..8 || candTokens.size < 3) return false
        // Require original query token to be an all-uppercase acronym (blocks ordinary single-word titles like "Doom"/"Salt")
        if (!trimmed.all { it in 'A'..'Z' || it in '0'..'9' }) return false
        if (trimmed.count { it in 'A'..'Z' } < 2) return false
        // Require >= 4 chars OR 3 chars containing a digit (blocks generic 3-letter words like "THE", "WAR", "RPG")
        if (trimmed.length == 3 && trimmed.none { it.isDigit() }) return false
        val initials = buildString {
            for (token in candTokens) {
                if (token.isNotEmpty()) append(token[0])
            }
        }
        return initials == normQuery
    }

    private fun foldUnicode(text: String): String {
        val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val nfd = Normalizer.normalize(nfkc, Normalizer.Form.NFD)
        return DIACRITIC_REGEX.replace(nfd, "")
            .replace("™", "")
            .replace("®", "")
            .replace("©", "")
    }

    private fun normalizeCjkDigitsInString(norm: String): String {
        if (norm.isEmpty()) return norm
        val sb = StringBuilder(norm.length)
        for (i in norm.indices) {
            val ch = norm[i]
            val mapped = CJK_NUMERALS[ch]
            if (mapped != null && i == norm.lastIndex && i >= 2) {
                sb.append(mapped)
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    internal fun normalizeForMatch(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val folded = foldUnicode(text.trim()).lowercase(Locale.ROOT)
        return NORMALIZE_ALNUM_REGEX.replace(folded, "")
    }

    private fun tokenizeForMatch(text: String): List<String> {
        val folded = foldUnicode(text.trim()).lowercase(Locale.ROOT)
        return NORMALIZE_ALNUM_REGEX.split(folded).filter { it.isNotEmpty() }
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

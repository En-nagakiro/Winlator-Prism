package com.winlator.cmod.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentsManager
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class GpuFamily {
    ADRENO_85X,
    ADRENO_845,
    ADRENO_84X,
    ADRENO_83X,
    ADRENO_825,
    ADRENO_810_812,
    ADRENO_740_SAMSUNG_ONEUI,
    ADRENO_7XX_FLAGSHIP,
    ADRENO_710_720_732,
    ADRENO_6XX,
    XCLIPSE_RDNA,
    MALI_IMMORTALIS,
    GENERIC_LOW_END
}

enum class VramTier {
    LIGHT,
    STANDARD,
    HEAVY_3D,
    ULTRA_3A
}

enum class CpuAffinityProfile {
    ALL_CORES,
    BIG_MID_CORES,
    PERF_4_CORES
}

data class HardwareProfile(
    val gpuFamily: GpuFamily,
    val gpuRenderer: String,
    val manufacturer: String,
    val totalRamMb: Long,
    val coreMaxFreqKhz: IntArray,
    val perfCoreCount: Int,
    val needsTurnipSysmem: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HardwareProfile) return false
        return gpuFamily == other.gpuFamily &&
            gpuRenderer == other.gpuRenderer &&
            manufacturer == other.manufacturer &&
            totalRamMb == other.totalRamMb &&
            coreMaxFreqKhz.contentEquals(other.coreMaxFreqKhz) &&
            perfCoreCount == other.perfCoreCount &&
            needsTurnipSysmem == other.needsTurnipSysmem
    }

    override fun hashCode(): Int {
        var result = gpuFamily.hashCode()
        result = 31 * result + gpuRenderer.hashCode()
        result = 31 * result + manufacturer.hashCode()
        result = 31 * result + totalRamMb.hashCode()
        result = 31 * result + coreMaxFreqKhz.contentHashCode()
        result = 31 * result + perfCoreCount
        result = 31 * result + needsTurnipSysmem.hashCode()
        return result
    }
}

data class DriverSpec(
    val idOrToken: String,
    val displayName: String,
    val assetFileHint: String,
    val repoHint: String,
    val isProprietary: Boolean = false
)

data class DriverRepoConfig(
    val id: String,
    val name: String,
    val apiUrl: String
)

data class HardwareRulesBundle(
    val schemaVersion: Int,
    val updatedAt: String = "",
    val defaultContentsUrl: String,
    val defaultDriverRepos: List<DriverRepoConfig>,
    val turnipSysmemPatterns: List<Regex>,
    val dxvkChains: Map<String, List<String>>,
    val vkd3dChains: Map<String, List<String>>,
    val preferredDrivers: Map<GpuFamily, List<DriverSpec>>,
    val alternativeDrivers: Map<GpuFamily, List<DriverSpec>>,
    val verifiedRendererPatterns: Map<GpuFamily, List<Regex>> = emptyMap()
)

data class ComponentResolution(
    val selectedVersion: String,
    val preferredVersion: String,
    val isOptimalInstalled: Boolean,
    val supportsAsync: Boolean,
    val missingDownloadHint: String,
    val isBundledFallback: Boolean = false
)

/**
 * Hardware-aware driver, DXVK/VKD3D, VRAM, CPU affinity, and Turnip quirk tuning engine.
 * Dynamic driver mappings, DXVK/VKD3D chains, sysmem quirk patterns, and remote source URLs
 * are data-driven via `assets/prism_catalog/prism_hardware_rules.json` (with OTA override cache).
 */
object PrismHardwareTuning {
    const val REPO_STEVENMXZ_TURNIP = "StevenMXZ/freedreno_turnip-CI"
    const val REPO_WHITEBELYASH_TURNIP = "whitebelyash/AdrenoToolsDrivers"
    const val REPO_SYSTEM = "System"
    const val BUNDLED_TURNIP_DRIVER = "turnip27.0.0"
    const val SYSTEM_DRIVER = "System"

    const val ASSET_HARDWARE_RULES_PATH = "prism_catalog/prism_hardware_rules.json"
    const val CACHE_HARDWARE_RULES_FILENAME = "prism_v6_hardware_rules_cache_v2.json"
    const val DEFAULT_REMOTE_RULES_URL =
        "https://raw.githubusercontent.com/En-nagakiro/Winlator-Prism/prism-v6-presets/presets/prism_hardware_rules.json"
    const val DEFAULT_CONTENTS_URL =
        "https://raw.githubusercontent.com/StevenMXZ/Winlator-Contents/main/contents.json"

    const val DXVK_CHAIN_MODERN_DX11 = "MODERN_DX11"
    const val DXVK_CHAIN_UNITY_DX11 = "UNITY_DX11"
    const val DXVK_CHAIN_CLASSIC_DX9 = "CLASSIC_DX9"
    const val DXVK_CHAIN_ADRENO_6XX = "ADRENO_6XX"
    const val DXVK_CHAIN_LEGACY_VULKAN = "LEGACY_VULKAN"
    const val VKD3D_CHAIN_MODERN = "MODERN_VKD3D"

    private val ADRENO_85X_REGEX = Regex("""(?<![0-9])85\d(?![0-9])""")
    private val ADRENO_845_REGEX = Regex("""(?<![0-9])845(?![0-9])""")
    private val ADRENO_84X_REGEX = Regex("""(?<![0-9])84\d(?![0-9])""")
    private val ADRENO_83X_REGEX = Regex("""(?<![0-9])(?:83\d|829)(?![0-9])""")
    private val ADRENO_825_REGEX = Regex("""(?<![0-9])825(?![0-9])""")
    private val ADRENO_810_812_REGEX = Regex("""(?<![0-9])(?:810|812)(?![0-9])""")
    private val ADRENO_740_REGEX = Regex("""(?<![0-9])740(?![0-9])""")
    private val ADRENO_710_720_722_REGEX = Regex("""(?<![0-9])(?:710|720|722)(?![0-9])""")
    private val ADRENO_710_720_732_REGEX = Regex("""(?<![0-9])(?:710|720|722|732)(?![0-9])""")
    private val ADRENO_7XX_REGEX = Regex("""(?<![0-9])7\d{2}(?![0-9])""")
    private val ADRENO_6XX_REGEX = Regex("""(?<![0-9])6\d{2}(?![0-9])""")
    // Exact-model allowlists used by the driver-replacement guard. Families map to renderer
    // patterns for concrete GPU models we are willing to auto-recommend a bundled Vulkan driver
    // for; unknown/newer models in the same family (or families without an allowlist entry,
    // such as Adreno 840/845/850, i.e. Snapdragon 8 Elite Gen 5 / Gen 6 families and their
    // derivatives) fall back to System Vulkan in AUTO mode.
    private val VERIFIED_DRIVER_RENDERER_PATTERNS: Map<GpuFamily, List<Regex>> = mapOf(
        GpuFamily.ADRENO_83X to listOf(Regex("""(?<![0-9])830(?![0-9])""")),
        GpuFamily.ADRENO_825 to listOf(Regex("""(?<![0-9])825(?![0-9])""")),
        GpuFamily.ADRENO_810_812 to listOf(Regex("""(?<![0-9])(?:810|812)(?![0-9])""")),
        GpuFamily.ADRENO_740_SAMSUNG_ONEUI to listOf(Regex("""(?<![0-9])740(?![0-9])""")),
        GpuFamily.ADRENO_7XX_FLAGSHIP to listOf(Regex("""(?<![0-9])(?:730|735|740|750)(?![0-9])""")),
        GpuFamily.ADRENO_710_720_732 to listOf(Regex("""(?<![0-9])(?:710|720|722|732)(?![0-9])""")),
        GpuFamily.ADRENO_6XX to listOf(
            Regex("""(?<![0-9])(?:610|612|615|616|618|619|620|630|640|642|643|650|660|662|665|680|685|690)(?![0-9])""")
        )
    )
    private val DXVK_31_REGEX = Regex("""(?<![0-9.])3\.1(?:\.\d+)?(?:$|[^0-9])""")
    private val PROPRIETARY_QCOM_REGEX = Regex("""(?<![0-9])v?8\d{2}\.\d+""", RegexOption.IGNORE_CASE)
    private val REVISION_TOKEN_REGEX = Regex("""(?i)(?<![a-z0-9])(?:revision|rev)[\s_-]*(\d+)(?![a-z0-9])""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    private val SYSTEM_DRIVER_SPEC = DriverSpec(
        idOrToken = SYSTEM_DRIVER,
        displayName = "System Vulkan",
        assetFileHint = "",
        repoHint = REPO_SYSTEM,
        isProprietary = true
    )

    // Minimal safety net used only if the bundled JSON asset is unreadable or corrupted.
    private val FALLBACK_RULES = HardwareRulesBundle(
        schemaVersion = 2,
        updatedAt = "2026-12-20",
        defaultContentsUrl = DEFAULT_CONTENTS_URL,
        defaultDriverRepos = listOf(
            DriverRepoConfig(
                id = REPO_STEVENMXZ_TURNIP,
                name = "StevenMXZ Turnip Drivers",
                apiUrl = "https://api.github.com/repos/StevenMXZ/freedreno_turnip-CI/releases"
            ),
            DriverRepoConfig(
                id = REPO_WHITEBELYASH_TURNIP,
                name = "Whitebelyash Drivers",
                apiUrl = "https://api.github.com/repos/whitebelyash/AdrenoToolsDrivers/releases"
            )
        ),
        turnipSysmemPatterns = listOf(ADRENO_83X_REGEX, ADRENO_810_812_REGEX, ADRENO_710_720_732_REGEX),
        dxvkChains = mapOf(
            DXVK_CHAIN_MODERN_DX11 to listOf(
                "3.2.1-arm64ec",
                "2.7.1-arm64ec-gplasync-fix-leegao",
                "2.6.2-arm64ec-gplasync",
                "2.4.1-arm64ec-gplasync",
                "2.3.1-gplasync"
            ),
            DXVK_CHAIN_UNITY_DX11 to listOf(
                "3.2.1-arm64ec",
                "2.7.1-arm64ec-gplasync-fix-leegao",
                "2.4.1-arm64ec-gplasync",
                "2.3.1-gplasync"
            ),
            DXVK_CHAIN_CLASSIC_DX9 to listOf(
                "2.4.1-arm64ec-gplasync",
                "2.3.1-gplasync",
                "1.12.0-sarek",
                "1.10.3-async"
            ),
            DXVK_CHAIN_ADRENO_6XX to listOf(
                "1.12.0-sarek",
                "11.1-sarek-async",
                "3.1-a6xx",
                "1.10.3-async"
            ),
            DXVK_CHAIN_LEGACY_VULKAN to listOf(
                "1.12.0-sarek",
                "1.10.3-async"
            )
        ),
        vkd3dChains = mapOf(
            VKD3D_CHAIN_MODERN to listOf(
                "3.2",
                "3.0.1-gamesir",
                "proton-3.0b-2763dd2"
            )
        ),
        preferredDrivers = GpuFamily.entries.associateWith { family ->
            if (isTurnipCapable(family)) {
                listOf(DriverSpec(BUNDLED_TURNIP_DRIVER, "Turnip 27.0.0", "", REPO_STEVENMXZ_TURNIP))
            } else {
                listOf(SYSTEM_DRIVER_SPEC)
            }
        },
        alternativeDrivers = GpuFamily.entries.associateWith { emptyList() },
        verifiedRendererPatterns = VERIFIED_DRIVER_RENDERER_PATTERNS
    )

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var cachedBundledRules: HardwareRulesBundle? = null

    @Volatile
    private var bundledLoadedFromJson: Boolean = false

    @Volatile
    private var cachedRemoteRules: HardwareRulesBundle? = null

    @Volatile
    private var remoteCacheChecked: Boolean = false

    internal fun rememberAppContext(context: Context?) {
        if (context != null && appContextRef == null) {
            appContextRef = context.applicationContext ?: context
        }
    }

    /**
     * Loads UTF-8 text from an asset under `app/src/main/assets/` across both Android runtime
     * (`Context.assets` + APK zip `assets/<path>` fallback) and pure-JVM/Robolectric tests
     * (`ClassLoader` classpath resource fallback).
     */
    internal fun readCatalogAssetText(context: Context?, assetPath: String): String? {
        rememberAppContext(context)
        val ctx = context ?: appContextRef
        if (ctx != null) {
            val fromAssets = runCatching {
                ctx.assets.open(assetPath).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            }.getOrNull()
            if (!fromAssets.isNullOrBlank()) return fromAssets
        }

        val loaders = listOfNotNull(
            PrismHardwareTuning::class.java.classLoader,
            Thread.currentThread().contextClassLoader
        ).distinct()
        val candidates = listOf(assetPath, "assets/$assetPath")
        for (loader in loaders) {
            for (candidate in candidates) {
                val text = runCatching {
                    loader.getResourceAsStream(candidate)
                        ?.bufferedReader(StandardCharsets.UTF_8)
                        ?.use { it.readText() }
                }.getOrNull()
                if (!text.isNullOrBlank()) return text
            }
        }
        return null
    }

    internal fun isBundledRulesLoadedFromJson(): Boolean {
        loadRules(null)
        return bundledLoadedFromJson
    }

    internal fun resetRulesCacheForTest() {
        cachedBundledRules = null
        bundledLoadedFromJson = false
        cachedRemoteRules = null
        remoteCacheChecked = false
    }

    @JvmStatic
    @JvmOverloads
    fun loadRules(context: Context? = null): HardwareRulesBundle {
        rememberAppContext(context)
        val effectiveCtx = context ?: appContextRef

        var base = cachedBundledRules
        if (base == null || (!bundledLoadedFromJson && effectiveCtx != null)) {
            val rawJson = readCatalogAssetText(effectiveCtx, ASSET_HARDWARE_RULES_PATH)
            val parsed = parseHardwareRulesJson(rawJson)
            if (parsed != null) {
                base = mergeRules(FALLBACK_RULES, parsed)
                cachedBundledRules = base
                bundledLoadedFromJson = true
            } else if (base == null) {
                base = FALLBACK_RULES
                cachedBundledRules = base
            }
        }

        if (effectiveCtx != null && !remoteCacheChecked) {
            loadCachedRemoteRules(effectiveCtx)
        }
        val remote = cachedRemoteRules
        return if (remote != null && isRemoteRulesAcceptable(base, remote)) {
            mergeRules(base, remote)
        } else {
            base
        }
    }

    @JvmStatic
    fun parseHardwareRulesJson(jsonText: String?): HardwareRulesBundle? {
        if (jsonText.isNullOrBlank()) return null
        val root = runCatching { JSONObject(jsonText.trim()) }.getOrNull() ?: return null
        val schemaVersion = root.optInt("schemaVersion", 0)
        if (schemaVersion < 1) return null
        val updatedAt = root.optString("updatedAt", "").trim()

        val defaultContentsUrl = root.optString("defaultContentsUrl", "").trim()

        val repos = ArrayList<DriverRepoConfig>()
        root.optJSONArray("defaultDriverRepos")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                val apiUrl = obj.optString("apiUrl", "").trim()
                if (name.isNotEmpty() && apiUrl.isNotEmpty()) {
                    repos.add(DriverRepoConfig(id = id.ifEmpty { name }, name = name, apiUrl = apiUrl))
                }
            }
        }

        val sysmemPatterns = ArrayList<Regex>()
        root.optJSONArray("turnipSysmemRendererPatterns")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pat = arr.optString(i, "").trim()
                if (pat.isNotEmpty()) {
                    runCatching { Regex(pat) }.getOrNull()?.let { sysmemPatterns.add(it) }
                }
            }
        }

        val dxvkChains = parseStringListMap(root.optJSONObject("dxvkChains"))
        val vkd3dChains = parseStringListMap(root.optJSONObject("vkd3dChains"))
        val preferredDrivers = parseDriverMap(root.optJSONObject("preferredDrivers"))
        val alternativeDrivers = parseDriverMap(root.optJSONObject("alternativeDrivers"))
        val verifiedRendererPatterns = parseRendererPatternMap(root.optJSONObject("verifiedRendererPatterns"))

        val hasAnyPayload = defaultContentsUrl.isNotEmpty() ||
            repos.isNotEmpty() ||
            sysmemPatterns.isNotEmpty() ||
            dxvkChains.isNotEmpty() ||
            vkd3dChains.isNotEmpty() ||
            preferredDrivers.isNotEmpty() ||
            alternativeDrivers.isNotEmpty() ||
            verifiedRendererPatterns.isNotEmpty()
        if (!hasAnyPayload) return null

        return HardwareRulesBundle(
            schemaVersion = schemaVersion,
            updatedAt = updatedAt,
            defaultContentsUrl = defaultContentsUrl,
            defaultDriverRepos = repos,
            turnipSysmemPatterns = sysmemPatterns,
            dxvkChains = dxvkChains,
            vkd3dChains = vkd3dChains,
            preferredDrivers = preferredDrivers,
            alternativeDrivers = alternativeDrivers,
            verifiedRendererPatterns = verifiedRendererPatterns
        )
    }

    @JvmStatic
    @JvmOverloads
    fun refreshRemoteRules(
        context: Context,
        url: String = DEFAULT_REMOTE_RULES_URL
    ): Boolean {
        rememberAppContext(context)
        GitHubMirrorManager.init(context)
        val client = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        return runCatching {
            GitHubMirrorManager.executeWithFallback(client, url).use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = parseHardwareRulesJson(body) ?: return@use false
                if (!isRemoteRulesAcceptable(loadRules(context), parsed)) return@use false
                cachedRemoteRules = parsed
                remoteCacheChecked = true
                runCatching {
                    File(context.filesDir, CACHE_HARDWARE_RULES_FILENAME)
                        .writeText(body, StandardCharsets.UTF_8)
                }
                true
            }
        }.getOrDefault(false)
    }

    @JvmStatic
    @JvmOverloads
    fun getDxvkChain(name: String, context: Context? = null): List<String> {
        val rules = loadRules(context)
        return rules.dxvkChains[name.trim()] ?: FALLBACK_RULES.dxvkChains[name.trim()].orEmpty()
    }

    @JvmStatic
    @JvmOverloads
    fun getVkd3dChain(name: String, context: Context? = null): List<String> {
        val rules = loadRules(context)
        return rules.vkd3dChains[name.trim()] ?: FALLBACK_RULES.vkd3dChains[name.trim()].orEmpty()
    }

    @JvmStatic
    @JvmOverloads
    fun getDefaultDriverRepos(context: Context? = null): List<DriverRepoConfig> {
        val repos = loadRules(context).defaultDriverRepos
        return repos.ifEmpty { FALLBACK_RULES.defaultDriverRepos }
    }

    @JvmStatic
    @JvmOverloads
    fun getDefaultContentsUrl(context: Context? = null): String {
        return loadRules(context).defaultContentsUrl.ifBlank { DEFAULT_CONTENTS_URL }
    }

    private fun loadCachedRemoteRules(context: Context) {
        remoteCacheChecked = true
        runCatching {
            val file = File(context.filesDir, CACHE_HARDWARE_RULES_FILENAME)
            if (!file.isFile) return
            val parsed = parseHardwareRulesJson(file.readText(StandardCharsets.UTF_8))
            if (parsed != null) {
                cachedRemoteRules = parsed
            }
        }
    }

    private fun isRemoteRulesAcceptable(base: HardwareRulesBundle, remote: HardwareRulesBundle): Boolean {
        if (remote.schemaVersion < base.schemaVersion) return false
        val baseUpdatedAt = base.updatedAt.trim()
        val remoteUpdatedAt = remote.updatedAt.trim()
        if (baseUpdatedAt.isNotEmpty() && remoteUpdatedAt.isNotEmpty() && remoteUpdatedAt < baseUpdatedAt) {
            return false
        }
        return true
    }

    private fun mergeRules(base: HardwareRulesBundle, overlay: HardwareRulesBundle): HardwareRulesBundle {
        return HardwareRulesBundle(
            schemaVersion = maxOf(base.schemaVersion, overlay.schemaVersion),
            updatedAt = overlay.updatedAt.ifBlank { base.updatedAt },
            defaultContentsUrl = overlay.defaultContentsUrl.ifBlank { base.defaultContentsUrl },
            defaultDriverRepos = overlay.defaultDriverRepos.ifEmpty { base.defaultDriverRepos },
            turnipSysmemPatterns = overlay.turnipSysmemPatterns.ifEmpty { base.turnipSysmemPatterns },
            dxvkChains = LinkedHashMap(base.dxvkChains).apply { putAll(overlay.dxvkChains) },
            vkd3dChains = LinkedHashMap(base.vkd3dChains).apply { putAll(overlay.vkd3dChains) },
            preferredDrivers = LinkedHashMap(base.preferredDrivers).apply { putAll(overlay.preferredDrivers) },
            alternativeDrivers = LinkedHashMap(base.alternativeDrivers).apply { putAll(overlay.alternativeDrivers) },
            verifiedRendererPatterns = LinkedHashMap(base.verifiedRendererPatterns).apply {
                putAll(overlay.verifiedRendererPatterns)
            }
        )
    }

    private fun parseStringListMap(obj: JSONObject?): Map<String, List<String>> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<String, List<String>>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            val key = iter.next().trim()
            if (key.isEmpty()) continue
            val arr = obj.optJSONArray(key) ?: continue
            val values = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty()) values.add(item)
            }
            if (values.isNotEmpty()) result[key] = values
        }
        return result
    }

    private fun parseRendererPatternMap(obj: JSONObject?): Map<GpuFamily, List<Regex>> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<GpuFamily, List<Regex>>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            val key = iter.next().trim()
            val family = GpuFamily.entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: continue
            val arr = obj.optJSONArray(key) ?: continue
            val patterns = ArrayList<Regex>(arr.length())
            for (i in 0 until arr.length()) {
                val pat = arr.optString(i, "").trim()
                if (pat.isNotEmpty()) {
                    runCatching { Regex(pat) }.getOrNull()?.let { patterns.add(it) }
                }
            }
            if (patterns.isNotEmpty()) result[family] = patterns
        }
        return result
    }

    private fun parseDriverMap(obj: JSONObject?): Map<GpuFamily, List<DriverSpec>> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<GpuFamily, List<DriverSpec>>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            val key = iter.next().trim()
            val family = GpuFamily.entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: continue
            val arr = obj.optJSONArray(key) ?: continue
            result[family] = parseDriverSpecArray(arr)
        }
        return result
    }

    private fun parseDriverSpecArray(arr: JSONArray): List<DriverSpec> {
        val list = ArrayList<DriverSpec>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val idOrToken = item.optString("idOrToken", "").trim()
            if (idOrToken.isEmpty()) continue
            val displayName = item.optString("displayName", idOrToken).trim().ifEmpty { idOrToken }
            val assetFileHint = item.optString("assetFileHint", "").trim()
            val repoHint = item.optString("repoHint", "").trim()
            val isProprietary = item.optBoolean("isProprietary", false)
            list.add(
                DriverSpec(
                    idOrToken = idOrToken,
                    displayName = displayName,
                    assetFileHint = assetFileHint,
                    repoHint = repoHint,
                    isProprietary = isProprietary
                )
            )
        }
        return list
    }

    /**
     * Maps kernel-reported `MemTotal` (in MB, which omits carveout/modem/DSP reserved memory)
     * to the device's nominal physical RAM tier in GB (e.g. ~15,100 MB -> 16 GB, ~11,200 MB -> 12 GB,
     * ~7,400 MB -> 8 GB, ~22,800 MB -> 24 GB).
     */
    @JvmStatic
    fun estimatePhysicalRamGb(totalRamMb: Long): Int {
        if (totalRamMb <= 0L) return 0
        return when (totalRamMb) {
            in 3072L..4607L -> 4
            in 4608L..6655L -> 6
            in 6656L..8704L -> 8
            in 10240L..13799L -> 12
            in 13800L..16896L -> 16
            in 16897L..19456L -> 18
            in 19457L..25600L -> 24
            in 25601L..33792L -> 32
            else -> ((totalRamMb + 512L) / 1024L).toInt().coerceAtLeast(1)
        }
    }

    @JvmStatic
    fun detectHardware(context: Context?): HardwareProfile {
        rememberAppContext(context)
        val renderer = runCatching {
            GPUInformation.getRenderer(null, context).orEmpty()
        }.getOrDefault("")
        val manufacturer = runCatching { Build.MANUFACTURER.orEmpty() }.getOrDefault("")
        val socModel = runCatching {
            if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.orEmpty() else ""
        }.getOrDefault("")
        val totalRamMb = readTotalRamMb(context)
        val freqs = readCoreMaxFreqKhz()
        return classifyHardware(renderer, manufacturer, totalRamMb, freqs, socModel)
    }

    @JvmStatic
    @JvmOverloads
    fun classifyHardware(
        renderer: String,
        manufacturer: String,
        totalRamMb: Long,
        coreMaxFreqKhz: IntArray,
        socModel: String = ""
    ): HardwareProfile {
        val gpuFamily = classifyGpuFamily(renderer, manufacturer, socModel)
        val perfCores = countPerfCores(coreMaxFreqKhz)
        val needsSysmem = needsTurnipSysmemForRenderer(renderer)
        return HardwareProfile(
            gpuFamily = gpuFamily,
            gpuRenderer = renderer.trim(),
            manufacturer = manufacturer.trim(),
            totalRamMb = totalRamMb,
            coreMaxFreqKhz = coreMaxFreqKhz.copyOf(),
            perfCoreCount = perfCores,
            needsTurnipSysmem = needsSysmem
        )
    }

    @JvmStatic
    @JvmOverloads
    fun classifyGpuFamily(
        renderer: String?,
        manufacturer: String? = "",
        socModel: String? = ""
    ): GpuFamily {
        val r = renderer.orEmpty().lowercase(Locale.ROOT)
        val m = manufacturer.orEmpty().lowercase(Locale.ROOT)
        val soc = socModel.orEmpty().lowercase(Locale.ROOT)

        val adrenoFamilyBySoc = when {
            soc.contains("sm8975") -> GpuFamily.ADRENO_85X
            soc.contains("sm8950") -> GpuFamily.ADRENO_845
            soc.contains("sm8850") || soc.contains("sm8750") -> GpuFamily.ADRENO_83X
            soc.contains("sm8735") -> GpuFamily.ADRENO_825
            else -> null
        }

        if (r.contains("adreno") || adrenoFamilyBySoc != null) {
            return when {
                ADRENO_85X_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_85X
                ADRENO_845_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_845
                ADRENO_84X_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_84X
                ADRENO_83X_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_83X
                ADRENO_825_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_825
                ADRENO_810_812_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_810_812
                ADRENO_740_REGEX.containsMatchIn(r) && m.contains("samsung") -> GpuFamily.ADRENO_740_SAMSUNG_ONEUI
                ADRENO_710_720_732_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_710_720_732
                ADRENO_7XX_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_7XX_FLAGSHIP
                ADRENO_6XX_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_6XX
                adrenoFamilyBySoc != null -> adrenoFamilyBySoc
                else -> GpuFamily.GENERIC_LOW_END
            }
        }
        if (r.contains("xclipse") || r.contains("rdna") || soc.contains("s5e9965")) return GpuFamily.XCLIPSE_RDNA
        if (isArmMaliFamily(r) || soc.contains("mt69") || soc.contains("mt68")) return GpuFamily.MALI_IMMORTALIS
        return GpuFamily.GENERIC_LOW_END
    }

    @JvmStatic
    fun isArmMaliFamily(renderer: String?): Boolean =
        GpuFamilyClassifier.isArmMaliFamily(renderer)

    @JvmStatic
    fun isTurnipCapable(gpuFamily: GpuFamily): Boolean = when (gpuFamily) {
        GpuFamily.ADRENO_85X,
        GpuFamily.ADRENO_845,
        GpuFamily.ADRENO_84X,
        GpuFamily.ADRENO_83X,
        GpuFamily.ADRENO_825,
        GpuFamily.ADRENO_740_SAMSUNG_ONEUI,
        GpuFamily.ADRENO_7XX_FLAGSHIP,
        GpuFamily.ADRENO_6XX -> true
        else -> false
    }

    @JvmStatic
    fun isTurnipDriverName(version: String?): Boolean {
        val lower = version.orEmpty().trim().lowercase(Locale.ROOT)
        return lower.contains("turnip") ||
            lower.startsWith("tu-") ||
            lower.startsWith("mesa-turnip") ||
            lower.contains("rutabaga")
    }

    /**
     * Exact-model guard for driver replacement recommendations. Returns true only when
     * [renderer] matches a verified model allowlist entry for [gpuFamily]. Non-Turnip-capable
     * families (which already default to System Vulkan) and families without an allowlist
     * entry return false, so AUTO mode recommends System Vulkan.
     */
    @JvmStatic
    fun isGpuModelVerifiedForDriver(renderer: String?, gpuFamily: GpuFamily): Boolean {
        if (!isTurnipCapable(gpuFamily)) return false
        val patterns = loadRules(null).verifiedRendererPatterns[gpuFamily]
        if (patterns.isNullOrEmpty()) return false
        val normalized = renderer.orEmpty().trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        return patterns.any { it.containsMatchIn(normalized) }
    }

    @JvmStatic
    fun isGpuModelVerifiedForDriver(hardwareProfile: HardwareProfile): Boolean =
        isGpuModelVerifiedForDriver(hardwareProfile.gpuRenderer, hardwareProfile.gpuFamily)

    @JvmStatic
    fun isProprietaryDriverVersion(version: String?): Boolean {
        val trimmed = version.orEmpty().trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.equals("System", ignoreCase = true)) return true
        val lower = trimmed.lowercase(Locale.ROOT)
        return lower.contains("qualcomm") || PROPRIETARY_QCOM_REGEX.containsMatchIn(trimmed)
    }

    /**
     * TRUE ONLY for Adreno GPUs whose Turnip GMEM path is known broken/unstable
     * (data-driven via `turnipSysmemRendererPatterns` in `prism_hardware_rules.json`):
     * - Adreno 830 / 83x / 829 (whitebelyash release notes: GMEM write page faults / hangs)
     * - Adreno 810 / 812 (sysmem-only experimental Gen8)
     * - Adreno 710 / 720 / 722 (Termux/Vauzi-17 sysmem-only patches)
     *
     * Explicitly FALSE for Adreno 840, 850, 825, 730, 735, 740, 750, 6xx, Xclipse, and Mali.
     */
    @JvmStatic
    fun needsTurnipSysmemForRenderer(renderer: String?): Boolean {
        val r = renderer.orEmpty().lowercase(Locale.ROOT)
        if (!r.contains("adreno")) return false
        val patterns = loadRules(null).turnipSysmemPatterns
        return patterns.any { it.containsMatchIn(r) }
    }

    @JvmStatic
    fun preferredDriversFor(gpuFamily: GpuFamily): List<DriverSpec> {
        val rules = loadRules(null)
        return rules.preferredDrivers[gpuFamily]
            ?: FALLBACK_RULES.preferredDrivers[gpuFamily]
            ?: listOf(SYSTEM_DRIVER_SPEC)
    }

    @JvmStatic
    fun alternativeDriversFor(gpuFamily: GpuFamily): List<DriverSpec> {
        val rules = loadRules(null)
        return rules.alternativeDrivers[gpuFamily].orEmpty()
    }

    private data class InstalledDriverCandidate(
        val folderId: String,
        val aliases: List<String>
    )

    @JvmStatic
    @JvmOverloads
    fun resolveInstalledDriver(
        context: Context?,
        gpuFamily: GpuFamily,
        installedDrivers: List<String>? = null
    ): ComponentResolution {
        rememberAppContext(context)
        val rules = loadRules(context)
        val preferred = rules.preferredDrivers[gpuFamily]
            ?: FALLBACK_RULES.preferredDrivers[gpuFamily]
            ?: listOf(SYSTEM_DRIVER_SPEC)
        val topSpec = preferred.firstOrNull()
        if (topSpec == null || topSpec.idOrToken.equals("System", ignoreCase = true)) {
            return ComponentResolution(
                selectedVersion = SYSTEM_DRIVER,
                preferredVersion = SYSTEM_DRIVER,
                isOptimalInstalled = true,
                supportsAsync = false,
                missingDownloadHint = ""
            )
        }

        val candidates: List<InstalledDriverCandidate> = when {
            installedDrivers != null -> installedDrivers
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { InstalledDriverCandidate(it, listOf(it)) }
            context != null -> enumerateInstalledDriverCandidates(context)
            else -> emptyList()
        }

        for ((index, spec) in preferred.withIndex()) {
            val matched = findMatchingDriverCandidate(spec, candidates)
            if (matched != null) {
                val isTopPreference = index == 0
                val topHint = topSpec.assetFileHint.ifEmpty { topSpec.idOrToken }
                return ComponentResolution(
                    selectedVersion = matched.folderId,
                    preferredVersion = topSpec.idOrToken,
                    isOptimalInstalled = isTopPreference,
                    supportsAsync = false,
                    missingDownloadHint = if (isTopPreference) "" else topHint
                )
            }
        }

        val fallback = if (isTurnipCapable(gpuFamily)) BUNDLED_TURNIP_DRIVER else SYSTEM_DRIVER
        return ComponentResolution(
            selectedVersion = fallback,
            preferredVersion = topSpec.idOrToken,
            isOptimalInstalled = false,
            supportsAsync = false,
            missingDownloadHint = topSpec.assetFileHint.ifEmpty { topSpec.idOrToken }
        )
    }

    @JvmStatic
    @JvmOverloads
    fun resolveInstalledDxvk(
        context: Context?,
        preferredChain: List<String>,
        gpuFamily: GpuFamily,
        isUnity: Boolean,
        bundledFallback: String,
        installedDxvk: List<String>? = null
    ): ComponentResolution {
        rememberAppContext(context)
        val baseFallback = bundledFallback.trim().ifEmpty { "3.2.1" }
        val safeFallback = when (gpuFamily) {
            GpuFamily.ADRENO_6XX,
            GpuFamily.MALI_IMMORTALIS,
            GpuFamily.GENERIC_LOW_END -> "1.10.3"
            else -> baseFallback
        }

        val rawChain = when (gpuFamily) {
            GpuFamily.ADRENO_6XX -> getDxvkChain(DXVK_CHAIN_ADRENO_6XX, context)
            GpuFamily.MALI_IMMORTALIS,
            GpuFamily.GENERIC_LOW_END -> {
                val alreadyLegacy = preferredChain.isNotEmpty() && preferredChain.all { v ->
                    val l = v.lowercase(Locale.ROOT)
                    l.contains("sarek") || l.startsWith("1.") || l.startsWith("11.1-sarek")
                }
                if (alreadyLegacy) preferredChain else getDxvkChain(DXVK_CHAIN_LEGACY_VULKAN, context)
            }
            else -> preferredChain
        }

        // Upstream doitsujin/dxvk v3.2.1 fixed a Turnip Unity crash affecting 3.1.* builds:
        // never allow DXVK 3.1.* on Turnip-capable GPUs for Unity games.
        val blockDxvk31 = isUnity && isTurnipCapable(gpuFamily)
        val effectiveChain = rawChain
            .map { it.trim() }
            .filter { it.isNotEmpty() && (!blockDxvk31 || !isDxvk31Series(it)) }
            .distinct()

        val installed = when {
            installedDxvk != null -> installedDxvk.map { it.trim() }.filter { it.isNotEmpty() }
            context != null -> queryInstalledContentVersions(context, ContentProfile.ContentType.CONTENT_TYPE_DXVK)
            else -> emptyList()
        }

        val availableForMatch = buildList {
            addAll(installed)
            if (safeFallback !in installed) add(safeFallback)
        }

        val topPreferred = effectiveChain.firstOrNull() ?: safeFallback
        for (wanted in effectiveChain) {
            val matched = findMatchingVersion(wanted, availableForMatch, ContentProfile.ContentType.CONTENT_TYPE_DXVK)
            if (matched != null) {
                return ComponentResolution(
                    selectedVersion = matched,
                    preferredVersion = topPreferred,
                    isOptimalInstalled = true,
                    supportsAsync = supportsAsyncDxvkVersion(matched),
                    missingDownloadHint = ""
                )
            }
        }

        val topPreferredNorm = normalizeComponentToken(topPreferred)
        val fallbackNorm = normalizeComponentToken(safeFallback)
        val bundledArm64ecEquivalent = topPreferredNorm.endsWith("arm64ec") &&
            topPreferredNorm.removeSuffix("arm64ec") == fallbackNorm
        val optimalAlready = effectiveChain.isEmpty() ||
            topPreferredNorm == fallbackNorm ||
            bundledArm64ecEquivalent ||
            ContentsManager.normalizeVersionKey(topPreferred, ContentProfile.ContentType.CONTENT_TYPE_DXVK) ==
            ContentsManager.normalizeVersionKey(safeFallback, ContentProfile.ContentType.CONTENT_TYPE_DXVK)
        return ComponentResolution(
            selectedVersion = safeFallback,
            preferredVersion = topPreferred,
            isOptimalInstalled = optimalAlready,
            supportsAsync = supportsAsyncDxvkVersion(safeFallback),
            missingDownloadHint = if (optimalAlready) "" else topPreferred,
            isBundledFallback = true
        )
    }

    @JvmStatic
    @JvmOverloads
    fun resolveInstalledVkd3d(
        context: Context?,
        preferredChain: List<String>,
        bundledFallback: String,
        installedVkd3d: List<String>? = null
    ): ComponentResolution {
        rememberAppContext(context)
        val safeFallback = bundledFallback.trim().ifEmpty { "None" }
        val effectiveChain = preferredChain
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("None", ignoreCase = true) }
            .distinct()

        if (effectiveChain.isEmpty() && safeFallback.equals("None", ignoreCase = true)) {
            return ComponentResolution(
                selectedVersion = "None",
                preferredVersion = "None",
                isOptimalInstalled = true,
                supportsAsync = false,
                missingDownloadHint = ""
            )
        }

        val installed = when {
            installedVkd3d != null -> installedVkd3d.map { it.trim() }.filter { it.isNotEmpty() }
            context != null -> queryInstalledContentVersions(context, ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
            else -> emptyList()
        }
        val availableForMatch = buildList {
            addAll(installed)
            if (!safeFallback.equals("None", ignoreCase = true) && safeFallback !in installed) {
                add(safeFallback)
            }
        }

        val topPreferred = effectiveChain.firstOrNull() ?: safeFallback
        for (wanted in effectiveChain) {
            val matched = findMatchingVersion(wanted, availableForMatch, ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
            if (matched != null) {
                return ComponentResolution(
                    selectedVersion = matched,
                    preferredVersion = topPreferred,
                    isOptimalInstalled = true,
                    supportsAsync = false,
                    missingDownloadHint = ""
                )
            }
        }

        val optimalAlready = effectiveChain.isEmpty() ||
            normalizeComponentToken(topPreferred) == normalizeComponentToken(safeFallback) ||
            ContentsManager.normalizeVersionKey(topPreferred, ContentProfile.ContentType.CONTENT_TYPE_VKD3D) ==
            ContentsManager.normalizeVersionKey(safeFallback, ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
        return ComponentResolution(
            selectedVersion = safeFallback,
            preferredVersion = topPreferred,
            isOptimalInstalled = optimalAlready,
            supportsAsync = false,
            missingDownloadHint = if (optimalAlready) "" else topPreferred
        )
    }

    @JvmStatic
    fun resolveMaxDeviceMemoryMb(totalRamMb: Long, vramTier: VramTier): Int {
        // Unknown RAM defaults to conservative 8 GB tier to prevent LMKD kills.
        val physGb = estimatePhysicalRamGb(totalRamMb).let { if (it <= 0) 8 else it }
        return when {
            physGb <= 6 -> when (vramTier) {
                VramTier.LIGHT -> 2048
                VramTier.STANDARD -> 2048
                VramTier.HEAVY_3D -> 3072
                VramTier.ULTRA_3A -> 3072
            }
            physGb <= 8 -> when (vramTier) {
                VramTier.LIGHT -> 2048
                VramTier.STANDARD -> 3072
                VramTier.HEAVY_3D -> 4096
                VramTier.ULTRA_3A -> 4096
            }
            physGb <= 12 -> when (vramTier) {
                VramTier.LIGHT -> 2048
                VramTier.STANDARD -> 4096
                VramTier.HEAVY_3D -> 6144
                VramTier.ULTRA_3A -> 6144
            }
            else -> when (vramTier) {
                VramTier.LIGHT -> 2048
                VramTier.STANDARD -> 4096
                VramTier.HEAVY_3D -> 6144
                VramTier.ULTRA_3A -> 8192
            }
        }
    }

    @JvmStatic
    fun resolveCpuAffinity(coreMaxFreqKhz: IntArray, profile: CpuAffinityProfile): Pair<String, String> {
        if (profile == CpuAffinityProfile.ALL_CORES) return "" to ""
        val n = coreMaxFreqKhz.size
        if (n <= 0) return "" to ""

        if (profile == CpuAffinityProfile.PERF_4_CORES) {
            val picked = rankCoresByPerformance(coreMaxFreqKhz)
                .take(minOf(4, n))
                .sorted()
            val maskStr = picked.joinToString(",")
            return maskStr to maskStr
        }

        // BIG_MID_CORES
        if (n <= 4) {
            val all = (0 until n).joinToString(",")
            val wow = if (n >= 2) (1 until n).joinToString(",") else all
            return all to wow
        }

        val positives = coreMaxFreqKhz.filter { it > 0 }
        val maxFreq = positives.maxOrNull() ?: 0
        val minFreq = positives.minOrNull() ?: 0

        // Heterogeneous SoC with a distinct little-core cluster (e.g. 1+3+4, 1+4+3, 1+5+2, 4+4)
        if (maxFreq > 0 && minFreq > 0 && minFreq < (maxFreq * 0.78).toInt()) {
            val nonLittle = coreMaxFreqKhz.indices.filter { coreMaxFreqKhz[it] > minFreq }
            val picked = if (nonLittle.size >= 4) {
                nonLittle.sorted()
            } else {
                rankCoresByPerformance(coreMaxFreqKhz).take(minOf(4, n)).sorted()
            }
            val maskStr = picked.joinToString(",")
            return maskStr to maskStr
        }

        // All-big / Oryon (e.g. 2+6) or homogeneous CPU: keep all cores for 64-bit,
        // while keeping WoW64 on upper perf cores (excluding CPU0 to preserve WoW64 stability).
        val allCores = (0 until n).joinToString(",")
        val wowCount = maxOf(4, n - 2).coerceAtMost(n - 1)
        val wowCores = rankCoresByPerformance(coreMaxFreqKhz)
            .filter { it != 0 }
            .take(wowCount)
            .sorted()
            .joinToString(",")
        return allCores to wowCores
    }

    @JvmStatic
    @JvmOverloads
    fun resolveCompilerThreads(perfCoreCount: Int, capOverride: Int? = null): Int {
        val safePerf = perfCoreCount.coerceAtLeast(1)
        if (capOverride != null && capOverride > 0) {
            return capOverride.coerceIn(1, safePerf)
        }
        return when {
            safePerf <= 2 -> 1
            safePerf <= 4 -> 2
            else -> 4
        }
    }

    @JvmStatic
    fun supportsAsyncDxvkVersion(version: String?): Boolean {
        if (version.isNullOrBlank()) return false
        return version.lowercase(Locale.ROOT).contains("async")
    }

    @JvmStatic
    fun isDxvk31Series(version: String?): Boolean {
        if (version.isNullOrBlank()) return false
        return DXVK_31_REGEX.containsMatchIn(version.trim())
    }

    @JvmStatic
    fun normalizeComponentToken(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.trim().lowercase(Locale.ROOT)
        while (s.endsWith(".zip") || s.endsWith(".wcp") || s.endsWith(".xz") || s.endsWith(".zst") || s.endsWith(".tar")) {
            s = s.substring(0, s.lastIndexOf('.'))
        }
        s = REVISION_TOKEN_REGEX.replace(s, "r$1")
        return NON_ALNUM_REGEX.replace(s, "")
    }

    /**
     * Order-insensitive token key used after variant flags are verified. Driver archives
     * store their display name in meta.json (e.g. "Turnip Gen8 patched V41") which can
     * reorder words relative to the asset filename ("Turnip_Gen8_V41_patched.zip").
     */
    private fun canonicalDriverTokenKey(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        var s = raw.trim().lowercase(Locale.ROOT)
        while (s.endsWith(".zip") || s.endsWith(".wcp") || s.endsWith(".xz") || s.endsWith(".zst") || s.endsWith(".tar")) {
            s = s.substring(0, s.lastIndexOf('.'))
        }
        s = REVISION_TOKEN_REGEX.replace(s, "r$1")
        return NON_ALNUM_REGEX.split(s)
            .filter { it.isNotEmpty() }
            .map { if (it == "patch") "patched" else it }
            .sorted()
    }

    @JvmStatic
    fun countPerfCores(coreMaxFreqKhz: IntArray): Int {
        val n = coreMaxFreqKhz.size
        if (n <= 0) return 4
        if (n <= 4) return n
        val positives = coreMaxFreqKhz.filter { it > 0 }
        val maxFreq = positives.maxOrNull() ?: return n
        val minFreq = positives.minOrNull() ?: return n
        if (minFreq < (maxFreq * 0.78).toInt()) {
            val nonLittle = coreMaxFreqKhz.count { it > minFreq }
            return nonLittle.coerceAtLeast(minOf(4, n))
        }
        return n
    }

    private fun rankCoresByPerformance(coreMaxFreqKhz: IntArray): List<Int> =
        coreMaxFreqKhz.indices.sortedWith(
            compareByDescending<Int> { coreMaxFreqKhz[it] }.thenByDescending { it }
        )

    private fun enumerateInstalledDriverCandidates(context: Context): List<InstalledDriverCandidate> {
        return runCatching {
            val mgr = AdrenotoolsManager(context)
            val recordedUrlsByDriverId = runCatching {
                ContentsManager(context).getRecordedRemoteDriverUrlsByDriverId()
            }.getOrDefault(emptyMap())
            mgr.enumerateRendererDrivers().mapNotNull { id ->
                val cleanId = id?.trim().orEmpty()
                if (cleanId.isEmpty() || cleanId.equals("System", ignoreCase = true)) return@mapNotNull null
                val aliases = linkedSetOf(cleanId)
                val metaName = runCatching { mgr.getDriverName(cleanId) }.getOrDefault("").trim()
                val metaVer = runCatching { mgr.getDriverVersion(cleanId) }.getOrDefault("").trim()
                if (metaName.isNotEmpty()) aliases.add(metaName)
                if (metaVer.isNotEmpty()) aliases.add(metaVer)
                for (url in recordedUrlsByDriverId[cleanId].orEmpty()) {
                    val stem = extractDriverUrlStem(url)
                    if (stem.isNotEmpty()) aliases.add(stem)
                }
                InstalledDriverCandidate(cleanId, aliases.toList())
            }
        }.getOrDefault(emptyList())
    }

    private fun extractDriverUrlStem(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val clean = url.trim().substringBefore('?').substringBefore('#')
        val slash = clean.lastIndexOf('/')
        val fileName = if (slash >= 0 && slash < clean.length - 1) clean.substring(slash + 1) else clean
        val decoded = fileName.replace("%20", " ").trim()
        return if (decoded.endsWith(".zip", ignoreCase = true)) {
            decoded.substring(0, decoded.length - 4).trim()
        } else {
            decoded
        }
    }

    private fun hasVariantToken(text: String, token: String): Boolean {
        val tokens = text.lowercase(Locale.ROOT)
            .removeSuffix(".zip")
            .split(NON_ALNUM_REGEX)
            .filter { it.isNotEmpty() }
        return token in tokens
    }

    private fun containsTokenBounded(haystack: String, needle: String): Boolean {
        if (needle.isEmpty()) return false
        var start = 0
        while (true) {
            val idx = haystack.indexOf(needle, start)
            if (idx < 0) return false
            val end = idx + needle.length
            val prevIsDigit = idx > 0 && needle.first().isDigit() && haystack[idx - 1].isDigit()
            val nextIsDigit = end < haystack.length && needle.last().isDigit() && haystack[end].isDigit()
            if (!prevIsDigit && !nextIsDigit) return true
            start = idx + 1
        }
    }

    private fun findMatchingDriverCandidate(
        spec: DriverSpec,
        candidates: List<InstalledDriverCandidate>
    ): InstalledDriverCandidate? {
        val specNorm = normalizeComponentToken(spec.idOrToken)
        if (specNorm.isEmpty()) return null
        val specAssetNorm = normalizeComponentToken(spec.assetFileHint)
        val specMatchKey = ContentsManager.normalizeDriverMatchKey(spec.idOrToken)
        val specAssetMatchKey = ContentsManager.normalizeDriverMatchKey(spec.assetFileHint)
        val specTokenKeys = listOf(spec.idOrToken, spec.assetFileHint)
            .map { canonicalDriverTokenKey(it) }
            .filter { it.size >= 2 }
            .toSet()
        val specShortNorm = specNorm.removePrefix("turnip")
        val specText = "${spec.idOrToken} ${spec.assetFileHint}"
        val specWantsOneUi = specNorm.contains("oneui") || hasVariantToken(specText, "oneui")
        val specWantsPatched = specNorm.contains("patched") || hasVariantToken(specText, "patched") || hasVariantToken(specText, "patch")
        val specWantsSync = hasVariantToken(specText, "sync")
        val specWantsUnified = hasVariantToken(specText, "unified")

        fun variantMatches(c: InstalledDriverCandidate): Boolean {
            val candText = c.aliases.joinToString(" ")
            val candLower = candText.lowercase(Locale.ROOT)
            val candHasOneUi = candLower.contains("oneui") || hasVariantToken(candText, "oneui")
            if (specWantsOneUi != candHasOneUi) return false
            val candHasPatched = candLower.contains("patched") || hasVariantToken(candText, "patched") || hasVariantToken(candText, "patch")
            if (specWantsPatched != candHasPatched) return false
            val candHasSync = hasVariantToken(candText, "sync")
            if (specWantsSync != candHasSync) return false
            val candHasUnified = hasVariantToken(candText, "unified")
            if (specWantsUnified != candHasUnified) return false
            return true
        }

        // Pass 1: exact normalized match on folder id, asset hint, meta name, or recorded remote URL stem.
        for (c in candidates) {
            if (!variantMatches(c)) continue
            if (c.aliases.any { alias ->
                    val n = normalizeComponentToken(alias)
                    if (n == "turnip2700" && specNorm != "turnip2700") return@any false
                    val mk = ContentsManager.normalizeDriverMatchKey(alias)
                    val tokenKey = canonicalDriverTokenKey(alias)
                    n == specNorm ||
                        (specAssetNorm.isNotEmpty() && n == specAssetNorm) ||
                        (mk.isNotEmpty() && (mk == specMatchKey || (specAssetMatchKey.isNotEmpty() && mk == specAssetMatchKey))) ||
                        (tokenKey.size >= 2 && tokenKey in specTokenKeys)
                }
            ) {
                return c
            }
        }

        // Pass 2: flexible bounded substring match preserving OneUI, Patched & Sync distinctions
        // (e.g. "Mesa Turnip Driver v27.0.0 - Revision 3" or "v27.0.0-R3" matches "Turnip_v27.0.0-R3",
        //  while "Turnip_v26.3.0-R6" does NOT match "Turnip_v26.3.0-R6-Oneui",
        //  and "stable-turnip-V2" does NOT match "stable-turnip-sync-V2").
        val specShortCore = if (specWantsOneUi) specShortNorm.replace("oneui", "") else specShortNorm
        for (c in candidates) {
            if (!variantMatches(c)) continue
            val matched = c.aliases.any { alias ->
                val n = normalizeComponentToken(alias)
                if (n.isEmpty()) return@any false
                // Do not treat generic bundled "turnip2700" as matching specific R2/R3/OneUI releases.
                if (n == "turnip2700" && specNorm != "turnip2700") return@any false
                val nCore = if (specWantsOneUi) n.replace("oneui", "") else n
                containsTokenBounded(n, specNorm) ||
                    (specShortNorm.length >= 6 && containsTokenBounded(n, specShortNorm)) ||
                    (specWantsOneUi && specShortCore.length >= 6 && containsTokenBounded(nCore, specShortCore)) ||
                    (n.length >= 6 && (n.startsWith("v") || n.contains("turnip") || n.contains("rutabaga")) && containsTokenBounded(specNorm, n))
            }
            if (matched) return c
        }
        return null
    }

    private fun findMatchingVersion(
        wanted: String,
        available: List<String>,
        type: ContentProfile.ContentType? = null
    ): String? {
        val wantedTrim = wanted.trim()
        if (wantedTrim.isEmpty()) return null
        // Pass 1: exact case-insensitive match
        available.firstOrNull { it.trim().equals(wantedTrim, ignoreCase = true) }?.let { return it }
        // Pass 2: alphanumeric normalized token match
        val wantedNorm = normalizeComponentToken(wantedTrim)
        if (wantedNorm.isNotEmpty()) {
            available.firstOrNull { normalizeComponentToken(it) == wantedNorm }?.let { return it }
        }
        // Pass 3: ContentsManager normalized version key (strips type prefix like dxvk-/vkd3d- and .wcp/.xz/.zst)
        val wantedKey = ContentsManager.normalizeVersionKey(wantedTrim, type)
        if (wantedKey.isNotEmpty()) {
            available.firstOrNull {
                ContentsManager.normalizeVersionKey(it, type) == wantedKey
            }?.let { return it }
            // Pass 4: order-insensitive exact hyphen-token-set match (aligned with PrismComponentQuickInstaller)
            val wantedTokens = wantedKey.split('-').filter { it.isNotEmpty() }.toSet()
            if (wantedTokens.isNotEmpty()) {
                available.firstOrNull { cand ->
                    val candTokens = ContentsManager.normalizeVersionKey(cand, type)
                        .split('-').filter { it.isNotEmpty() }.toSet()
                    candTokens == wantedTokens
                }?.let { return it }
            }
        }
        return null
    }

    private fun queryInstalledContentVersions(
        context: Context,
        type: ContentProfile.ContentType
    ): List<String> = runCatching {
        val mgr = ContentsManager(context)
        mgr.syncContents()
        mgr.getInstalledProfiles(type)
            ?.mapNotNull { it.verName?.trim()?.takeIf { v -> v.isNotEmpty() } }
            .orEmpty()
    }.getOrDefault(emptyList())

    private fun readTotalRamMb(context: Context?): Long {
        if (context != null) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                if (am != null) {
                    val info = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(info)
                    if (info.totalMem > 0L) return info.totalMem / (1024L * 1024L)
                }
            }
        }
        return runCatching {
            val memInfo = File("/proc/meminfo")
            if (memInfo.isFile) {
                memInfo.useLines { lines ->
                    val line = lines.firstOrNull { it.startsWith("MemTotal:") } ?: return@useLines 0L
                    val kb = Regex("""\d+""").find(line)?.value?.toLongOrNull() ?: 0L
                    kb / 1024L
                }
            } else 0L
        }.getOrDefault(0L)
    }

    private fun readCoreMaxFreqKhz(): IntArray {
        val count = runCatching { Runtime.getRuntime().availableProcessors() }
            .getOrDefault(8)
            .coerceIn(1, 32)
        val freqs = IntArray(count)
        for (i in 0 until count) {
            freqs[i] = runCatching {
                val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                if (f.isFile) f.readText().trim().toIntOrNull() ?: 0 else 0
            }.getOrDefault(0)
        }
        return freqs
    }
}

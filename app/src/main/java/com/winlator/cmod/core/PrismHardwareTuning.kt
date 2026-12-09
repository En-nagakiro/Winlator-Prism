package com.winlator.cmod.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentsManager
import java.io.File
import java.util.Locale

enum class GpuFamily {
    ADRENO_85X,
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

data class ComponentResolution(
    val selectedVersion: String,
    val preferredVersion: String,
    val isOptimalInstalled: Boolean,
    val supportsAsync: Boolean,
    val missingDownloadHint: String
)

/**
 * Hardware-aware driver, DXVK/VKD3D, VRAM, CPU affinity, and Turnip quirk tuning engine.
 * Grounded in primary upstream changelogs (Mesa Turnip, whitebelyash, StevenMXZ, DXVK v3.2.1,
 * VKD3D-Proton, and GameNative device rules).
 */
object PrismHardwareTuning {
    const val REPO_STEVENMXZ_TURNIP = "StevenMXZ/freedreno_turnip-CI"
    const val REPO_WHITEBELYASH_TURNIP = "whitebelyash/AdrenoToolsDrivers"
    const val REPO_SYSTEM = "System"
    const val BUNDLED_TURNIP_DRIVER = "turnip27.0.0"
    const val SYSTEM_DRIVER = "System"

    private val ADRENO_85X_REGEX = Regex("""(?<![0-9])85\d(?![0-9])""")
    private val ADRENO_84X_REGEX = Regex("""(?<![0-9])84\d(?![0-9])""")
    private val ADRENO_83X_REGEX = Regex("""(?<![0-9])(?:83\d|829)(?![0-9])""")
    private val ADRENO_825_REGEX = Regex("""(?<![0-9])825(?![0-9])""")
    private val ADRENO_810_812_REGEX = Regex("""(?<![0-9])(?:810|812)(?![0-9])""")
    private val ADRENO_740_REGEX = Regex("""(?<![0-9])740(?![0-9])""")
    private val ADRENO_710_720_722_REGEX = Regex("""(?<![0-9])(?:710|720|722)(?![0-9])""")
    private val ADRENO_710_720_732_REGEX = Regex("""(?<![0-9])(?:710|720|722|732)(?![0-9])""")
    private val ADRENO_7XX_REGEX = Regex("""(?<![0-9])7\d{2}(?![0-9])""")
    private val ADRENO_6XX_REGEX = Regex("""(?<![0-9])6\d{2}(?![0-9])""")
    private val DXVK_31_REGEX = Regex("""(?<![0-9.])3\.1(?:\.\d+)?(?:$|[^0-9])""")
    private val PROPRIETARY_QCOM_REGEX = Regex("""(?<![0-9])v?8\d{2}\.\d+""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    private val ADRENO_6XX_DXVK_CHAIN = listOf("1.12.0-sarek", "11.1-sarek-async", "3.1-a6xx", "1.10.3-async")
    private val LEGACY_VULKAN_DXVK_CHAIN = listOf("1.12.0-sarek", "1.10.3-async")

    @JvmStatic
    fun detectHardware(context: Context?): HardwareProfile {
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

        if (r.contains("adreno") || soc.contains("sm8735")) {
            return when {
                ADRENO_85X_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_85X
                ADRENO_84X_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_84X
                ADRENO_83X_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_83X
                ADRENO_825_REGEX.containsMatchIn(r) || soc.contains("sm8735") -> GpuFamily.ADRENO_825
                ADRENO_810_812_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_810_812
                ADRENO_740_REGEX.containsMatchIn(r) && m.contains("samsung") -> GpuFamily.ADRENO_740_SAMSUNG_ONEUI
                ADRENO_710_720_732_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_710_720_732
                ADRENO_7XX_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_7XX_FLAGSHIP
                ADRENO_6XX_REGEX.containsMatchIn(r) -> GpuFamily.ADRENO_6XX
                else -> GpuFamily.GENERIC_LOW_END
            }
        }
        if (r.contains("xclipse") || r.contains("rdna")) return GpuFamily.XCLIPSE_RDNA
        if (isArmMaliFamily(r)) return GpuFamily.MALI_IMMORTALIS
        return GpuFamily.GENERIC_LOW_END
    }

    @JvmStatic
    fun isArmMaliFamily(renderer: String?): Boolean {
        if (renderer.isNullOrBlank()) return false
        val lower = renderer.lowercase(Locale.ROOT)
        return lower.contains("mali") || lower.contains("immortalis")
    }

    @JvmStatic
    fun isTurnipCapable(gpuFamily: GpuFamily): Boolean = when (gpuFamily) {
        GpuFamily.ADRENO_85X,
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

    @JvmStatic
    fun isProprietaryDriverVersion(version: String?): Boolean {
        val trimmed = version.orEmpty().trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.equals("System", ignoreCase = true)) return true
        val lower = trimmed.lowercase(Locale.ROOT)
        return lower.contains("qualcomm") || PROPRIETARY_QCOM_REGEX.containsMatchIn(trimmed)
    }

    /**
     * TRUE ONLY for Adreno GPUs whose Turnip GMEM path is known broken/unstable:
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
        return ADRENO_83X_REGEX.containsMatchIn(r) ||
            ADRENO_810_812_REGEX.containsMatchIn(r) ||
            ADRENO_710_720_722_REGEX.containsMatchIn(r)
    }

    @JvmStatic
    fun preferredDriversFor(gpuFamily: GpuFamily): List<DriverSpec> = when (gpuFamily) {
        GpuFamily.ADRENO_85X -> listOf(
            DriverSpec("Turnip-Rutabaga-v3", "Turnip Rutabaga v3", "Turnip-Rutabaga-v3.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.ADRENO_84X -> listOf(
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("Turnip_Gen8_V39_Patched", "Turnip Gen8 V39 Patched", "Turnip_Gen8_V39_Patched.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("mainline-turnip-V32", "Mainline Turnip V32", "mainline-turnip-V32.zip", REPO_WHITEBELYASH_TURNIP)
        )
        GpuFamily.ADRENO_83X -> listOf(
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("Turnip_Gen8_V39_Patched", "Turnip Gen8 V39 Patched", "Turnip_Gen8_V39_Patched.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("mainline-turnip-V32", "Mainline Turnip V32", "mainline-turnip-V32.zip", REPO_WHITEBELYASH_TURNIP)
        )
        GpuFamily.ADRENO_825 -> listOf(
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("Turnip_Gen8_V39_Patched", "Turnip Gen8 V39 Patched", "Turnip_Gen8_V39_Patched.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.ADRENO_810_812 -> listOf(
            DriverSpec("System", "System Vulkan", "", REPO_SYSTEM, isProprietary = true)
        )
        GpuFamily.ADRENO_740_SAMSUNG_ONEUI -> listOf(
            DriverSpec("Turnip_v26.3.0-R6-Oneui", "Turnip v26.3.0-R6 OneUI", "Turnip_v26.3.0-R6-Oneui.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("Turnip_v27.0.0-R2-Oneui", "Turnip v27.0.0-R2 OneUI", "Turnip_v27.0.0-R2-Oneui.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.ADRENO_7XX_FLAGSHIP -> listOf(
            DriverSpec("Turnip_v26.3.0-R6", "Turnip v26.3.0-R6", "Turnip_v26.3.0-R6.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("stable-turnip-V2", "Stable Turnip V2", "stable-turnip-V2.zip", REPO_WHITEBELYASH_TURNIP),
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.ADRENO_710_720_732 -> listOf(
            DriverSpec("System", "System Vulkan", "", REPO_SYSTEM, isProprietary = true)
        )
        GpuFamily.ADRENO_6XX -> listOf(
            DriverSpec("Turnip_v26.3.0-R6", "Turnip v26.3.0-R6", "Turnip_v26.3.0-R6.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("stable-turnip-V2", "Stable Turnip V2", "stable-turnip-V2.zip", REPO_WHITEBELYASH_TURNIP),
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.XCLIPSE_RDNA,
        GpuFamily.MALI_IMMORTALIS,
        GpuFamily.GENERIC_LOW_END -> listOf(
            DriverSpec("System", "System Vulkan", "", REPO_SYSTEM, isProprietary = true)
        )
    }

    @JvmStatic
    fun alternativeDriversFor(gpuFamily: GpuFamily): List<DriverSpec> = when (gpuFamily) {
        GpuFamily.ADRENO_85X -> listOf(
            DriverSpec("v891.17", "Qualcomm v891.17 (A8xx)", "v891.17.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true),
            DriverSpec("System", "System Vulkan", "", REPO_SYSTEM, isProprietary = true)
        )
        GpuFamily.ADRENO_84X,
        GpuFamily.ADRENO_83X -> listOf(
            DriverSpec("v891.17", "Qualcomm v891.17 (A8xx)", "v891.17.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true),
            DriverSpec("Turnip-Rutabaga-v3", "Turnip Rutabaga v3", "Turnip-Rutabaga-v3.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.ADRENO_825 -> listOf(
            DriverSpec("v891.17", "Qualcomm v891.17 (A8xx)", "v891.17.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true),
            DriverSpec("System", "System Vulkan", "", REPO_SYSTEM, isProprietary = true)
        )
        GpuFamily.ADRENO_810_812 -> listOf(
            DriverSpec("Turnip_v27.0.0-R3", "Turnip v27.0.0-R3 (sysmem)", "Turnip_v27.0.0-R3.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("v891.17", "Qualcomm v891.17 (A8xx)", "v891.17.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true)
        )
        GpuFamily.ADRENO_740_SAMSUNG_ONEUI -> listOf(
            DriverSpec("v886.6", "Qualcomm v886.6 (A7xx)", "v886.6.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true),
            DriverSpec("stable-turnip-V2", "Stable Turnip V2", "stable-turnip-V2.zip", REPO_WHITEBELYASH_TURNIP)
        )
        GpuFamily.ADRENO_7XX_FLAGSHIP -> listOf(
            DriverSpec("v886.6", "Qualcomm v886.6 (A7xx)", "v886.6.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true),
            DriverSpec("Turnip-Rutabaga-v3", "Turnip Rutabaga v3", "Turnip-Rutabaga-v3.zip", REPO_STEVENMXZ_TURNIP)
        )
        GpuFamily.ADRENO_710_720_732 -> listOf(
            DriverSpec("Turnip_v26.3.0-R6", "Turnip v26.3.0-R6 (sysmem)", "Turnip_v26.3.0-R6.zip", REPO_STEVENMXZ_TURNIP),
            DriverSpec("v886.6", "Qualcomm v886.6 (A7xx)", "v886.6.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true)
        )
        GpuFamily.ADRENO_6XX -> listOf(
            DriverSpec("v863.1", "Qualcomm v863.1 (A6xx/A7xx)", "v863.1.zip", REPO_STEVENMXZ_TURNIP, isProprietary = true),
            DriverSpec("System", "System Vulkan", "", REPO_SYSTEM, isProprietary = true)
        )
        GpuFamily.XCLIPSE_RDNA,
        GpuFamily.MALI_IMMORTALIS,
        GpuFamily.GENERIC_LOW_END -> emptyList()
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
        val preferred = preferredDriversFor(gpuFamily)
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

        for (spec in preferred) {
            val matched = findMatchingDriverCandidate(spec, candidates)
            if (matched != null) {
                return ComponentResolution(
                    selectedVersion = matched.folderId,
                    preferredVersion = topSpec.idOrToken,
                    isOptimalInstalled = true,
                    supportsAsync = false,
                    missingDownloadHint = ""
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
        val baseFallback = bundledFallback.trim().ifEmpty { "2.3.1" }
        val safeFallback = when (gpuFamily) {
            GpuFamily.ADRENO_6XX,
            GpuFamily.MALI_IMMORTALIS,
            GpuFamily.GENERIC_LOW_END -> "1.10.3"
            else -> baseFallback
        }

        val rawChain = when (gpuFamily) {
            GpuFamily.ADRENO_6XX -> ADRENO_6XX_DXVK_CHAIN
            GpuFamily.MALI_IMMORTALIS,
            GpuFamily.GENERIC_LOW_END -> {
                val alreadyLegacy = preferredChain.isNotEmpty() && preferredChain.all { v ->
                    val l = v.lowercase(Locale.ROOT)
                    l.contains("sarek") || l.startsWith("1.") || l.startsWith("11.1-sarek")
                }
                if (alreadyLegacy) preferredChain else LEGACY_VULKAN_DXVK_CHAIN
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
            val matched = findMatchingVersion(wanted, availableForMatch)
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

        val optimalAlready = effectiveChain.isEmpty() ||
            normalizeComponentToken(topPreferred) == normalizeComponentToken(safeFallback)
        return ComponentResolution(
            selectedVersion = safeFallback,
            preferredVersion = topPreferred,
            isOptimalInstalled = optimalAlready,
            supportsAsync = supportsAsyncDxvkVersion(safeFallback),
            missingDownloadHint = if (optimalAlready) "" else topPreferred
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
            val matched = findMatchingVersion(wanted, availableForMatch)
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
            normalizeComponentToken(topPreferred) == normalizeComponentToken(safeFallback)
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
        val ram = if (totalRamMb <= 0L) 8192L else totalRamMb
        return when {
            ram <= 6656L -> when (vramTier) {
                VramTier.LIGHT -> 2048
                VramTier.STANDARD -> 2048
                VramTier.HEAVY_3D -> 3072
                VramTier.ULTRA_3A -> 3072
            }
            ram <= 9728L -> when (vramTier) {
                VramTier.LIGHT -> 2048
                VramTier.STANDARD -> 3072
                VramTier.HEAVY_3D -> 4096
                VramTier.ULTRA_3A -> 4096
            }
            ram <= 13824L -> when (vramTier) {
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
        return NON_ALNUM_REGEX.replace(
            raw.trim().removeSuffix(".zip").removeSuffix(".wcp").lowercase(Locale.ROOT),
            ""
        )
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
            mgr.enumerateRendererDrivers().mapNotNull { id ->
                val cleanId = id?.trim().orEmpty()
                if (cleanId.isEmpty() || cleanId.equals("System", ignoreCase = true)) return@mapNotNull null
                val aliases = linkedSetOf(cleanId)
                val metaName = runCatching { mgr.getDriverName(cleanId) }.getOrDefault("").trim()
                val metaVer = runCatching { mgr.getDriverVersion(cleanId) }.getOrDefault("").trim()
                if (metaName.isNotEmpty()) aliases.add(metaName)
                if (metaVer.isNotEmpty()) aliases.add(metaVer)
                InstalledDriverCandidate(cleanId, aliases.toList())
            }
        }.getOrDefault(emptyList())
    }

    private fun findMatchingDriverCandidate(
        spec: DriverSpec,
        candidates: List<InstalledDriverCandidate>
    ): InstalledDriverCandidate? {
        val specNorm = normalizeComponentToken(spec.idOrToken)
        if (specNorm.isEmpty()) return null
        val specAssetNorm = normalizeComponentToken(spec.assetFileHint)
        val specShortNorm = specNorm.removePrefix("turnip")
        val specWantsOneUi = specNorm.contains("oneui")
        val specWantsPatched = specNorm.contains("patched") || specNorm.contains("patch")

        // Pass 1: exact normalized match on folder id, asset hint, or meta name.
        for (c in candidates) {
            if (c.aliases.any { alias ->
                    val n = normalizeComponentToken(alias)
                    n == specNorm || (specAssetNorm.isNotEmpty() && n == specAssetNorm)
                }
            ) {
                return c
            }
        }

        // Pass 2: flexible substring match preserving OneUI & Patched distinctions
        // (e.g. "Turnip v27.0.0-R3" or "v27.0.0-R3" matches "Turnip_v27.0.0-R3",
        //  while "Turnip_v26.3.0-R6" does NOT match "Turnip_v26.3.0-R6-Oneui").
        for (c in candidates) {
            val matched = c.aliases.any { alias ->
                val n = normalizeComponentToken(alias)
                if (n.isEmpty()) return@any false
                // Do not treat generic bundled "turnip2700" as matching specific R2/R3/OneUI releases.
                if (n == "turnip2700" && specNorm != "turnip2700") return@any false
                val candHasOneUi = n.contains("oneui")
                if (specWantsOneUi != candHasOneUi) return@any false
                val candHasPatched = n.contains("patched") || n.contains("patch")
                if (specWantsPatched != candHasPatched) return@any false
                n.contains(specNorm) ||
                    (specShortNorm.length >= 6 && n.contains(specShortNorm)) ||
                    (specNorm.contains(n) && n.length >= 6 && (n.startsWith("v") || n.contains("turnip") || n.contains("rutabaga")))
            }
            if (matched) return c
        }
        return null
    }

    private fun findMatchingVersion(wanted: String, available: List<String>): String? {
        val wantedTrim = wanted.trim()
        if (wantedTrim.isEmpty()) return null
        available.firstOrNull { it.equals(wantedTrim, ignoreCase = true) }?.let { return it }
        val wantedNorm = normalizeComponentToken(wantedTrim)
        if (wantedNorm.isEmpty()) return null
        return available.firstOrNull { normalizeComponentToken(it) == wantedNorm }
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

package com.winlator.cmod.ui.report

import android.content.Context
import android.os.Build
import android.util.Log
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.config.GraphicsDriverConfigParser
import com.winlator.cmod.core.ComponentResolution
import com.winlator.cmod.core.CpuAffinityProfile
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.GitHubMirrorManager
import com.winlator.cmod.core.GpuFamily
import com.winlator.cmod.core.HardwareProfile
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.core.PrismCrashRecovery
import com.winlator.cmod.core.PrismGameCompatEngine
import com.winlator.cmod.core.PrismHardwareTuning
import com.winlator.cmod.core.PrismPeInspector
import com.winlator.cmod.core.VramTier
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.inputcontrols.InputControlsManager
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class PresetCategory(val id: String) {
    INDIE_LIGHT("indie"),
    GALGAME_VN("galgame"),
    RETRO_STRATEGY("retro"),
    POPULAR_3D_STEAM("3d");

    companion object {
        @JvmStatic
        fun fromId(id: String?): PresetCategory? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
    }
}

enum class SocTier(val id: String) {
    AUTO("auto"),
    SNAPDRAGON_TURNIP("adreno_turnip"),
    SNAPDRAGON_8_ELITE("adreno_8_elite"),
    XCLIPSE_RDNA("xclipse_rdna"),
    MALI_DIMENSITY("mali_dimensity"),
    GENERIC_LOW_END("generic_low_end");

    companion object {
        @JvmStatic
        fun fromId(id: String?): SocTier =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: AUTO
    }
}

enum class ControlStyle(val id: String) {
    DIRECT_TOUCH("touch"),
    GAMEPAD("gamepad"),
    RELATIVE_MOUSE("relative");

    companion object {
        @JvmStatic
        fun fromId(id: String?): ControlStyle =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: GAMEPAD
    }
}

enum class TuningArchetype(val id: String, val labelCn: String) {
    PARRY_ACTION_2D("parry_action_2d", "2D 弹反动作"),
    METROIDVANIA_PLATFORMER_2D("metroidvania_2d", "2D 类银河 / 平台跳跃"),
    PARRY_SOULSLIKE_3D("parry_soulslike_3d", "3D 魂系弹反动作"),
    STYLISH_ACTION_3D("stylish_action_3d", "3D 动作连招 / 开放世界"),
    FPS_TPS_LOW_LATENCY("fps_tps_low_latency", "第一 / 第三人称射击"),
    ISOMETRIC_ACTION_SHMUP("isometric_action_shmup", "俯视角动作 / 肉鸽弹幕"),
    JRPG_CLASSIC_GAMEPAD("jrpg_classic_gamepad", "回合制 JRPG / 经典手柄"),
    UNITY_SIM_STRATEGY("unity_sim_strategy", "Unity 模拟 / 策略"),
    MODERN_DX_STRATEGY("modern_dx_strategy", "现代策略 / 建造模拟"),
    RETRO_DDRAW_OPENGL("retro_ddraw_opengl", "复古 DDraw / OpenGL"),
    VISUAL_NOVEL_GALGAME("visual_novel_galgame", "视觉小说 / Galgame");

    companion object {
        @JvmStatic
        fun fromId(id: String?): TuningArchetype? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
    }
}

enum class EvidenceTier(val id: String) {
    VERIFIED_COMMUNITY("verified_community"),
    ENGINE_BASELINE("engine_baseline");

    companion object {
        @JvmStatic
        fun fromId(id: String?): EvidenceTier =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: ENGINE_BASELINE
    }
}

/**
 * Verified per-game / per-archetype expert tuning overrides.
 * Every null field means "inherit archetype baseline or leave the user's setting untouched".
 * Strictly excludes placebo / deprecated knobs (no WINEDEBUG=-all, no stock DXVK_ASYNC,
 * no dead TU_DEBUG=noconform, no ZINK_DESCRIPTORS, no BOX64_* on FEXCore).
 */
data class ExpertTuningSpec(
    val fexEnvOverrides: Map<String, String> = emptyMap(),
    val box64EnvOverrides: Map<String, String> = emptyMap(),
    val dxvkMaxFrameLatency: Boolean? = null,
    val dxvkConfigOverrides: Map<String, String> = emptyMap(),
    val vkd3dLevel: String? = null,
    val vkd3dConfigOverrides: Set<String> = emptySet(),
    val wined3dCsmt: Boolean? = null,
    val wined3dStrictShaderMath: Boolean? = null,
    val wined3dRenderer: String? = null,
    val wined3dOffscreenMode: String? = null,
    val wined3dVideoMemoryMb: Int? = null,
    val maxDeviceMemoryMb: Int? = null,
    val rendererPresentMode: String? = null,
    val rendererFilterMode: Int? = null,
    val frameGenMode: String? = null,
    val audioDriverOverride: String? = null,
    val midiSoundFont: String? = null,
    val syncCpuTopology: Boolean? = null,
    val inputTypeMask: Int? = null,
    val exclusiveXInput: Boolean? = null,
    val hideCursor: Boolean? = null,
    val largeAddressAware: Boolean = false
)

enum class MatchReason {
    STEAM_APP_ID,
    EXE_NAME,
    TITLE_EXACT,
    FOLDER_NAME,
    FUZZY_ALIAS,
    ENGINE_CATEGORY
}

data class PrismGamePreset(
    val id: String,
    val titleCn: String,
    val titleEn: String,
    val category: PresetCategory,
    val aliases: List<String> = emptyList(),
    val searchKeywords: List<String> = emptyList(),
    val exeNames: List<String> = emptyList(),
    val steamAppIds: List<Int> = emptyList(),
    val exeSteamAppIds: Map<String, Int> = emptyMap(),
    val screenSize: String = "1280x720",
    val displayServer: String = "native",
    val renderer: String = "Vulkan",
    val dxwrapper: String = "dxvk",
    val dxvkVersion: String = "2.3.1",
    val vkd3dVersion: String = "None",
    val ddrawWrapper: String = "none",
    val fpsLimit: Int = 60,
    val controlStyle: ControlStyle = ControlStyle.GAMEPAD,
    val emulator: String = "FEXCore",
    val fexCorePreset: String = FEXCorePreset.INTERMEDIATE,
    val box64Preset: String = Box64Preset.COMPATIBILITY,
    val locale: String = "",
    val ffmpegSoftVideo: Boolean = false,
    val frameGenRecommended: Boolean = false,
    val fullscreenStretched: Boolean = false,
    val audioDriver: String = "alsa-oboe",
    val execArgs: String = "",
    val hideVm: Boolean = false,
    val isUnity: Boolean = false,
    val extraEnvVars: String = "",
    val winComponents: String = "",
    val startupSelection: Byte? = null,
    val recommendedRuntimes: List<String> = emptyList(),
    val tuningArchetype: TuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
    val expertTuning: ExpertTuningSpec? = null,
    val recommendedControlsKey: String? = null,
    val recommendedRuntimePackIds: List<String> = emptyList(),
    val recommendedRemoteComponentNote: String = "",
    val tipCn: String,
    val evidenceTier: EvidenceTier = EvidenceTier.ENGINE_BASELINE,
    val knownFrictionNoteCn: String = "",
    val knownFrictionNoteEn: String = "",
    val vramTier: VramTier = VramTier.STANDARD,
    val cpuAffinityProfile: CpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
    val preferredDxvkChain: List<String> = emptyList(),
    val preferredVkd3dChain: List<String> = emptyList(),
    val preferProprietaryDriverFallback: Boolean = false
) {
    fun resolveSteamAppIdForExe(exeName: String): Int? {
        if (exeName.isBlank()) return null
        for ((key, appId) in exeSteamAppIds) {
            if (key.equals(exeName, ignoreCase = true) && appId > 0) return appId
        }
        if (steamAppIds.size == 1) return steamAppIds.first()
        if (exeNames.size == steamAppIds.size) {
            val idx = exeNames.indexOfFirst { it.equals(exeName, ignoreCase = true) }
            if (idx >= 0) return steamAppIds[idx]
        }
        return null
    }
}

data class ResolvedPreset(
    val preset: PrismGamePreset,
    val effectiveSocTier: SocTier,
    val payload: PrismConfigPayload,
    val driverVersion: String,
    val dxvkVersion: String,
    val vkd3dVersion: String,
    val ddrawWrapper: String,
    val fpsLimit: Int,
    val extraEnvVars: String,
    val execArgs: String,
    val socAdaptationNote: String,
    val recommendedControlsKey: String? = preset.recommendedControlsKey,
    val effectiveExpertTuning: ExpertTuningSpec = ExpertTuningSpec(),
    val vkd3dLevel: String = "12_1",
    val hardwareProfile: HardwareProfile = HardwareProfile(
        gpuFamily = GpuFamily.GENERIC_LOW_END,
        gpuRenderer = "",
        manufacturer = "",
        totalRamMb = 8192L,
        coreMaxFreqKhz = IntArray(0),
        perfCoreCount = 4,
        needsTurnipSysmem = false
    ),
    val driverResolution: ComponentResolution = ComponentResolution(
        selectedVersion = driverVersion,
        preferredVersion = driverVersion,
        isOptimalInstalled = true,
        supportsAsync = false,
        missingDownloadHint = ""
    ),
    val dxvkResolution: ComponentResolution? = null,
    val vkd3dResolution: ComponentResolution? = null,
    val resolvedMaxDeviceMemoryMb: Int = 0,
    val resolvedCpuList: String = "",
    val resolvedCpuListWoW64: String = "",
    val resolvedCompilerThreads: Int = 0,
    val evidenceTier: EvidenceTier = preset.evidenceTier,
    val knownFrictionNote: String = preset.knownFrictionNoteCn
) {
    fun knownFrictionNote(isZh: Boolean): String =
        if (isZh) preset.knownFrictionNoteCn.ifBlank { preset.knownFrictionNoteEn }
        else preset.knownFrictionNoteEn.ifBlank { preset.knownFrictionNoteCn }

    fun hasMissingOptimalComponent(): Boolean =
        !driverResolution.isOptimalInstalled ||
            (dxvkResolution?.let { !it.isOptimalInstalled } == true) ||
            (vkd3dResolution?.let { !it.isOptimalInstalled } == true)

    fun dxSummaryLabel(): String {
        return when {
            payload.dxwrapper.equals("wined3d", ignoreCase = true) -> {
                if (!ddrawWrapper.equals("none", ignoreCase = true)) "WineD3D + ${ddrawWrapper.uppercase(Locale.ROOT)}"
                else "WineD3D"
            }
            payload.dxwrapper.contains("vkd3d", ignoreCase = true) && !vkd3dVersion.equals("None", ignoreCase = true) ->
                "DXVK $dxvkVersion + VKD3D $vkd3dVersion"
            else -> {
                val base = if (dxvkVersion.isNotBlank()) "DXVK $dxvkVersion" else "DXVK"
                if (!ddrawWrapper.equals("none", ignoreCase = true)) "$base + ${ddrawWrapper.uppercase(Locale.ROOT)}" else base
            }
        }
    }

    fun recommendedControlsLabel(): String =
        PrismGamePresets.controlsProfileLabelForKey(recommendedControlsKey)

    fun expertSummaryLabel(): String {
        val parts = ArrayList<String>()
        val t = effectiveExpertTuning
        if (t.dxvkMaxFrameLatency == true) parts.add("帧队列延迟=1")
        if (dxvkResolution?.supportsAsync == true) parts.add("GPLAsync 着色器缓存")
        if (t.vkd3dConfigOverrides.contains("nodxr")) parts.add("VKD3D 禁光追")
        if (t.frameGenMode == "off") parts.add("禁用补帧")
        if (t.largeAddressAware) parts.add("32位 4GB 大内存")
        if (t.syncCpuTopology == true) parts.add("CPU 拓扑同步")
        if (resolvedCpuList.isNotBlank()) parts.add("核心亲和 $resolvedCpuList")
        if (!t.midiSoundFont.isNullOrBlank()) parts.add("内置 GM MIDI 音源")
        val vramMb = if (resolvedMaxDeviceMemoryMb > 0) resolvedMaxDeviceMemoryMb else (t.maxDeviceMemoryMb ?: 0)
        if (vramMb > 0) parts.add("显存上限 ${vramMb}MB")
        val ctrlLabel = recommendedControlsLabel()
        if (ctrlLabel.isNotBlank()) parts.add("按键: $ctrlLabel")
        return parts.joinToString(" · ")
    }

    fun flagsSummaryLabel(): String {
        val parts = ArrayList<String>()
        val t = effectiveExpertTuning
        if (t.dxvkMaxFrameLatency == true) parts.add("帧队列延迟=1")
        if (execArgs.contains("-force-gfx-direct", ignoreCase = true)) parts.add("Unity -force-gfx-direct")
        if (execArgs.contains("--rendering-driver", ignoreCase = true)) parts.add("Godot OpenGL3")
        if (execArgs.contains("--in-process-gpu", ignoreCase = true)) parts.add("NW.js 无沙箱")
        if (execArgs.contains("-dx11", ignoreCase = true)) parts.add("强制 DX11")
        if (preset.hideVm) parts.add("隐藏虚拟化标识")
        if (t.largeAddressAware) parts.add("32位 4GB 大内存")
        if (t.vkd3dConfigOverrides.contains("nodxr")) parts.add("VKD3D 禁光追")
        if (preset.ffmpegSoftVideo) parts.add("FFmpeg 视频软解")
        if (!ddrawWrapper.equals("none", ignoreCase = true)) parts.add(ddrawWrapper.uppercase(Locale.ROOT))
        if (!t.midiSoundFont.isNullOrBlank()) parts.add("MIDI 音源")
        return parts.joinToString(" · ")
    }
}

data class PresetMatch(
    val preset: PrismGamePreset,
    val score: Int,
    val reason: MatchReason,
    val detectedEngineLabel: String? = null
)

data class RemoteRefreshResult(
    val ok: Boolean,
    val mergedCount: Int,
    val remoteCount: Int,
    val error: String? = null
)

/**
 * "Prism 一键抄作业" curated game preset catalog with offline-first storage,
 * SoC-aware GPU driver/DXVK adaptation, fuzzy game/shortcut matching, and
 * optional GitHub mirror catalog refresh.
 */
object PrismGamePresets {
    private const val TAG = "PrismGamePresets"
    const val ACTION_OPEN_PRESETS = "prism_presets"
    const val EXTRA_PRESET_ID = "prismPresetId"
    const val EXTRA_PRESET_SNAPSHOT = "prismPresetSnapshot"
    const val EXTRA_CONTROLS_PROFILE_KEY = "prismControlsProfileKey"

    const val CONTROLS_KEY_SEKIRO_PARRY_3D = "sekiro_parry_3d"
    const val CONTROLS_KEY_NINE_SOLS_PARRY_2D = "nine_sols_parry_2d"
    const val CONTROLS_KEY_ELDEN_SOULS_3D = "elden_souls_3d"
    const val CONTROLS_KEY_HOLLOW_KNIGHT_2D = "hollow_knight_2d"
    const val CONTROLS_KEY_BLACK_MYTH_WUKONG_3D = "black_myth_wukong_3d"
    const val CONTROLS_KEY_DMC_COMBO_3D = "dmc_combo_3d"
    const val CONTROLS_KEY_FPS_TPS_TOUCH = "fps_tps_touch"
    const val CONTROLS_KEY_ACTION_3D_MINIMAL = "action_3d_minimal"
    const val CONTROLS_KEY_PLATFORM_2D_MINIMAL = "platform_2d_minimal"
    const val CONTROLS_KEY_TWINSTICK_SHOOTER = "twinstick_shooter"
    const val CONTROLS_KEY_TOUCH_ASSIST_MINIMAL = "touch_assist_minimal"

    // Legacy v2 constant aliases retained for source compatibility
    const val CONTROLS_KEY_PARRY_2D_NINE_SOLS = CONTROLS_KEY_NINE_SOLS_PARRY_2D
    const val CONTROLS_KEY_SOULS_SEKIRO_ARPG = CONTROLS_KEY_SEKIRO_PARRY_3D
    const val CONTROLS_KEY_METROIDVANIA_2D = CONTROLS_KEY_PLATFORM_2D_MINIMAL
    const val CONTROLS_KEY_HACK_SLASH_3D = CONTROLS_KEY_ACTION_3D_MINIMAL
    const val CONTROLS_KEY_ISOMETRIC_ACTION_SHMUP = CONTROLS_KEY_TWINSTICK_SHOOTER
    const val CONTROLS_KEY_STANDARD_GAMEPAD = CONTROLS_KEY_ACTION_3D_MINIMAL

    @JvmField
    val VALID_CONTROLS_PROFILE_KEYS: Map<String, String> = linkedMapOf(
        CONTROLS_KEY_SEKIRO_PARRY_3D to "只狼：影逝二度",
        CONTROLS_KEY_NINE_SOLS_PARRY_2D to "九日",
        CONTROLS_KEY_ELDEN_SOULS_3D to "艾尔登法环 / 魂系列",
        CONTROLS_KEY_HOLLOW_KNIGHT_2D to "空洞骑士 / 丝之歌",
        CONTROLS_KEY_BLACK_MYTH_WUKONG_3D to "黑神话：悟空",
        CONTROLS_KEY_DMC_COMBO_3D to "鬼泣 5 / 4",
        CONTROLS_KEY_FPS_TPS_TOUCH to "FPS / TPS 滑屏射击",
        CONTROLS_KEY_ACTION_3D_MINIMAL to "通用 3D 动作",
        CONTROLS_KEY_PLATFORM_2D_MINIMAL to "通用 2D 平台动作",
        CONTROLS_KEY_TWINSTICK_SHOOTER to "双摇杆射击 / 弹幕",
        CONTROLS_KEY_TOUCH_ASSIST_MINIMAL to "极简触屏辅助键"
    )

    @JvmField
    val LEGACY_CONTROLS_KEY_ALIASES: Map<String, String> = mapOf(
        "souls_sekiro_arpg" to CONTROLS_KEY_SEKIRO_PARRY_3D,
        "parry_2d_nine_sols" to CONTROLS_KEY_NINE_SOLS_PARRY_2D,
        "metroidvania_2d" to CONTROLS_KEY_PLATFORM_2D_MINIMAL,
        "hack_slash_3d" to CONTROLS_KEY_ACTION_3D_MINIMAL,
        "isometric_action_shmup" to CONTROLS_KEY_TWINSTICK_SHOOTER,
        "standard_gamepad" to CONTROLS_KEY_ACTION_3D_MINIMAL
    )

    @JvmField
    val VALID_RUNTIME_PACK_IDS: Set<String> = setOf(
        "vc_dx_pack",
        "dx11_audio_pack",
        "bgm_video_pack",
        "dotnet_indie_pack",
        "galgame_vn_pack",
        "retro_2d_pack"
    )

    private val SNAPSHOT_TRACKED_KEYS = listOf(
        "screenSize",
        "displayServer",
        "useDisplayX",
        "rendererNative",
        "rendererPresentMode",
        "rendererFilterMode",
        "graphicsFilterMode",
        "graphicsDriver",
        "graphicsDriverConfig",
        "dxwrapper",
        "dxwrapperConfig",
        "nativeFpsLimit",
        "nativeFpsLimiterEnabled",
        "graphicsFpsPreset",
        "emulator",
        "fexcorePreset",
        "box64Preset",
        "audioDriver",
        "fullscreenStretched",
        "simTouchScreen",
        "enableRelativeMouse",
        "controlsProfile",
        EXTRA_CONTROLS_PROFILE_KEY,
        "inputType",
        "exclusiveXInput",
        "hideCursor",
        "midiSoundFont",
        "syncCpuTopology",
        "cpuList",
        "cpuListWoW64",
        "autoMesaGlVersionOverride",
        "lc_all",
        "builtinDecoder",
        "softwareDecoding",
        "wincomponents",
        "startupSelection",
        "autoProxyDlls",
        "execArgs",
        "envVars",
        "frameGen",
        "frameGenEngine",
        "frameGenMultiplier",
        "frameGenTargetRate",
        "frameGenFlowScale"
    )

    @JvmStatic
    fun normalizeControlsProfileKey(key: String?): String? {
        val trimmed = key?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val canonical = LEGACY_CONTROLS_KEY_ALIASES[trimmed] ?: trimmed
        return canonical.takeIf { it in VALID_CONTROLS_PROFILE_KEYS }
    }

    @JvmStatic
    fun controlsProfileLabelForKey(key: String?): String {
        val canonical = normalizeControlsProfileKey(key) ?: return ""
        return VALID_CONTROLS_PROFILE_KEYS[canonical].orEmpty()
    }

    const val ASSET_CATALOG_PATH = "prism_catalog/prism_game_presets.json"
    const val DEFAULT_REMOTE_CATALOG_URL =
        "https://raw.githubusercontent.com/En-nagakiro/Winlator-Prism/prism-v6-presets/presets/prism_game_presets.json"
    const val CACHE_FILENAME = "prism_v6_presets_cache.json"
    private const val SAFE_DXWRAPPER_CONFIG_SEED =
        "version=2.3.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"
    private const val SAFE_GFX_CONFIG_SEED =
        "vulkanVersion=1.3;version=;blacklistedExtensions=;maxDeviceMemory=0;presentMode=mailbox;syncFrame=0;disablePresentWait=0;resourceType=auto;bcnEmulation=auto;bcnEmulationType=compute;bcnEmulationCache=0;gpuName=Device"

    // Flagship Adreno 8xx (825/829/830/840/845/850); slow mid/low-end 810/812 split out below.
    private val ADRENO_8_FLAGSHIP_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?8[2-9]\d""", RegexOption.IGNORE_CASE)
    private val ADRENO_8_MIDLOW_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?81\d""", RegexOption.IGNORE_CASE)
    private val ADRENO_6_7_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?[67]\d{2}""", RegexOption.IGNORE_CASE)
    private val ADRENO_LOW_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?[1-5]\d{2}""", RegexOption.IGNORE_CASE)
    private val NORMALIZE_REGEX = Regex("""[^\p{L}\p{Nd}]+""")
    private val DIACRITIC_REGEX = Regex("""\p{Mn}+""")
    private val CJK_REGEX = Regex("""[\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF]""")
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
    private val GENERIC_OR_SHARED_EXES = setOf(
        "game.exe", "launcher.exe", "start.exe", "client.exe", "main.exe", "play.exe",
        "setup.exe", "app.exe", "run.exe", "shipping.exe",
        "siglusengine.exe", "siglusengine_chs.exe", "bgi.exe", "reallive.exe",
        "cs2.exe", "rpg_rt.exe", "hd_launcher.exe", "syringe.exe", "plugy.exe",
        "baldur.exe", "metro.exe", "jh.exe", "j2.exe", "rj.exe", "b1.exe", "pal.exe",
        "fate.exe", "saya.exe", "v3launcher.exe",
        "falloutlauncher.exe", "oblivionlauncher.exe", "bmlauncher.exe", "clientlauncherg.exe"
    )
    private val GENERIC_TITLE_NORMS = setOf(
        "game", "launcher", "start", "play", "client", "main", "setup", "app", "run",
        "shipping", "win64", "win32", "binaries", "bin", "bin64", "bin32",
        "游戏", "启动器", "开始游戏", "主程序"
    )
    private val BINARY_SUBDIRS = setOf(
        "bin", "bin32", "bin64", "binaries", "win32", "win64", "x64", "x86",
        "media", "defed", "release", "win64_shipping_client"
    )
    private val HUB_FOLDERS = setOf(
        "bin", "bin32", "bin64", "binaries", "win32", "win64", "x64", "x86", "media",
        "game", "games", "download", "downloads", "winlator", "desktop",
        "program files", "program files (x86)", "drive_c", "steamapps", "common", "steamlibrary",
        "pc游戏", "游戏", "quarkdownload", "baidunetdiskdownload", "users", "public",
        "retro", "strategy", "indie", "galgame", "vn", "shortcuts", "favorites", "roms", "pc"
    )
    private val ROMAN_NUMERALS = mapOf(
        "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8,
        "ix" to 9, "x" to 10, "xi" to 11, "xii" to 12
    )
    private val CJK_NUMERALS = mapOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10
    )
    private val DISTINCT_SUBSERIES_TAGS = setOf(
        "silksong", "ragnarok", "replicant", "automata", "kiwami", "village", "infinite",
        "vegas", "asylum", "knight", "sc", "3rd", "gaiden",
        "丝之歌", "诸神黄昏", "人工生命", "机械纪元", "新维加斯", "无限", "疯人院",
        "异世劫", "异世录", "绘卷", "崛起", "暗影"
    )

    @Volatile
    private var cachedRemotePresets: List<PrismGamePreset> = emptyList()

    @Volatile
    private var cacheLoaded: Boolean = false

    @Volatile
    private var cachedBuiltinPresets: List<PrismGamePreset>? = null

    @Volatile
    private var cachedBuiltinEngineBaselines: List<PrismGamePreset>? = null

    @Volatile
    private var cachedRemoteEngineBaselines: List<PrismGamePreset> = emptyList()

    val BUILTIN_PRESETS: List<PrismGamePreset>
        get() = loadBuiltinPresets(null)

    private fun loadBuiltinPresets(context: Context?): List<PrismGamePreset> {
        PrismHardwareTuning.rememberAppContext(context)
        val existing = cachedBuiltinPresets
        if (existing != null && existing.isNotEmpty()) return existing
        val raw = PrismHardwareTuning.readCatalogAssetText(context, ASSET_CATALOG_PATH)
        val parsed = parseRemoteCatalogJson(raw)
        if (parsed.isNotEmpty()) {
            cachedBuiltinPresets = parsed
            val baselines = parseEngineBaselinesJson(raw)
            if (baselines.isNotEmpty()) {
                cachedBuiltinEngineBaselines = baselines
            }
            return parsed
        }
        return existing ?: emptyList()
    }

    private fun loadBuiltinEngineBaselines(context: Context?): List<PrismGamePreset> {
        PrismHardwareTuning.rememberAppContext(context)
        val existing = cachedBuiltinEngineBaselines
        if (existing != null && existing.isNotEmpty()) return existing
        val raw = PrismHardwareTuning.readCatalogAssetText(context, ASSET_CATALOG_PATH)
        val parsed = parseEngineBaselinesJson(raw)
        if (parsed.isNotEmpty()) {
            cachedBuiltinEngineBaselines = parsed
            return parsed
        }
        return existing ?: emptyList()
    }

    internal fun resetCatalogCacheForTest() {
        cachedBuiltinPresets = null
        cachedBuiltinEngineBaselines = null
        cachedRemotePresets = emptyList()
        cachedRemoteEngineBaselines = emptyList()
        cacheLoaded = false
    }

    @JvmStatic
    @JvmOverloads
    fun getEngineBaselines(context: Context? = null): List<PrismGamePreset> {
        val builtins = loadBuiltinEngineBaselines(context)
        if (context != null && !cacheLoaded) {
            loadCachedRemotePresets(context)
        }
        val remote = cachedRemoteEngineBaselines
        if (remote.isEmpty()) return builtins
        val merged = LinkedHashMap<String, PrismGamePreset>(builtins.size + remote.size)
        for (item in builtins) merged[item.id] = item
        for (item in remote) merged[item.id] = item
        return merged.values.toList()
    }

    @JvmStatic
    @JvmOverloads
    fun findEngineBaseline(
        engine: PrismPeInspector.DetectedEngine,
        context: Context? = null
    ): PrismGamePreset? {
        val targetId = when (engine) {
            PrismPeInspector.DetectedEngine.UNITY -> "engine_unity_baseline"
            PrismPeInspector.DetectedEngine.GODOT -> "engine_godot_baseline"
            PrismPeInspector.DetectedEngine.UNREAL -> "engine_unreal_dx11_baseline"
            PrismPeInspector.DetectedEngine.MODERN_DX12 -> "engine_dx12_modern_baseline"
            PrismPeInspector.DetectedEngine.CHROMIUM_NWJS -> "engine_nwjs_rpgmaker_baseline"
            PrismPeInspector.DetectedEngine.GALGAME_VN -> "engine_galgame_vn_baseline"
            PrismPeInspector.DetectedEngine.CLASSIC_DDRAW -> "engine_classic_ddraw_baseline"
            PrismPeInspector.DetectedEngine.LEGACY_OPENGL -> "engine_legacy_opengl_baseline"
            PrismPeInspector.DetectedEngine.CLASSIC_DX9 -> "engine_classic_dx9_baseline"
            PrismPeInspector.DetectedEngine.UNKNOWN -> return null
        }
        return getEngineBaselines(context).firstOrNull { it.id == targetId }
    }

    @JvmStatic
    @JvmOverloads
    fun getCatalog(context: Context? = null): List<PrismGamePreset> {
        val builtins = loadBuiltinPresets(context)
        if (context != null && !cacheLoaded) {
            loadCachedRemotePresets(context)
        }
        val remote = cachedRemotePresets
        if (remote.isEmpty()) return builtins
        val merged = LinkedHashMap<String, PrismGamePreset>(builtins.size + remote.size)
        for (item in builtins) merged[item.id] = item
        for (item in remote) merged[item.id] = item
        return merged.values.toList()
    }

    @JvmStatic
    fun detectDeviceSocTier(context: Context?): SocTier {
        val renderer = runCatching { GPUInformation.getRenderer(null, context) }.getOrNull()
        val socModel = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
        }.getOrNull()
        val hardware = runCatching { Build.HARDWARE }.getOrNull()
        return detectSocTierFromInfo(renderer, socModel, hardware)
    }

    @JvmStatic
    fun getDetectedGpuLabel(context: Context?): String {
        val renderer = runCatching { GPUInformation.getRenderer(null, context) }.getOrNull()?.trim().orEmpty()
        if (renderer.isNotEmpty() && !renderer.equals("unknown", ignoreCase = true)) {
            return renderer
        }
        val socModel = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
        }.getOrNull()?.trim().orEmpty()
        return socModel.ifEmpty { "Unknown GPU" }
    }

    /**
     * Pure SoC classification from GPU renderer / SoC model strings.
     * - Adreno 810 / 812 (slow mid/low Gen 8) -> GENERIC_LOW_END (never lumped into flagship 8 Elite)
     * - Adreno 825 / 829 / 830 / 840 / 845 / 850 / SM8750 / SM8735 / SM8850 / 8 Elite / 8s Gen 4 -> SNAPDRAGON_8_ELITE
     * - Samsung Exynos / AMD RDNA Xclipse (920/940/950) -> XCLIPSE_RDNA (Vulkan 1.3 System + DXVK 2.3.1)
     * - Mali / Immortalis / Dimensity / Kirin Maleoon -> MALI_DIMENSITY
     * - Adreno 6xx / 7xx -> SNAPDRAGON_TURNIP
     * - Older Adreno / PowerVR / unknown -> GENERIC_LOW_END
     */
    @JvmStatic
    @JvmOverloads
    fun detectSocTierFromInfo(
        renderer: String?,
        socModel: String? = null,
        hardware: String? = null
    ): SocTier {
        val r = renderer.orEmpty().trim()
        val s = socModel.orEmpty().trim()
        val h = hardware.orEmpty().trim()
        val combined = "$r $s $h".lowercase(Locale.ROOT)

        // Separate low/mid-end Adreno 810/812 before flagship Gen 8 matching
        if (ADRENO_8_MIDLOW_REGEX.containsMatchIn(r) ||
            combined.contains("adreno 810") ||
            combined.contains("adreno 812")
        ) {
            return SocTier.GENERIC_LOW_END
        }

        if (ADRENO_8_FLAGSHIP_REGEX.containsMatchIn(r) ||
            combined.contains("sm8750") ||
            combined.contains("sm8735") ||
            combined.contains("sm8850") ||
            combined.contains("8 elite") ||
            combined.contains("8s gen 4") ||
            combined.contains("adreno 830") ||
            combined.contains("adreno 825") ||
            combined.contains("adreno 840") ||
            combined.contains("adreno 850")
        ) {
            return SocTier.SNAPDRAGON_8_ELITE
        }

        if (combined.contains("xclipse") || combined.contains("exynos")) {
            return SocTier.XCLIPSE_RDNA
        }

        if (combined.contains("mali") ||
            combined.contains("immortalis") ||
            combined.contains("maleoon") ||
            combined.contains("dimensity") ||
            combined.contains("mt68") ||
            combined.contains("mt69") ||
            combined.contains("kirin")
        ) {
            return SocTier.MALI_DIMENSITY
        }

        if (ADRENO_6_7_REGEX.containsMatchIn(r) ||
            combined.contains("sm8650") ||
            combined.contains("sm8550") ||
            combined.contains("sm8475") ||
            combined.contains("sm8450") ||
            combined.contains("sm8350") ||
            combined.contains("sm8250") ||
            combined.contains("sm8635") ||
            combined.contains("sm7675") ||
            combined.contains("sm7475")
        ) {
            return SocTier.SNAPDRAGON_TURNIP
        }

        if (ADRENO_LOW_REGEX.containsMatchIn(r)) {
            return SocTier.GENERIC_LOW_END
        }

        if (r.contains("adreno", ignoreCase = true)) {
            return SocTier.SNAPDRAGON_TURNIP
        }

        return SocTier.GENERIC_LOW_END
    }

    @JvmStatic
    fun resolveEffectiveExpertTuning(preset: PrismGamePreset): ExpertTuningSpec {
        val base = archetypeBaselineTuning(preset)
        val over = preset.expertTuning ?: return base
        return ExpertTuningSpec(
            fexEnvOverrides = LinkedHashMap<String, String>(base.fexEnvOverrides).apply { putAll(over.fexEnvOverrides) },
            box64EnvOverrides = LinkedHashMap<String, String>(base.box64EnvOverrides).apply { putAll(over.box64EnvOverrides) },
            dxvkMaxFrameLatency = over.dxvkMaxFrameLatency ?: base.dxvkMaxFrameLatency,
            dxvkConfigOverrides = LinkedHashMap<String, String>(base.dxvkConfigOverrides).apply { putAll(over.dxvkConfigOverrides) },
            vkd3dLevel = over.vkd3dLevel ?: base.vkd3dLevel,
            vkd3dConfigOverrides = LinkedHashSet<String>(base.vkd3dConfigOverrides).apply { addAll(over.vkd3dConfigOverrides) },
            wined3dCsmt = over.wined3dCsmt ?: base.wined3dCsmt,
            wined3dStrictShaderMath = over.wined3dStrictShaderMath ?: base.wined3dStrictShaderMath,
            wined3dRenderer = over.wined3dRenderer ?: base.wined3dRenderer,
            wined3dOffscreenMode = over.wined3dOffscreenMode ?: base.wined3dOffscreenMode,
            wined3dVideoMemoryMb = over.wined3dVideoMemoryMb ?: base.wined3dVideoMemoryMb,
            maxDeviceMemoryMb = over.maxDeviceMemoryMb ?: base.maxDeviceMemoryMb,
            rendererPresentMode = over.rendererPresentMode ?: base.rendererPresentMode,
            rendererFilterMode = over.rendererFilterMode ?: base.rendererFilterMode,
            frameGenMode = over.frameGenMode ?: base.frameGenMode,
            audioDriverOverride = over.audioDriverOverride ?: base.audioDriverOverride,
            midiSoundFont = over.midiSoundFont ?: base.midiSoundFont,
            syncCpuTopology = over.syncCpuTopology ?: base.syncCpuTopology,
            inputTypeMask = over.inputTypeMask ?: base.inputTypeMask,
            exclusiveXInput = over.exclusiveXInput ?: base.exclusiveXInput,
            hideCursor = over.hideCursor ?: base.hideCursor,
            largeAddressAware = over.largeAddressAware || base.largeAddressAware
        )
    }

    private fun archetypeBaselineTuning(preset: PrismGamePreset): ExpertTuningSpec {
        val isWineD3d = preset.dxwrapper.equals("wined3d", ignoreCase = true)
        val isDx12 = preset.dxwrapper.contains("vkd3d", ignoreCase = true) && !preset.vkd3dVersion.equals("None", ignoreCase = true)
        val presentByFps = if (preset.fpsLimit in 1..30) "fifo" else "mailbox"
        val defaultVkd3dCfg = if (isDx12) setOf("nodxr") else emptySet()
        val defaultVkd3dLevel = if (isDx12) "12_1" else null

        return when (preset.tuningArchetype) {
            TuningArchetype.PARRY_ACTION_2D -> ExpertTuningSpec(
                dxvkMaxFrameLatency = if (!isWineD3d) true else null,
                rendererPresentMode = presentByFps,
                frameGenMode = "off"
            )
            TuningArchetype.METROIDVANIA_PLATFORMER_2D -> ExpertTuningSpec(
                dxvkMaxFrameLatency = if (!isWineD3d) true else null,
                vkd3dLevel = defaultVkd3dLevel,
                vkd3dConfigOverrides = defaultVkd3dCfg,
                rendererPresentMode = presentByFps,
                frameGenMode = "off"
            )
            TuningArchetype.PARRY_SOULSLIKE_3D -> ExpertTuningSpec(
                dxvkMaxFrameLatency = if (!isWineD3d) true else null,
                vkd3dLevel = defaultVkd3dLevel,
                vkd3dConfigOverrides = defaultVkd3dCfg,
                rendererPresentMode = presentByFps,
                frameGenMode = "off"
            )
            TuningArchetype.STYLISH_ACTION_3D -> ExpertTuningSpec(
                dxvkMaxFrameLatency = if (!isWineD3d) true else null,
                vkd3dLevel = defaultVkd3dLevel,
                vkd3dConfigOverrides = defaultVkd3dCfg,
                rendererPresentMode = presentByFps,
                frameGenMode = "off"
            )
            TuningArchetype.FPS_TPS_LOW_LATENCY -> ExpertTuningSpec(
                dxvkMaxFrameLatency = if (!isWineD3d) true else null,
                vkd3dLevel = defaultVkd3dLevel,
                vkd3dConfigOverrides = defaultVkd3dCfg,
                rendererPresentMode = presentByFps,
                frameGenMode = "off",
                hideCursor = true
            )
            TuningArchetype.ISOMETRIC_ACTION_SHMUP -> ExpertTuningSpec(
                dxvkMaxFrameLatency = if (!isWineD3d) true else null,
                wined3dCsmt = if (isWineD3d) true else null,
                wined3dOffscreenMode = if (isWineD3d) "fbo" else null,
                wined3dRenderer = if (isWineD3d) "gl" else null,
                rendererPresentMode = if (!isWineD3d) presentByFps else null,
                frameGenMode = "off"
            )
            TuningArchetype.JRPG_CLASSIC_GAMEPAD -> ExpertTuningSpec(
                wined3dCsmt = if (isWineD3d) true else null,
                wined3dOffscreenMode = if (isWineD3d) "fbo" else null,
                wined3dRenderer = if (isWineD3d) "gl" else null
            )
            TuningArchetype.UNITY_SIM_STRATEGY -> ExpertTuningSpec()
            TuningArchetype.MODERN_DX_STRATEGY -> ExpertTuningSpec()
            TuningArchetype.RETRO_DDRAW_OPENGL -> ExpertTuningSpec(
                wined3dCsmt = if (isWineD3d) true else null,
                wined3dStrictShaderMath = if (isWineD3d) true else null,
                wined3dOffscreenMode = if (isWineD3d) "fbo" else null,
                wined3dRenderer = if (isWineD3d) "gl" else null
            )
            TuningArchetype.VISUAL_NOVEL_GALGAME -> ExpertTuningSpec(
                wined3dCsmt = if (isWineD3d) true else null,
                wined3dStrictShaderMath = if (isWineD3d) true else null,
                wined3dOffscreenMode = if (isWineD3d) "fbo" else null,
                wined3dRenderer = if (isWineD3d) "gl" else null
            )
        }
    }

    private fun socTierForGpuFamily(family: GpuFamily): SocTier = when (family) {
        GpuFamily.ADRENO_85X,
        GpuFamily.ADRENO_84X,
        GpuFamily.ADRENO_83X,
        GpuFamily.ADRENO_825 -> SocTier.SNAPDRAGON_8_ELITE
        GpuFamily.ADRENO_740_SAMSUNG_ONEUI,
        GpuFamily.ADRENO_7XX_FLAGSHIP,
        GpuFamily.ADRENO_6XX -> SocTier.SNAPDRAGON_TURNIP
        GpuFamily.XCLIPSE_RDNA -> SocTier.XCLIPSE_RDNA
        GpuFamily.MALI_IMMORTALIS -> SocTier.MALI_DIMENSITY
        GpuFamily.ADRENO_810_812,
        GpuFamily.ADRENO_710_720_732,
        GpuFamily.GENERIC_LOW_END -> SocTier.GENERIC_LOW_END
    }

    private fun syntheticHardwareProfileForTier(tier: SocTier): HardwareProfile {
        val defaultFreqs = intArrayOf(2000000, 2000000, 2800000, 2800000, 2800000, 3100000, 3100000, 3300000)
        val perfCount = PrismHardwareTuning.countPerfCores(defaultFreqs)
        return when (tier) {
            SocTier.SNAPDRAGON_8_ELITE -> HardwareProfile(
                gpuFamily = GpuFamily.ADRENO_83X,
                gpuRenderer = "Adreno (TM) 830",
                manufacturer = "",
                totalRamMb = 12288L,
                coreMaxFreqKhz = defaultFreqs,
                perfCoreCount = perfCount,
                needsTurnipSysmem = true
            )
            SocTier.SNAPDRAGON_TURNIP -> HardwareProfile(
                gpuFamily = GpuFamily.ADRENO_7XX_FLAGSHIP,
                gpuRenderer = "Adreno (TM) 750",
                manufacturer = "",
                totalRamMb = 12288L,
                coreMaxFreqKhz = defaultFreqs,
                perfCoreCount = perfCount,
                needsTurnipSysmem = false
            )
            SocTier.XCLIPSE_RDNA -> HardwareProfile(
                gpuFamily = GpuFamily.XCLIPSE_RDNA,
                gpuRenderer = "Samsung Xclipse 940",
                manufacturer = "samsung",
                totalRamMb = 12288L,
                coreMaxFreqKhz = defaultFreqs,
                perfCoreCount = perfCount,
                needsTurnipSysmem = false
            )
            SocTier.MALI_DIMENSITY -> HardwareProfile(
                gpuFamily = GpuFamily.MALI_IMMORTALIS,
                gpuRenderer = "Immortalis-G720",
                manufacturer = "",
                totalRamMb = 8192L,
                coreMaxFreqKhz = defaultFreqs,
                perfCoreCount = perfCount,
                needsTurnipSysmem = false
            )
            SocTier.GENERIC_LOW_END, SocTier.AUTO -> HardwareProfile(
                gpuFamily = GpuFamily.GENERIC_LOW_END,
                gpuRenderer = "",
                manufacturer = "",
                totalRamMb = 8192L,
                coreMaxFreqKhz = defaultFreqs,
                perfCoreCount = perfCount,
                needsTurnipSysmem = false
            )
        }
    }

    private fun resolveEffectiveHardwareProfile(
        requestedTier: SocTier,
        detectedTier: SocTier,
        context: Context?,
        hardwareProfileOverride: HardwareProfile?
    ): Pair<SocTier, HardwareProfile> {
        if (hardwareProfileOverride != null) {
            val effectiveTier = if (requestedTier != SocTier.AUTO) requestedTier
            else socTierForGpuFamily(hardwareProfileOverride.gpuFamily)
            val adjustedProfile = if (requestedTier == SocTier.AUTO || socTierForGpuFamily(hardwareProfileOverride.gpuFamily) == effectiveTier) {
                hardwareProfileOverride
            } else {
                val target = syntheticHardwareProfileForTier(effectiveTier)
                hardwareProfileOverride.copy(
                    gpuFamily = target.gpuFamily,
                    needsTurnipSysmem = target.needsTurnipSysmem
                )
            }
            return effectiveTier to adjustedProfile
        }

        val effectiveTier = when {
            requestedTier != SocTier.AUTO -> requestedTier
            detectedTier != SocTier.AUTO -> detectedTier
            else -> SocTier.GENERIC_LOW_END
        }

        if (context != null) {
            val detectedHw = PrismHardwareTuning.detectHardware(context)
            if (requestedTier == SocTier.AUTO) {
                val tierFromHw = socTierForGpuFamily(detectedHw.gpuFamily)
                val finalTier = if (detectedHw.gpuFamily != GpuFamily.GENERIC_LOW_END || detectedTier == SocTier.AUTO) {
                    tierFromHw
                } else {
                    effectiveTier
                }
                val finalHw = if (socTierForGpuFamily(detectedHw.gpuFamily) == finalTier) {
                    detectedHw
                } else {
                    val syn = syntheticHardwareProfileForTier(finalTier)
                    detectedHw.copy(gpuFamily = syn.gpuFamily, needsTurnipSysmem = syn.needsTurnipSysmem)
                }
                return finalTier to finalHw
            }
            if (socTierForGpuFamily(detectedHw.gpuFamily) == effectiveTier) {
                return effectiveTier to detectedHw
            }
            val syn = syntheticHardwareProfileForTier(effectiveTier)
            return effectiveTier to detectedHw.copy(
                gpuFamily = syn.gpuFamily,
                needsTurnipSysmem = syn.needsTurnipSysmem
            )
        }

        return effectiveTier to syntheticHardwareProfileForTier(effectiveTier)
    }

    private fun defaultDxvkChainForPreset(preset: PrismGamePreset): List<String> {
        if (preset.dxwrapper.equals("wined3d", ignoreCase = true)) return emptyList()
        if (preset.preferredDxvkChain.isNotEmpty()) return preset.preferredDxvkChain
        val chainKey = when {
            preset.isUnity -> PrismHardwareTuning.DXVK_CHAIN_UNITY_DX11
            preset.dxvkVersion == "1.10.3" -> PrismHardwareTuning.DXVK_CHAIN_CLASSIC_DX9
            else -> PrismHardwareTuning.DXVK_CHAIN_MODERN_DX11
        }
        return PrismHardwareTuning.getDxvkChain(chainKey)
    }

    private fun defaultVkd3dChainForPreset(preset: PrismGamePreset): List<String> {
        if (!preset.dxwrapper.contains("vkd3d", ignoreCase = true) || preset.vkd3dVersion.equals("None", ignoreCase = true)) {
            return emptyList()
        }
        return preset.preferredVkd3dChain.ifEmpty {
            PrismHardwareTuning.getVkd3dChain(PrismHardwareTuning.VKD3D_CHAIN_MODERN)
        }
    }

    private fun buildHardwareAdaptationNote(hw: HardwareProfile, effectiveTier: SocTier): String = when (hw.gpuFamily) {
        GpuFamily.ADRENO_85X -> "已针对 Adreno 850 优先匹配 Turnip Rutabaga / v27 R3（保留 GMEM）与高吞吐 DXVK。"
        GpuFamily.ADRENO_84X -> "已针对 Adreno 840 优先匹配 Turnip v27 R3 / Gen8 V39（保留 GMEM，不强开 sysmem）。"
        GpuFamily.ADRENO_83X -> "已针对 Adreno 830 优先匹配 Turnip v27 R3 / Gen8 V39 并启用 sysmem；若个别 3D 异常可试高通 v891.17。"
        GpuFamily.ADRENO_825 -> "已针对骁龙 8s Gen 4 / Adreno 825 优先匹配 Turnip v27 R3（保留 GMEM）。"
        GpuFamily.ADRENO_740_SAMSUNG_ONEUI -> "已针对三星 OneUI Adreno 740 匹配专用 OneUI Turnip 驱动，避免显示异常。"
        GpuFamily.ADRENO_7XX_FLAGSHIP -> "已针对骁龙 Adreno 7xx 旗舰优先匹配 Turnip v26.3.0-R6 / Stable V2 与推荐 DXVK。"
        GpuFamily.ADRENO_6XX -> "已针对 Adreno 6xx 优先匹配 Turnip v26.3.0-R6 并限定 DXVK Sarek / 3.1-a6xx 兼容链。"
        GpuFamily.ADRENO_810_812, GpuFamily.ADRENO_710_720_732 -> "该 Adreno 型号默认使用系统 Vulkan 驱动保稳；如需尝试 Turnip 请注意启用 sysmem。"
        GpuFamily.XCLIPSE_RDNA -> "已针对三星 Exynos / Xclipse RDNA 启用系统 Vulkan 1.3 驱动与推荐 DXVK。"
        GpuFamily.MALI_IMMORTALIS -> "已针对天玑 / Mali 自动切换系统驱动与 DXVK Sarek / 1.10.3，并关闭补帧与 VKD3D 防闪退。"
        GpuFamily.GENERIC_LOW_END -> if (effectiveTier == SocTier.MALI_DIMENSITY) {
            "已针对天玑 / Mali 自动切换系统驱动与 DXVK 1.10.3，并关闭补帧防闪退。"
        } else {
            "已按通用兼容档降级分辨率与 DXVK 1.10.3，优先保证稳态运行。"
        }
    }

    @JvmStatic
    @JvmOverloads
    fun resolveForSoc(
        preset: PrismGamePreset,
        requestedTier: SocTier,
        detectedTier: SocTier = SocTier.SNAPDRAGON_TURNIP,
        context: Context? = null,
        hardwareProfileOverride: HardwareProfile? = null,
        installedDriversOverride: List<String>? = null,
        installedDxvkOverride: List<String>? = null,
        installedVkd3dOverride: List<String>? = null
    ): ResolvedPreset {
        val (effective, hardwareProfile) = resolveEffectiveHardwareProfile(
            requestedTier = requestedTier,
            detectedTier = detectedTier,
            context = context,
            hardwareProfileOverride = hardwareProfileOverride
        )

        val isWineD3dBase = preset.dxwrapper.equals("wined3d", ignoreCase = true)
        var screenSize = preset.screenSize
        var dxwrapper = preset.dxwrapper
        var fpsLimit = preset.fpsLimit

        val rawExpert = resolveEffectiveExpertTuning(preset)
        var frameGen = when (rawExpert.frameGenMode) {
            "off" -> false
            "on" -> true
            else -> preset.frameGenRecommended
        }

        // 1. Hardware-aware Vulkan driver resolution
        val driverResolution = PrismHardwareTuning.resolveInstalledDriver(
            context = context,
            gpuFamily = hardwareProfile.gpuFamily,
            installedDrivers = installedDriversOverride
        )
        val driverVersion = driverResolution.selectedVersion

        // 2. Tier-level safety adjustments (Mali / low-end downgrade DX12/resolution/FrameGen; Xclipse disables FrameGen)
        val isLowOrMali = effective == SocTier.MALI_DIMENSITY ||
            effective == SocTier.GENERIC_LOW_END ||
            hardwareProfile.gpuFamily == GpuFamily.MALI_IMMORTALIS ||
            hardwareProfile.gpuFamily == GpuFamily.GENERIC_LOW_END
        when {
            isLowOrMali -> {
                frameGen = false
                if (!isWineD3dBase) {
                    dxwrapper = "dxvk"
                }
                if (preset.category == PresetCategory.POPULAR_3D_STEAM) {
                    screenSize = "960x544"
                    fpsLimit = if (effective == SocTier.GENERIC_LOW_END) 30
                    else minOf(if (fpsLimit == 0) 30 else fpsLimit, 30)
                }
            }
            effective == SocTier.XCLIPSE_RDNA || hardwareProfile.gpuFamily == GpuFamily.XCLIPSE_RDNA -> {
                frameGen = false
            }
        }

        // 3. Hardware-aware DXVK & VKD3D resolution (auto-selects installed gplasync/Sarek/VKD3D; blocks DXVK 3.1.* on Unity+Turnip)
        val dxvkResolution: ComponentResolution?
        val dxvkVersion: String
        if (isWineD3dBase) {
            dxvkResolution = null
            dxvkVersion = ""
        } else {
            val bundledDxvkFallback = preset.dxvkVersion.ifBlank { "2.3.1" }
            dxvkResolution = PrismHardwareTuning.resolveInstalledDxvk(
                context = context,
                preferredChain = defaultDxvkChainForPreset(preset),
                gpuFamily = hardwareProfile.gpuFamily,
                isUnity = preset.isUnity,
                bundledFallback = bundledDxvkFallback,
                installedDxvk = installedDxvkOverride
            )
            dxvkVersion = dxvkResolution.selectedVersion
        }

        val wantsVkd3d = !isLowOrMali &&
            dxwrapper.contains("vkd3d", ignoreCase = true) &&
            !preset.vkd3dVersion.equals("None", ignoreCase = true)
        val vkd3dResolution: ComponentResolution?
        val vkd3dVersion: String
        if (wantsVkd3d) {
            vkd3dResolution = PrismHardwareTuning.resolveInstalledVkd3d(
                context = context,
                preferredChain = defaultVkd3dChainForPreset(preset),
                bundledFallback = preset.vkd3dVersion.ifBlank { "2.14.1" },
                installedVkd3d = installedVkd3dOverride
            )
            vkd3dVersion = vkd3dResolution.selectedVersion
        } else {
            vkd3dResolution = null
            vkd3dVersion = "None"
        }

        // 4. Dynamic VRAM cap, CPU affinity, and DXVK shader compiler thread scaling
        val isFinalWineD3d = dxwrapper.equals("wined3d", ignoreCase = true)
        val isFinalDx12 = dxwrapper.contains("vkd3d", ignoreCase = true) && !vkd3dVersion.equals("None", ignoreCase = true)
        val isBox64 = preset.emulator.equals("Box64", ignoreCase = true)

        val resolvedMaxDeviceMemoryMb = if (isFinalWineD3d) {
            0
        } else {
            rawExpert.maxDeviceMemoryMb ?: PrismHardwareTuning.resolveMaxDeviceMemoryMb(
                hardwareProfile.totalRamMb,
                preset.vramTier
            )
        }
        val (resolvedCpuList, resolvedCpuListWoW64) = PrismHardwareTuning.resolveCpuAffinity(
            hardwareProfile.coreMaxFreqKhz,
            preset.cpuAffinityProfile
        )
        val capCompilerThreads = rawExpert.dxvkConfigOverrides["dxvk.numCompilerThreads"]?.toIntOrNull()
        val resolvedCompilerThreads = if (isFinalWineD3d) {
            0
        } else {
            PrismHardwareTuning.resolveCompilerThreads(hardwareProfile.perfCoreCount, capCompilerThreads)
        }

        // Sanitize expert tuning against final resolved wrapper & emulator (zero placebo flags)
        val sanitizedFexOverrides = if (isBox64) {
            emptyMap()
        } else {
            rawExpert.fexEnvOverrides.filterNot { (k, v) ->
                (k.equals("FEX_DYNAMICL1CACHE", ignoreCase = true) && v.trim() == "0") ||
                    k.equals("FEX_VOLATILEMETADATA", ignoreCase = true)
            }
        }
        val mergedDxvkConfig = if (isFinalWineD3d) {
            emptyMap()
        } else {
            LinkedHashMap<String, String>(rawExpert.dxvkConfigOverrides).apply {
                if (resolvedCompilerThreads > 0) {
                    put("dxvk.numCompilerThreads", resolvedCompilerThreads.toString())
                }
            }
        }
        val finalExpert = rawExpert.copy(
            fexEnvOverrides = sanitizedFexOverrides,
            box64EnvOverrides = if (isBox64) rawExpert.box64EnvOverrides else emptyMap(),
            dxvkMaxFrameLatency = if (isFinalWineD3d) null else rawExpert.dxvkMaxFrameLatency,
            dxvkConfigOverrides = mergedDxvkConfig,
            vkd3dLevel = if (isFinalDx12) (rawExpert.vkd3dLevel ?: "12_1") else null,
            vkd3dConfigOverrides = if (isFinalDx12) rawExpert.vkd3dConfigOverrides else emptySet(),
            maxDeviceMemoryMb = if (resolvedMaxDeviceMemoryMb > 0) resolvedMaxDeviceMemoryMb else null,
            rendererPresentMode = when {
                fpsLimit in 1..30 && rawExpert.rendererPresentMode == "mailbox" -> "fifo"
                else -> rawExpert.rendererPresentMode
            }
        )

        val combinedEnv = EnvVars(preset.extraEnvVars).apply {
            // Strip placebo / redundant flags even if supplied by external remote catalog JSON
            if (get("WINEDEBUG").equals("-all", ignoreCase = true)) remove("WINEDEBUG")
            if (get("FEX_DYNAMICL1CACHE").trim() == "0") remove("FEX_DYNAMICL1CACHE")
            remove("FEX_VOLATILEMETADATA")

            if (!isBox64) {
                if (preset.hideVm) put("FEX_HIDEHYPERVISORBIT", "1")
                for ((k, v) in finalExpert.fexEnvOverrides) {
                    if (k.startsWith("FEX_") && v.isNotBlank()) put(k, v)
                }
            } else {
                for ((k, v) in finalExpert.box64EnvOverrides) {
                    if (k.startsWith("BOX64_") && v.isNotBlank()) put(k, v)
                }
            }

            if (finalExpert.dxvkConfigOverrides.isNotEmpty()) {
                val dxvkStr = finalExpert.dxvkConfigOverrides.entries.joinToString(";") { "${it.key}=${it.value}" }
                PrismConfigCode.putMergedEnvVar(this, "DXVK_CONFIG", dxvkStr)
            }
            if (finalExpert.vkd3dConfigOverrides.isNotEmpty()) {
                PrismConfigCode.putMergedEnvVar(this, "VKD3D_CONFIG", finalExpert.vkd3dConfigOverrides.joinToString(","))
            }
            if (finalExpert.largeAddressAware) {
                put("WINE_LARGE_ADDRESS_AWARE", "1")
            }
            // Inject TU_DEBUG=sysmem ONLY on Adreno GPUs whose Turnip GMEM path is broken (830/83x/829, 810/812, 710/720/722)
            // AND only when running Turnip (NEVER on Adreno 840/850/825/740/750 or proprietary Qualcomm/System drivers).
            val shouldEmitSysmem = hardwareProfile.needsTurnipSysmem &&
                PrismHardwareTuning.isTurnipDriverName(driverVersion)
            if (shouldEmitSysmem && !has("TU_DEBUG")) {
                put("TU_DEBUG", "sysmem")
            }
        }

        val safeEnvForPayload = EnvVars().apply {
            for (k in combinedEnv) {
                val v = combinedEnv.get(k)
                if (v.isNotBlank()) put(k, v)
            }
        }.toString()

        val shouldApplyFrameGenEnabled = finalExpert.frameGenMode != null || frameGen ||
            effective in setOf(SocTier.MALI_DIMENSITY, SocTier.GENERIC_LOW_END, SocTier.XCLIPSE_RDNA)

        val payload = PrismConfigPayload(
            version = 2,
            label = preset.titleCn.take(48),
            screenSize = screenSize,
            displayServer = "native",
            renderer = preset.renderer,
            presentMode = finalExpert.rendererPresentMode ?: "fifo",
            filterMode = finalExpert.rendererFilterMode ?: -1,
            graphicsDriver = "",
            dxwrapper = dxwrapper,
            frameGenEnabled = frameGen,
            frameGenEngine = "wfg",
            frameGenMultiplier = 2,
            frameGenTargetRate = -1,
            frameGenFlowScale = 70,
            emulator = preset.emulator,
            fexCorePreset = if (isBox64) "" else preset.fexCorePreset,
            box64Preset = if (isBox64) preset.box64Preset else "",
            fullscreenStretched = preset.fullscreenStretched,
            audioDriver = finalExpert.audioDriverOverride ?: "",
            safeEnvVars = safeEnvForPayload,
            controlsProfileKey = preset.recommendedControlsKey.orEmpty(),
            applyGraphicsDriver = false,
            applyPresentMode = finalExpert.rendererPresentMode != null,
            applyFilterMode = finalExpert.rendererFilterMode != null,
            applyFrameGenEnabled = shouldApplyFrameGenEnabled,
            applyFrameGenParams = false,
            applyFullscreenStretched = false,
            applyAudioDriver = finalExpert.audioDriverOverride != null
        )

        return ResolvedPreset(
            preset = preset,
            effectiveSocTier = effective,
            payload = payload,
            driverVersion = driverVersion,
            dxvkVersion = dxvkVersion,
            vkd3dVersion = vkd3dVersion,
            ddrawWrapper = preset.ddrawWrapper,
            fpsLimit = fpsLimit,
            extraEnvVars = combinedEnv.toString(),
            execArgs = preset.execArgs,
            socAdaptationNote = buildHardwareAdaptationNote(hardwareProfile, effective),
            recommendedControlsKey = preset.recommendedControlsKey,
            effectiveExpertTuning = finalExpert,
            vkd3dLevel = finalExpert.vkd3dLevel ?: "12_1",
            hardwareProfile = hardwareProfile,
            driverResolution = driverResolution,
            dxvkResolution = dxvkResolution,
            vkd3dResolution = vkd3dResolution,
            resolvedMaxDeviceMemoryMb = resolvedMaxDeviceMemoryMb,
            resolvedCpuList = resolvedCpuList,
            resolvedCpuListWoW64 = resolvedCpuListWoW64,
            resolvedCompilerThreads = resolvedCompilerThreads,
            evidenceTier = preset.evidenceTier,
            knownFrictionNote = preset.knownFrictionNoteCn
        )
    }

    private fun shouldApplyDriverVersion(
        resolved: ResolvedPreset,
        currentVersion: String,
        forceOptimalDriver: Boolean,
        explicitInstalledDriver: String
    ): Boolean {
        val targetVersion = explicitInstalledDriver.ifEmpty { resolved.driverVersion.trim() }
        if (targetVersion.isEmpty()) return false
        val isOptimalInstalled = explicitInstalledDriver.isNotEmpty() || resolved.driverResolution.isOptimalInstalled
        return explicitInstalledDriver.isNotEmpty() ||
            (forceOptimalDriver && isOptimalInstalled) ||
            currentVersion.isEmpty() ||
            !PrismHardwareTuning.isTurnipCapable(resolved.hardwareProfile.gpuFamily) ||
            currentVersion.equals("System", ignoreCase = true) ||
            (isOptimalInstalled && !PrismHardwareTuning.isProprietaryDriverVersion(currentVersion))
    }

    private fun hasExplicitTuRenderMode(env: EnvVars): Boolean {
        if (env.get("TU_AUTOTUNE_ALGO").trim().isNotEmpty()) return true
        val tokens = env.get("TU_DEBUG")
            .split(',')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
        return "gmem" in tokens || "sysmem" in tokens
    }

    private fun isReplaceableControlsProfile(
        context: Context?,
        currentProfileId: String,
        prevAppliedCtrl: String
    ): Boolean {
        val trimmed = currentProfileId.trim()
        if (trimmed.isEmpty() || trimmed == "0") return true
        if (prevAppliedCtrl.isNotEmpty() && trimmed == prevAppliedCtrl) return true
        val id = trimmed.toIntOrNull() ?: return false
        if (id in 1..2 || id in 101..111) return true
        if (context != null) {
            val profile = runCatching {
                InputControlsManager(context.applicationContext).getProfile(id)
            }.getOrNull()
            if (profile != null && (!profile.profileKey.isNullOrBlank() || profile.builtinVersion > 0)) {
                return true
            }
        }
        return false
    }

    private fun seedMissingDxWrapperKeys(dxCfg: KeyValueSet) {
        val seed = KeyValueSet(SAFE_DXWRAPPER_CONFIG_SEED)
        for (entry in seed) {
            val k = entry[0]
            if (dxCfg.get(k).isEmpty()) {
                dxCfg.put(k, entry[1])
            }
        }
    }

    private fun isCustomAsyncDxvkVersion(version: String): Boolean {
        val lower = version.trim().lowercase(Locale.ROOT)
        return lower.contains("async") || lower.contains("sarek")
    }

    /**
     * Captures the shortcut's pre-preset values once in `prismPresetSnapshot`, or cleanly restores
     * the previous preset's changes before applying a new preset (A -> B without leftover keys).
     */
    private fun prepareShortcutSnapshotForApply(shortcut: Shortcut): JSONObject {
        val existingRaw = shortcut.getExtra(EXTRA_PRESET_SNAPSHOT, null)
        if (!existingRaw.isNullOrBlank()) {
            val parsed = runCatching { JSONObject(existingRaw) }.getOrNull()
            val extrasObj = parsed?.optJSONObject("extras")
            if (parsed != null && extrasObj != null) {
                // If user manually switched controlsProfile after previous preset auto-mounted one, preserve it
                val prevAppliedCtrl = parsed.optString("appliedControlsProfile", "").trim()
                val curCtrl = shortcut.getExtra("controlsProfile", "").trim()
                val userChangedControlsAfterPreset = curCtrl.isNotEmpty() && curCtrl != prevAppliedCtrl
                restoreSnapshotExtras(shortcut, extrasObj)
                if (userChangedControlsAfterPreset) {
                    shortcut.putExtra("controlsProfile", curCtrl)
                    extrasObj.put("controlsProfile", curCtrl)
                }
                return parsed
            }
        }
        val extrasObj = JSONObject()
        for (key in SNAPSHOT_TRACKED_KEYS) {
            val value = shortcut.getExtra(key, null)
            if (value == null) extrasObj.put(key, JSONObject.NULL)
            else extrasObj.put(key, value)
        }
        return JSONObject().apply {
            put("v", 1)
            put("extras", extrasObj)
        }
    }

    private fun restoreSnapshotExtras(shortcut: Shortcut, extrasObj: JSONObject) {
        val iter = extrasObj.keys()
        while (iter.hasNext()) {
            val key = iter.next()
            if (extrasObj.isNull(key)) {
                shortcut.putExtra(key, null)
            } else {
                shortcut.putExtra(key, extrasObj.optString(key, ""))
            }
        }
    }

    /**
     * Non-destructively restores a shortcut to its exact pre-preset configuration using `prismPresetSnapshot`
     * (preserving original user envVars, execArgs, custom drivers, FSR/SGSR, LSFG, CPU affinity, and custom controls).
     * Falls back to cleaning preset-managed keys for legacy shortcuts bound before snapshot support.
     */
    @JvmStatic
    fun clearPresetBinding(shortcut: Shortcut): Boolean {
        val hadPreset = shortcut.getExtra(EXTRA_PRESET_ID, "").isNotBlank() ||
            shortcut.getExtra(EXTRA_PRESET_SNAPSHOT, "").isNotBlank() ||
            shortcut.getExtra(EXTRA_CONTROLS_PROFILE_KEY, "").isNotBlank()
        val snapshotRaw = shortcut.getExtra(EXTRA_PRESET_SNAPSHOT, null)
        val parsed = if (!snapshotRaw.isNullOrBlank()) runCatching { JSONObject(snapshotRaw) }.getOrNull() else null
        val extrasObj = parsed?.optJSONObject("extras")

        if (extrasObj != null) {
            restoreSnapshotExtras(shortcut, extrasObj)
        } else {
            val hadAutoControlsKey = shortcut.getExtra(EXTRA_CONTROLS_PROFILE_KEY, "").isNotBlank()
            for (key in SNAPSHOT_TRACKED_KEYS) {
                if (key == "controlsProfile" && !hadAutoControlsKey) continue
                shortcut.putExtra(key, null)
            }
        }
        shortcut.putExtra(EXTRA_PRESET_SNAPSHOT, null)
        shortcut.putExtra(EXTRA_PRESET_ID, null)
        shortcut.putExtra("prismSceneProfile", null)
        shortcut.saveData()
        if (shortcut.getExtra("steamAppId", "").trim().isNotEmpty()) {
            runCatching { com.winlator.cmod.steam.SteamGames.changed() }
        }
        return hadPreset
    }

    /**
     * Applies verified per-game Wine registry fixes (idempotent; runs only when `.wine/user.reg`
     * or `.wine/system.reg` already exists in the container):
     * - Rain World (312520): `user.reg` `Software\\Wine\\AppDefaults\\RainWorld.exe\\DllOverrides` `"winhttp"="native,builtin"`
     * - Fallout 3 (22370) / New Vegas (22380) / Oblivion (22330): `system.reg` Bethesda `Installed Path`
     */
    @JvmStatic
    fun applyGameRegistryFixes(
        container: Container?,
        shortcut: Shortcut?,
        preset: PrismGamePreset
    ): List<String> {
        val rootDir = container?.rootDir ?: return emptyList()
        val wineDir = File(rootDir, ".wine")
        if (!wineDir.isDirectory) return emptyList()

        val applied = ArrayList<String>()
        val isRainWorld = preset.id == "rain_world" || 312520 in preset.steamAppIds
        if (isRainWorld) {
            val userReg = File(wineDir, "user.reg")
            if (userReg.isFile && upsertWineRegistryStringValue(
                    userReg,
                    "Software\\Wine\\AppDefaults\\RainWorld.exe\\DllOverrides",
                    "winhttp",
                    "native,builtin"
                )
            ) {
                applied.add("rain_world:winhttp")
            }
        }

        val bethesdaSubkey = when {
            preset.id == "fallout_3_goty" || 22370 in preset.steamAppIds -> "Fallout3"
            preset.id == "fallout_new_vegas" || 22380 in preset.steamAppIds -> "FalloutNV"
            preset.id == "oblivion_goty" || 22330 in preset.steamAppIds -> "Oblivion"
            else -> null
        }
        if (bethesdaSubkey != null) {
            val gameDir = extractWindowsGameDir(container, shortcut?.path)
            val systemReg = File(wineDir, "system.reg")
            if (!gameDir.isNullOrBlank() && systemReg.isFile && upsertWineRegistryStringValue(
                    systemReg,
                    "Software\\Wow6432Node\\Bethesda Softworks\\$bethesdaSubkey",
                    "Installed Path",
                    gameDir
                )
            ) {
                applied.add("bethesda:$bethesdaSubkey")
            }
        }
        return applied
    }

    internal fun extractWindowsGameDir(rawPath: String?): String? = extractWindowsGameDir(null, rawPath)

    internal fun extractWindowsGameDir(container: Container?, rawPath: String?): String? {
        if (rawPath.isNullOrBlank()) return null
        var cleaned = rawPath.trim()
        if (cleaned.startsWith("wine ", ignoreCase = true)) {
            cleaned = cleaned.substring(5).trim()
        }
        cleaned = cleaned.trim('"', '\'')
        if (cleaned.isEmpty()) return null

        // Wine dosdevices path (e.g. /home/xuser/.wine/dosdevices/c:/Games/FalloutNV/FalloutNV.exe)
        val dosDevMatch = Regex("""(?i)/dosdevices/([a-z]):/(.+)$""").find(cleaned.replace('\\', '/'))
        if (dosDevMatch != null) {
            val drive = dosDevMatch.groupValues[1].uppercase(Locale.ROOT)
            val rest = dosDevMatch.groupValues[2].replace('/', '\\')
            val lastSlash = rest.lastIndexOf('\\')
            return if (lastSlash >= 0) "$drive:\\${rest.substring(0, lastSlash + 1)}" else "$drive:\\"
        }

        // Direct POSIX path (from Android FileManager createShortcutDirectly / runFileDirectly)
        if (cleaned.startsWith("/")) {
            val normPosix = cleaned.replace('\\', '/').replace(Regex("""/+"""), "/")
            val lastSlash = normPosix.lastIndexOf('/')
            val parentPosix = if (lastSlash > 0) normPosix.substring(0, lastSlash) else "/"

            fun formatWinSubdir(driveLetter: String, relPath: String): String {
                val trimmedRel = relPath.trim('/')
                val letter = driveLetter.uppercase(Locale.ROOT)
                return if (trimmedRel.isEmpty()) "$letter:\\"
                else "$letter:\\${trimmedRel.replace('/', '\\')}\\"
            }

            // 1) Container .wine/drive_c/ -> C:\
            val driveCRoot = container?.rootDir?.let { File(it, ".wine/drive_c").path }
                ?.replace('\\', '/')
                ?.replace(Regex("""/+"""), "/")
                ?.trimEnd('/')
            if (!driveCRoot.isNullOrEmpty()) {
                if (parentPosix == driveCRoot) return "C:\\"
                if (parentPosix.startsWith("$driveCRoot/")) {
                    return formatWinSubdir("C", parentPosix.substring(driveCRoot.length + 1))
                }
            }

            // 2) Longest matching mount in container.drivesIterator() -> <DRIVE>:\
            if (container != null) {
                var bestDrive: String? = null
                var bestMount = ""
                for (drive in container.drivesIterator()) {
                    if (drive.size < 2) continue
                    val letter = drive[0].trim()
                    val mount = drive[1].trim().replace('\\', '/').replace(Regex("""/+"""), "/").trimEnd('/')
                    if (letter.isEmpty() || mount.isEmpty()) continue
                    val matches = parentPosix == mount || parentPosix.startsWith("$mount/")
                    if (matches && mount.length > bestMount.length) {
                        bestDrive = letter
                        bestMount = mount
                    }
                }
                if (bestDrive != null) {
                    val rel = if (parentPosix == bestMount) "" else parentPosix.substring(bestMount.length + 1)
                    return formatWinSubdir(bestDrive, rel)
                }
            }

            // 3) Fallback -> Z:\
            return formatWinSubdir("Z", parentPosix)
        }

        // Windows drive path (C:\... or D:/...)
        if (cleaned.length >= 3 && cleaned[0].isLetter() && cleaned[1] == ':' && cleaned[2] == '/') {
            cleaned = cleaned.replace('/', '\\')
        }
        val match = Regex("""([A-Za-z]:\\[^"\r\n]+)""").find(cleaned) ?: return null
        val winPath = match.groupValues[1].trim()
        val lastSlash = winPath.lastIndexOf('\\')
        if (lastSlash < 2) return null
        return winPath.substring(0, lastSlash + 1)
    }

    internal fun upsertWineRegistryStringValue(
        regFile: File,
        key: String,
        name: String,
        value: String
    ): Boolean {
        if (!regFile.isFile) return false
        return runCatching {
            val escKey = key.replace("\\", "\\\\").replace("\"", "\\\"")
            val escName = name.replace("\\", "\\\\").replace("\"", "\\\"")
            val escVal = value.replace("\\", "\\\\").replace("\"", "\\\"")
            val headerPrefix = "[$escKey]"
            val valuePrefix = "\"$escName\"="
            val targetLine = "\"$escName\"=\"$escVal\""

            val lines = regFile.readLines(StandardCharsets.UTF_8).toMutableList()
            var sectionStart = -1
            for (i in lines.indices) {
                if (lines[i].startsWith(headerPrefix, ignoreCase = true)) {
                    sectionStart = i
                    break
                }
            }

            if (sectionStart >= 0) {
                var sectionEnd = lines.size
                for (i in (sectionStart + 1) until lines.size) {
                    if (lines[i].startsWith("[")) {
                        sectionEnd = i
                        break
                    }
                }
                for (i in (sectionStart + 1) until sectionEnd) {
                    if (lines[i].startsWith(valuePrefix, ignoreCase = true)) {
                        if (lines[i] == targetLine) return@runCatching true
                        lines[i] = targetLine
                        writeRegFileSafely(regFile, lines.joinToString("\n") + "\n")
                        return@runCatching true
                    }
                }
                var insertAt = sectionEnd
                while (insertAt > sectionStart + 1 && lines[insertAt - 1].isBlank()) {
                    insertAt--
                }
                lines.add(insertAt, targetLine)
                writeRegFileSafely(regFile, lines.joinToString("\n") + "\n")
                return@runCatching true
            }

            val ticks1601To1970 = 86400L * (369L * 365L + 89L) * 10000000L
            val nowMs = System.currentTimeMillis()
            val winTime = nowMs * 10000L + ticks1601To1970
            val unixSec = nowMs / 1000L
            val timeHex = String.format(Locale.ENGLISH, "#time=%x%08x", winTime ushr 32, winTime.toInt())
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add("[$escKey] $unixSec")
            lines.add(timeHex)
            lines.add(targetLine)
            writeRegFileSafely(regFile, lines.joinToString("\n") + "\n")
            true
        }.getOrDefault(false)
    }

    private fun writeRegFileSafely(regFile: File, content: String) {
        val parent = regFile.parentFile
        if (parent != null && parent.isDirectory) {
            val tmp = File(parent, "${regFile.name}.prismtmp")
            tmp.writeText(content, StandardCharsets.UTF_8)
            if (tmp.renameTo(regFile)) return
            tmp.delete()
        }
        regFile.writeText(content, StandardCharsets.UTF_8)
    }

    /**
     * Safely applies a resolved game preset to a Shortcut.
     * - Records `prismPresetSnapshot` on first apply and restores cleanly on preset switch (A -> B).
     * - Preserves local game paths, saves, `freedreno`/custom graphics drivers (unless `forceOptimalDriver=true`),
     *   user FSR/SGSR/LSFG, user `DXVK_HUD`, user `TU_DEBUG`, custom `gplasync` DXVK, and pre-existing user `execArgs`/`envVars`.
     * - Wires dynamic RAM-aware VRAM, CPU affinity (`cpuList`/`cpuListWoW64`), optimal installed DXVK/VKD3D
     *   (auto-setting `async=1, asyncCache=1` when gplasync is active), differentiated audio driver,
     *   and real per-game registry fixes.
     */
    @JvmStatic
    @JvmOverloads
    fun applyPresetToShortcut(
        context: Context?,
        shortcut: Shortcut,
        preset: PrismGamePreset,
        requestedTier: SocTier = SocTier.AUTO,
        detectedTierOverride: SocTier? = null,
        applyControlsProfile: Boolean = true,
        forceOptimalDriver: Boolean = false,
        hardwareProfileOverride: HardwareProfile? = null,
        installedDriversOverride: List<String>? = null,
        installedDxvkOverride: List<String>? = null,
        installedVkd3dOverride: List<String>? = null,
        installedDriverIdOverride: String? = null,
        installedDxvkVersionOverride: String? = null,
        installedVkd3dVersionOverride: String? = null
    ): ResolvedPreset {
        val detected = detectedTierOverride ?: detectDeviceSocTier(context)
        val resolved = resolveForSoc(
            preset = preset,
            requestedTier = requestedTier,
            detectedTier = detected,
            context = context,
            hardwareProfileOverride = hardwareProfileOverride,
            installedDriversOverride = installedDriversOverride,
            installedDxvkOverride = installedDxvkOverride,
            installedVkd3dOverride = installedVkd3dOverride
        )
        val expert = resolved.effectiveExpertTuning

        // 0. Snapshot original user config (or restore clean pre-preset state when switching A -> B)
        val prevAppliedCtrl = runCatching {
            val raw = shortcut.getExtra(EXTRA_PRESET_SNAPSHOT, null)
            if (!raw.isNullOrBlank()) JSONObject(raw).optString("appliedControlsProfile", "").trim() else ""
        }.getOrDefault("")
        val snapshot = prepareShortcutSnapshotForApply(shortcut)

        // Snapshot user's pre-existing TU_DEBUG/TU_AUTOTUNE_ALGO, audioDriver, graphicsDriverConfig, and controlsProfile
        val preExistingEnv = EnvVars(
            shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty()
        )
        val hasUserPinnedTuRenderMode = hasExplicitTuRenderMode(preExistingEnv)
        val preExistingShortcutAudio = shortcut.getExtra("audioDriver", "").trim()
        val preExistingControlsProfile = shortcut.getExtra("controlsProfile", "").trim()

        // 1. Determine final Vulkan driver first so we never emit Turnip-only TU_DEBUG onto a preserved proprietary driver
        val explicitInstalledDriver = installedDriverIdOverride?.trim().orEmpty()
        val effectiveDriverVersion = explicitInstalledDriver.ifEmpty { resolved.driverVersion.trim() }
        val rawGfx = shortcut.getExtra("graphicsDriverConfig", shortcut.container.graphicsDriverConfig ?: "")
            .orEmpty()
            .ifBlank { SAFE_GFX_CONFIG_SEED }
        val gfxMap = GraphicsDriverConfigParser.parseGraphicsDriverConfig(rawGfx)
        val currentVersion = gfxMap["version"].orEmpty().trim()
        val shouldApplyDriver = shouldApplyDriverVersion(
            resolved = resolved,
            currentVersion = currentVersion,
            forceOptimalDriver = forceOptimalDriver,
            explicitInstalledDriver = explicitInstalledDriver
        )
        if (shouldApplyDriver) {
            gfxMap["version"] = effectiveDriverVersion
        }
        val finalDriverVersion = gfxMap["version"].orEmpty().trim()
        val skipTuDebugBecauseProprietary = !PrismHardwareTuning.isTurnipDriverName(finalDriverVersion) &&
            finalDriverVersion.isNotEmpty()
        val preserveTuDebug = hasUserPinnedTuRenderMode || skipTuDebugBecauseProprietary
        val payloadToApply = stripTuDebugIfPreserved(
            resolved.payload,
            if (preserveTuDebug) "preserve" else ""
        )

        // 2. Apply shared PrismConfigPayload fields without clobbering user driver/filter/LSFG/HUD (single save at end)
        PrismConfigCode.applyToShortcut(shortcut, payloadToApply, save = false)
        if (expert.audioDriverOverride == null && preset.audioDriver.isNotBlank()) {
            val containerAudio = shortcut.container?.audioDriver.orEmpty().trim()
            val canApplyPresetAudio = preExistingShortcutAudio.isEmpty() ||
                preExistingShortcutAudio.equals(Container.DEFAULT_AUDIO_DRIVER, ignoreCase = true) ||
                (containerAudio.isNotEmpty() && preExistingShortcutAudio.equals(containerAudio, ignoreCase = true))
            if (canApplyPresetAudio) {
                shortcut.putExtra("audioDriver", preset.audioDriver)
            }
        }

        // 3. Apply DX wrapper config (complete WineD3D seed, optimal installed DXVK + async/asyncCache, maxFrameLatency, VKD3D level, DDraw)
        val rawDx = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig ?: "").orEmpty()
        val dxCfg = KeyValueSet(if (rawDx.contains(",")) rawDx else SAFE_DXWRAPPER_CONFIG_SEED)
        seedMissingDxWrapperKeys(dxCfg)

        val isWineD3d = resolved.payload.dxwrapper.equals("wined3d", ignoreCase = true)
        val existingDxvkVersion = dxCfg.get("version").trim()
        val explicitInstalledDxvk = installedDxvkVersionOverride?.trim().orEmpty()
        val effectiveDxvkVersion = if (!isWineD3d && explicitInstalledDxvk.isNotEmpty()) {
            explicitInstalledDxvk
        } else {
            resolved.dxvkVersion.trim()
        }
        val effectiveDxvkOptimal = explicitInstalledDxvk.isNotEmpty() || (resolved.dxvkResolution?.isOptimalInstalled == true)
        val effectiveDxvkSupportsAsync = if (explicitInstalledDxvk.isNotEmpty()) {
            PrismHardwareTuning.supportsAsyncDxvkVersion(explicitInstalledDxvk)
        } else {
            resolved.dxvkResolution?.supportsAsync == true
        }
        val isUnityWithBlockedDxvk31 = preset.isUnity &&
            PrismHardwareTuning.isTurnipCapable(resolved.hardwareProfile.gpuFamily) &&
            PrismHardwareTuning.isDxvk31Series(existingDxvkVersion)
        val keepUserAsyncDxvk = !forceOptimalDriver &&
            !effectiveDxvkOptimal &&
            !isWineD3d &&
            resolved.effectiveSocTier !in setOf(SocTier.MALI_DIMENSITY, SocTier.GENERIC_LOW_END) &&
            isCustomAsyncDxvkVersion(existingDxvkVersion) &&
            !isUnityWithBlockedDxvk31
        if (!isWineD3d && effectiveDxvkVersion.isNotEmpty() && !keepUserAsyncDxvk) {
            dxCfg.put("version", effectiveDxvkVersion)
            val asyncFlag = if (effectiveDxvkSupportsAsync) "1" else "0"
            dxCfg.put("async", asyncFlag)
            dxCfg.put("asyncCache", asyncFlag)
        }
        val fpsStr = resolved.fpsLimit.toString()
        dxCfg.put("framerate", fpsStr)
        val explicitInstalledVkd3d = installedVkd3dVersionOverride?.trim().orEmpty()
        val effectiveVkd3dVersion = if (!isWineD3d &&
            !resolved.vkd3dVersion.equals("None", ignoreCase = true) &&
            explicitInstalledVkd3d.isNotEmpty()
        ) {
            explicitInstalledVkd3d
        } else {
            resolved.vkd3dVersion
        }
        dxCfg.put("vkd3dVersion", effectiveVkd3dVersion)
        if (!effectiveVkd3dVersion.equals("None", ignoreCase = true)) {
            dxCfg.put("vkd3dLevel", resolved.vkd3dLevel)
        }
        dxCfg.put("ddrawrapper", resolved.ddrawWrapper)
        if (!isWineD3d && expert.dxvkMaxFrameLatency != null) {
            dxCfg.put("maxFrameLatency", if (expert.dxvkMaxFrameLatency) "1" else "0")
        }
        if (isWineD3d) {
            expert.wined3dCsmt?.let { dxCfg.put("csmt", if (it) "3" else "0") }
            expert.wined3dStrictShaderMath?.let { dxCfg.put("strict_shader_math", if (it) "1" else "0") }
            expert.wined3dOffscreenMode?.let { dxCfg.put("OffscreenRenderingMode", it) }
            expert.wined3dRenderer?.let { dxCfg.put("renderer", it) }
            expert.wined3dVideoMemoryMb?.let { if (it > 0) dxCfg.put("videoMemorySize", it.toString()) }
        }
        shortcut.putExtra("dxwrapperConfig", dxCfg.toString())
        // Sync unified FPS limit across DXVK/VKD3D and X11/DisplayX native compositor; clear legacy split keys.
        shortcut.putExtra("nativeFpsLimit", fpsStr)
        shortcut.putExtra("nativeFpsLimiterEnabled", null)
        shortcut.putExtra("graphicsFpsPreset", null)

        // 4. Write graphicsDriverConfig with dynamic RAM-aware VRAM cap (original value tracked in prismPresetSnapshot)
        val targetVram = resolved.resolvedMaxDeviceMemoryMb
        if (targetVram > 0) {
            gfxMap["maxDeviceMemory"] = targetVram.toString()
        }
        shortcut.putExtra("graphicsDriverConfig", GraphicsDriverConfigParser.toGraphicsDriverConfig(gfxMap))

        // 5. Dynamic CPU affinity (tracked by snapshot for clean reset)
        if (resolved.resolvedCpuList.isNotBlank()) {
            shortcut.putExtra("cpuList", resolved.resolvedCpuList)
        }
        if (resolved.resolvedCpuListWoW64.isNotBlank()) {
            shortcut.putExtra("cpuListWoW64", resolved.resolvedCpuListWoW64)
        }

        // 6. Control style (Direct Touch / Gamepad / Relative Mouse) + ergonomic .icp auto-mount
        when (preset.controlStyle) {
            ControlStyle.DIRECT_TOUCH -> {
                shortcut.putExtra("simTouchScreen", "1")
                shortcut.putExtra("enableRelativeMouse", "0")
            }
            ControlStyle.GAMEPAD -> {
                shortcut.putExtra("simTouchScreen", "0")
                shortcut.putExtra("enableRelativeMouse", "0")
            }
            ControlStyle.RELATIVE_MOUSE -> {
                shortcut.putExtra("simTouchScreen", "0")
                shortcut.putExtra("enableRelativeMouse", "1")
            }
        }
        var appliedControlsId = ""
        if (applyControlsProfile) {
            val ctrlKey = normalizeControlsProfileKey(resolved.recommendedControlsKey).orEmpty()
            val canReplaceControls = isReplaceableControlsProfile(context, preExistingControlsProfile, prevAppliedCtrl)
            if (ctrlKey.isNotEmpty()) {
                shortcut.putExtra(EXTRA_CONTROLS_PROFILE_KEY, ctrlKey)
                if (canReplaceControls && context != null) {
                    val resolvedId = runCatching {
                        InputControlsManager(context.applicationContext).resolveProfileIdByKey(ctrlKey)
                    }.getOrDefault(0)
                    if (resolvedId > 0) {
                        appliedControlsId = resolvedId.toString()
                        shortcut.putExtra("controlsProfile", appliedControlsId)
                    }
                }
            } else {
                shortcut.putExtra(EXTRA_CONTROLS_PROFILE_KEY, null)
                if (canReplaceControls && preExistingControlsProfile.isNotEmpty() && preExistingControlsProfile != "0") {
                    shortcut.putExtra("controlsProfile", null)
                }
            }
        }

        // 7. Expert input / audio / CPU / locale / video / wincomponents / startupSelection
        expert.inputTypeMask?.let { shortcut.putExtra("inputType", it.toString()) }
        expert.exclusiveXInput?.let { shortcut.putExtra("exclusiveXInput", if (it) "1" else "0") }
        expert.hideCursor?.let { shortcut.putExtra("hideCursor", if (it) "1" else "0") }
        expert.midiSoundFont?.takeIf { it.isNotBlank() }?.let { shortcut.putExtra("midiSoundFont", it) }
        expert.syncCpuTopology?.let { shortcut.putExtra("syncCpuTopology", if (it) "1" else "0") }

        if (preset.locale.isNotBlank()) {
            shortcut.putExtra("lc_all", preset.locale)
        }
        if (preset.ffmpegSoftVideo) {
            shortcut.putExtra("builtinDecoder", "ffmpeg")
            shortcut.putExtra("softwareDecoding", "1")
        }
        if (preset.winComponents.isNotBlank()) {
            shortcut.putExtra("wincomponents", preset.winComponents)
        }
        if (preset.startupSelection != null) {
            shortcut.putExtra("startupSelection", preset.startupSelection.toString())
        }
        if (preset.category == PresetCategory.GALGAME_VN || preset.category == PresetCategory.RETRO_STRATEGY) {
            shortcut.putExtra("autoProxyDlls", "1")
        }

        // 8. Merge execArgs (deduplicated)
        if (resolved.execArgs.isNotBlank()) {
            var mergedArgs = shortcut.getExtra("execArgs")
            for (token in resolved.execArgs.trim().split(Regex("\\s+"))) {
                mergedArgs = PrismCrashRecovery.appendExecArgIfMissing(mergedArgs, token)
            }
            shortcut.putExtra("execArgs", mergedArgs)
        }

        // 9. Merge extended envVars cleanly (key-level merge for DXVK_CONFIG / WINEDLLOVERRIDES / VKD3D_CONFIG / TU_DEBUG)
        if (resolved.extraEnvVars.isNotBlank()) {
            val env = EnvVars(shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty())
            val extra = EnvVars(resolved.extraEnvVars)
            for (key in extra) {
                val value = extra.get(key)
                val skipTuDebug = key.equals("TU_DEBUG", ignoreCase = true) && preserveTuDebug
                if (value.isNotBlank() && !skipTuDebug) {
                    PrismConfigCode.putMergedEnvVar(env, key, value)
                }
            }
            if (extra.has("MESA_GL_VERSION_OVERRIDE")) {
                shortcut.putExtra("autoMesaGlVersionOverride", "0")
            }
            shortcut.putExtra("envVars", env.toString())
        }

        // 10. Verified per-game Wine registry fixes (Rain World Doorstop, Bethesda Installed Path)
        applyGameRegistryFixes(shortcut.container, shortcut, preset)

        snapshot.put("presetId", preset.id)
        snapshot.put("appliedControlsProfile", appliedControlsId)
        shortcut.putExtra(EXTRA_PRESET_SNAPSHOT, snapshot.toString())
        shortcut.putExtra(EXTRA_PRESET_ID, preset.id)
        shortcut.saveData()
        if (shortcut.getExtra("steamAppId", "").trim().isNotEmpty()) {
            runCatching { com.winlator.cmod.steam.SteamGames.changed() }
        }
        return resolved.copy(
            payload = payloadToApply,
            driverVersion = effectiveDriverVersion.ifEmpty { resolved.driverVersion },
            dxvkVersion = effectiveDxvkVersion.ifEmpty { resolved.dxvkVersion },
            vkd3dVersion = effectiveVkd3dVersion
        )
    }

    /**
     * Safely applies a resolved game preset to a Container (preserving drives, paths, saves, and proprietary drivers).
     */
    @JvmStatic
    @JvmOverloads
    fun applyPresetToContainer(
        context: Context?,
        container: Container,
        preset: PrismGamePreset,
        requestedTier: SocTier = SocTier.AUTO,
        detectedTierOverride: SocTier? = null,
        forceOptimalDriver: Boolean = false,
        hardwareProfileOverride: HardwareProfile? = null,
        installedDriversOverride: List<String>? = null,
        installedDxvkOverride: List<String>? = null,
        installedVkd3dOverride: List<String>? = null,
        installedDriverIdOverride: String? = null,
        installedDxvkVersionOverride: String? = null,
        installedVkd3dVersionOverride: String? = null
    ): ResolvedPreset {
        val detected = detectedTierOverride ?: detectDeviceSocTier(context)
        val resolved = resolveForSoc(
            preset = preset,
            requestedTier = requestedTier,
            detectedTier = detected,
            context = context,
            hardwareProfileOverride = hardwareProfileOverride,
            installedDriversOverride = installedDriversOverride,
            installedDxvkOverride = installedDxvkOverride,
            installedVkd3dOverride = installedVkd3dOverride
        )
        val expert = resolved.effectiveExpertTuning

        val preExistingEnv = EnvVars(container.envVars.orEmpty())
        val hasUserPinnedTuRenderMode = hasExplicitTuRenderMode(preExistingEnv)
        val explicitInstalledDriver = installedDriverIdOverride?.trim().orEmpty()
        val effectiveDriverVersion = explicitInstalledDriver.ifEmpty { resolved.driverVersion.trim() }
        val rawGfx = container.graphicsDriverConfig.orEmpty().ifBlank { SAFE_GFX_CONFIG_SEED }
        val gfxMap = GraphicsDriverConfigParser.parseGraphicsDriverConfig(rawGfx)
        val currentVersion = gfxMap["version"].orEmpty().trim()
        val shouldApplyDriver = shouldApplyDriverVersion(
            resolved = resolved,
            currentVersion = currentVersion,
            forceOptimalDriver = forceOptimalDriver,
            explicitInstalledDriver = explicitInstalledDriver
        )
        if (shouldApplyDriver) {
            gfxMap["version"] = effectiveDriverVersion
        }
        val finalDriverVersion = gfxMap["version"].orEmpty().trim()
        val skipTuDebugBecauseProprietary = !PrismHardwareTuning.isTurnipDriverName(finalDriverVersion) &&
            finalDriverVersion.isNotEmpty()
        val preserveTuDebug = hasUserPinnedTuRenderMode || skipTuDebugBecauseProprietary
        val payloadToApply = stripTuDebugIfPreserved(
            resolved.payload,
            if (preserveTuDebug) "preserve" else ""
        )

        PrismConfigCode.applyToContainer(container, payloadToApply, save = false)
        if (expert.audioDriverOverride == null && preset.audioDriver.isNotBlank()) {
            container.setAudioDriver(preset.audioDriver)
        }

        val rawDx = container.dxWrapperConfig.orEmpty()
        val dxCfg = KeyValueSet(if (rawDx.contains(",")) rawDx else SAFE_DXWRAPPER_CONFIG_SEED)
        seedMissingDxWrapperKeys(dxCfg)

        val isWineD3d = resolved.payload.dxwrapper.equals("wined3d", ignoreCase = true)
        val existingDxvkVersion = dxCfg.get("version").trim()
        val explicitInstalledDxvk = installedDxvkVersionOverride?.trim().orEmpty()
        val effectiveDxvkVersion = if (!isWineD3d && explicitInstalledDxvk.isNotEmpty()) {
            explicitInstalledDxvk
        } else {
            resolved.dxvkVersion.trim()
        }
        val effectiveDxvkOptimal = explicitInstalledDxvk.isNotEmpty() || (resolved.dxvkResolution?.isOptimalInstalled == true)
        val effectiveDxvkSupportsAsync = if (explicitInstalledDxvk.isNotEmpty()) {
            PrismHardwareTuning.supportsAsyncDxvkVersion(explicitInstalledDxvk)
        } else {
            resolved.dxvkResolution?.supportsAsync == true
        }
        val isUnityWithBlockedDxvk31 = preset.isUnity &&
            PrismHardwareTuning.isTurnipCapable(resolved.hardwareProfile.gpuFamily) &&
            PrismHardwareTuning.isDxvk31Series(existingDxvkVersion)
        val keepUserAsyncDxvk = !forceOptimalDriver &&
            !effectiveDxvkOptimal &&
            !isWineD3d &&
            resolved.effectiveSocTier !in setOf(SocTier.MALI_DIMENSITY, SocTier.GENERIC_LOW_END) &&
            isCustomAsyncDxvkVersion(existingDxvkVersion) &&
            !isUnityWithBlockedDxvk31
        if (!isWineD3d && effectiveDxvkVersion.isNotEmpty() && !keepUserAsyncDxvk) {
            dxCfg.put("version", effectiveDxvkVersion)
            val asyncFlag = if (effectiveDxvkSupportsAsync) "1" else "0"
            dxCfg.put("async", asyncFlag)
            dxCfg.put("asyncCache", asyncFlag)
        }
        val fpsStr = resolved.fpsLimit.toString()
        dxCfg.put("framerate", fpsStr)
        val explicitInstalledVkd3d = installedVkd3dVersionOverride?.trim().orEmpty()
        val effectiveVkd3dVersion = if (!isWineD3d &&
            !resolved.vkd3dVersion.equals("None", ignoreCase = true) &&
            explicitInstalledVkd3d.isNotEmpty()
        ) {
            explicitInstalledVkd3d
        } else {
            resolved.vkd3dVersion
        }
        dxCfg.put("vkd3dVersion", effectiveVkd3dVersion)
        if (!effectiveVkd3dVersion.equals("None", ignoreCase = true)) {
            dxCfg.put("vkd3dLevel", resolved.vkd3dLevel)
        }
        dxCfg.put("ddrawrapper", resolved.ddrawWrapper)
        if (!isWineD3d && expert.dxvkMaxFrameLatency != null) {
            dxCfg.put("maxFrameLatency", if (expert.dxvkMaxFrameLatency) "1" else "0")
        }
        if (isWineD3d) {
            expert.wined3dCsmt?.let { dxCfg.put("csmt", if (it) "3" else "0") }
            expert.wined3dStrictShaderMath?.let { dxCfg.put("strict_shader_math", if (it) "1" else "0") }
            expert.wined3dOffscreenMode?.let { dxCfg.put("OffscreenRenderingMode", it) }
            expert.wined3dRenderer?.let { dxCfg.put("renderer", it) }
            expert.wined3dVideoMemoryMb?.let { if (it > 0) dxCfg.put("videoMemorySize", it.toString()) }
        }
        container.setDXWrapperConfig(dxCfg.toString())
        // Sync unified FPS limit across DXVK/VKD3D and X11/DisplayX native compositor; clear legacy split keys.
        container.putExtra("nativeFpsLimit", fpsStr)
        container.putExtra("nativeFpsLimiterEnabled", null)
        container.putExtra("graphicsFpsPreset", null)

        val targetVram = resolved.resolvedMaxDeviceMemoryMb
        if (targetVram > 0) {
            gfxMap["maxDeviceMemory"] = targetVram.toString()
        }
        container.setGraphicsDriverConfig(GraphicsDriverConfigParser.toGraphicsDriverConfig(gfxMap))

        if (resolved.resolvedCpuList.isNotBlank()) {
            container.setCPUList(resolved.resolvedCpuList)
        }
        if (resolved.resolvedCpuListWoW64.isNotBlank()) {
            container.setCPUListWoW64(resolved.resolvedCpuListWoW64)
        }

        when (preset.controlStyle) {
            ControlStyle.DIRECT_TOUCH -> {
                container.putExtra("simTouchScreen", "1")
                container.putExtra("enableRelativeMouse", "0")
            }
            ControlStyle.GAMEPAD -> {
                container.putExtra("simTouchScreen", "0")
                container.putExtra("enableRelativeMouse", "0")
            }
            ControlStyle.RELATIVE_MOUSE -> {
                container.putExtra("simTouchScreen", "0")
                container.putExtra("enableRelativeMouse", "1")
            }
        }
        expert.inputTypeMask?.let { container.setInputType(it) }
        expert.exclusiveXInput?.let { container.setExclusiveXInput(it) }
        expert.hideCursor?.let { container.putExtra("hideCursor", if (it) "1" else "0") }
        expert.midiSoundFont?.takeIf { it.isNotBlank() }?.let { container.setMidiSoundFont(it) }
        expert.syncCpuTopology?.let { container.setSyncCpuTopology(it) }
        if (preset.category == PresetCategory.GALGAME_VN || preset.category == PresetCategory.RETRO_STRATEGY) {
            container.putExtra("autoProxyDlls", "1")
        }

        if (preset.locale.isNotBlank()) {
            container.setLC_ALL(preset.locale)
        }
        if (preset.ffmpegSoftVideo) {
            container.setBuiltinDecoder("ffmpeg")
            container.setSoftwareDecoding(true)
        }
        if (preset.winComponents.isNotBlank()) {
            container.setWinComponents(preset.winComponents)
        }
        if (preset.startupSelection != null) {
            container.setStartupSelection(preset.startupSelection)
        }
        if (resolved.extraEnvVars.isNotBlank()) {
            val env = EnvVars(container.envVars)
            val extra = EnvVars(resolved.extraEnvVars)
            for (key in extra) {
                val value = extra.get(key)
                val skipTuDebug = key.equals("TU_DEBUG", ignoreCase = true) && preserveTuDebug
                if (value.isNotBlank() && !skipTuDebug) {
                    PrismConfigCode.putMergedEnvVar(env, key, value)
                }
            }
            if (extra.has("MESA_GL_VERSION_OVERRIDE")) {
                container.putExtra("autoMesaGlVersionOverride", "0")
            }
            container.setEnvVars(env.toString())
        }
        applyGameRegistryFixes(container, null, preset)
        container.putExtra(EXTRA_PRESET_ID, preset.id)
        container.saveData()
        return resolved.copy(
            payload = payloadToApply,
            driverVersion = effectiveDriverVersion.ifEmpty { resolved.driverVersion },
            dxvkVersion = effectiveDxvkVersion.ifEmpty { resolved.dxvkVersion },
            vkd3dVersion = effectiveVkd3dVersion
        )
    }

    private fun stripTuDebugIfPreserved(
        payload: PrismConfigPayload,
        preExistingTuDebug: String
    ): PrismConfigPayload {
        if (preExistingTuDebug.isEmpty() || payload.safeEnvVars.isBlank()) return payload
        val filtered = EnvVars(payload.safeEnvVars)
        if (!filtered.has("TU_DEBUG")) return payload
        filtered.remove("TU_DEBUG")
        return payload.copy(safeEnvVars = filtered.toString())
    }

    /**
     * Convenience helper for container-level preset import dialogs where the host callback
     * subsequently runs PrismConfigCode.applyToContainer(container, payload).
     */
    @JvmStatic
    @JvmOverloads
    fun applyPresetToContainerById(
        context: Context,
        containerId: Int,
        preset: PrismGamePreset,
        requestedTier: SocTier = SocTier.AUTO,
        forceOptimalDriver: Boolean = false,
        installedDriverIdOverride: String? = null,
        installedDxvkVersionOverride: String? = null,
        installedVkd3dVersionOverride: String? = null
    ): ResolvedPreset {
        val detected = detectDeviceSocTier(context)
        var resolved = resolveForSoc(preset, requestedTier, detected, context = context)
        if (containerId > 0) {
            runCatching {
                val container = ContainerManager(context).getContainerById(containerId)
                if (container != null) {
                    resolved = applyPresetToContainer(
                        context = context,
                        container = container,
                        preset = preset,
                        requestedTier = requestedTier,
                        detectedTierOverride = detected,
                        forceOptimalDriver = forceOptimalDriver,
                        installedDriverIdOverride = installedDriverIdOverride,
                        installedDxvkVersionOverride = installedDxvkVersionOverride,
                        installedVkd3dVersionOverride = installedVkd3dVersionOverride
                    )
                }
            }
        }
        return resolved
    }

    @JvmStatic
    @JvmOverloads
    fun matchPresetsForShortcut(
        shortcut: Shortcut?,
        catalog: List<PrismGamePreset> = getCatalog()
    ): List<PresetMatch> {
        if (shortcut == null) return emptyList()
        val steamAppId = shortcut.getExtra("steamAppId").toIntOrNull()
        return matchPresets(
            gameTitle = shortcut.name,
            exePath = shortcut.path,
            steamAppId = steamAppId,
            catalog = catalog
        )
    }

    /**
     * Probes the shortcut's PE binary & game folder to select a hardware-adapted engine/category
     * baseline when no exact named game preset matches.
     */
    @JvmStatic
    @JvmOverloads
    fun matchEngineBaselineForShortcut(
        shortcut: Shortcut?,
        context: Context? = null
    ): PresetMatch? {
        if (shortcut == null) return null
        val container = shortcut.container
        val exeFile = PrismGameCompatEngine.resolveShortcutExeFile(container, shortcut) ?: return null
        val containerWinDir = container?.rootDir?.let { File(it, ".wine/drive_c/windows") }
        val probe = PrismPeInspector.probeGame(exeFile, exeFile.parentFile, containerWinDir)
        val baseline = findEngineBaseline(probe.engine, context) ?: return null
        return PresetMatch(
            preset = baseline,
            score = 420,
            reason = MatchReason.ENGINE_CATEGORY,
            detectedEngineLabel = probe.engineDisplayLabel
        )
    }

    /**
     * Exact game preset match first; falls back to PE/engine-category baseline when the game is
     * unlisted so users still get targeted anti-black-screen and hardware-adapted defaults.
     */
    @JvmStatic
    @JvmOverloads
    fun matchPresetsOrEngineBaselineForShortcut(
        shortcut: Shortcut?,
        context: Context? = null,
        catalog: List<PrismGamePreset> = getCatalog(context)
    ): List<PresetMatch> {
        val exact = matchPresetsForShortcut(shortcut, catalog)
        if (exact.isNotEmpty()) return exact
        return listOfNotNull(matchEngineBaselineForShortcut(shortcut, context))
    }

    /**
     * Strict auto-matching for preset recommendations and offline Steam AppID resolution.
     *
     * Design guarantees:
     * - Zero loose substring `contains` matching (eliminates `太吾异世录 -> 太吾绘卷`, `D:\Retro\* -> Terraria`, etc.).
     * - Inspects ONLY the single dedicated game root folder immediately enclosing the executable (stepping out of
     *   at most 2 binary subdirs like `Binaries/Win64`), never scanning arbitrary ancestor directories.
     * - Static + dynamic shared/generic `.exe` guard (`Game.exe`, `SiglusEngine.exe`, `BGI.exe`, `cs2.exe`, `Baldur.exe`,
     *   and any `.exe` shared by >=2 presets) requires exact title or exact dedicated-folder corroboration.
     * - `searchKeywords` NEVER participate in auto-matching (used only in interactive [searchCatalog]).
     */
    @JvmStatic
    @JvmOverloads
    fun matchPresets(
        gameTitle: String?,
        exePath: String?,
        steamAppId: Int? = null,
        catalog: List<PrismGamePreset> = getCatalog()
    ): List<PresetMatch> {
        val cleanedTitle = cleanTitleForMatch(gameTitle)
        val normTitle = normalizeKey(cleanedTitle)
        val titleIsGeneric = normTitle.length < 2 || normTitle in GENERIC_TITLE_NORMS

        val cleanPath = exePath?.trim()?.trim('"')?.trim('\'').orEmpty().replace('\\', '/')
        val segments = cleanPath.split('/').filter { it.isNotBlank() }
        val exeFileName = segments.lastOrNull()?.lowercase(Locale.ROOT).orEmpty()
        val exeStemNorm = normalizeKey(exeFileName.removeSuffix(".exe"))

        val dedicatedFolderRaw = extractDedicatedGameFolder(exePath)
        val cleanedFolder = cleanTitleForMatch(dedicatedFolderRaw)
        val normFolder = normalizeKey(cleanedFolder)

        // Dynamically detect any .exe shared across >= 2 presets in the active catalog
        val exeCounts = HashMap<String, Int>(catalog.size * 2)
        for (p in catalog) {
            val seenInPreset = HashSet<String>()
            for (exe in p.exeNames) {
                val lower = exe.trim().lowercase(Locale.ROOT)
                if (lower.isNotEmpty() && seenInPreset.add(lower)) {
                    exeCounts[lower] = (exeCounts[lower] ?: 0) + 1
                }
            }
        }
        val isSharedOrGenericExe = exeFileName.isNotEmpty() &&
            (exeFileName in GENERIC_OR_SHARED_EXES || (exeCounts[exeFileName] ?: 0) >= 2)

        val matches = ArrayList<PresetMatch>()
        for (preset in catalog) {
            var bestScore = 0
            var bestReason: MatchReason? = null

            val officialNames = listOf(preset.titleCn, preset.titleEn)
                .map(::normalizeKey)
                .filter(::isValidAutoMatchName)
                .toSet()
            val strictAliases = preset.aliases
                .map(::normalizeKey)
                .filter(::isValidAutoMatchName)
                .toSet()
            val allExactNames = officialNames + strictAliases

            // 1. Exact Steam AppID match
            if (steamAppId != null && steamAppId > 0 && steamAppId in preset.steamAppIds) {
                bestScore = 1000
                bestReason = MatchReason.STEAM_APP_ID
            }

            // 2. Exact .exe filename match (shared/generic exes require exact title or dedicated folder corroboration;
            //    explicit title installment/sub-series conflicts veto uncorroborated EXE matches)
            if (bestScore < 900 && exeFileName.isNotEmpty()) {
                val exactExe = preset.exeNames.any { it.equals(exeFileName, ignoreCase = true) }
                if (exactExe) {
                    val titleCorroborates = !titleIsGeneric && normTitle in allExactNames
                    val titleConflicts = !titleCorroborates &&
                        hasExplicitExeTitleConflict(cleanedTitle, titleIsGeneric, preset)
                    val folderCorroborates = normFolder.isNotEmpty() && normFolder in allExactNames && !titleConflicts
                    if (!isSharedOrGenericExe && !titleConflicts) {
                        bestScore = if (titleCorroborates || folderCorroborates) 920 else 900
                        bestReason = MatchReason.EXE_NAME
                    } else if (titleCorroborates || folderCorroborates) {
                        bestScore = 880
                        bestReason = MatchReason.EXE_NAME
                    }
                }
            }

            // 3. Exact normalized Chinese/English official title or strict single-game alias match
            if (bestScore < 800 && !titleIsGeneric) {
                when {
                    normTitle in officialNames -> {
                        bestScore = 820
                        bestReason = MatchReason.TITLE_EXACT
                    }
                    normTitle in strictAliases -> {
                        bestScore = 800
                        bestReason = MatchReason.TITLE_EXACT
                    }
                }
            }

            // 4. Dedicated game root folder exact match (NO ancestor scanning, NO substring contains)
            if (bestScore < 680 && normFolder.isNotEmpty() &&
                !hasTitleInstallmentConflict(cleanedTitle, titleIsGeneric, preset)
            ) {
                val uniqueExeStems = preset.exeNames
                    .filter { lowerExe ->
                        val lower = lowerExe.trim().lowercase(Locale.ROOT)
                        lower !in GENERIC_OR_SHARED_EXES && (exeCounts[lower] ?: 0) < 2
                    }
                    .map { normalizeKey(it.removeSuffix(".exe")) }
                    .filter { it.length >= 5 }
                    .toSet()

                when {
                    normFolder in officialNames || normFolder in uniqueExeStems -> {
                        bestScore = 700
                        bestReason = MatchReason.FOLDER_NAME
                    }
                    normFolder in strictAliases -> {
                        bestScore = 680
                        bestReason = MatchReason.FOLDER_NAME
                    }
                }
            }

            // 5. Unique non-shared .exe stem exact match (no bidirectional substring contains)
            if (bestScore < 560 && exeStemNorm.length >= 5 && !isSharedOrGenericExe &&
                !hasExplicitExeTitleConflict(cleanedTitle, titleIsGeneric, preset)
            ) {
                val stemHit = preset.exeNames.any { exe ->
                    val lower = exe.trim().lowercase(Locale.ROOT)
                    lower !in GENERIC_OR_SHARED_EXES &&
                        (exeCounts[lower] ?: 0) < 2 &&
                        normalizeKey(lower.removeSuffix(".exe")) == exeStemNorm
                }
                if (stemHit) {
                    bestScore = 560
                    bestReason = MatchReason.FUZZY_ALIAS
                }
            }

            if (bestScore > 0 && bestReason != null) {
                matches.add(PresetMatch(preset, bestScore, bestReason))
            }
        }

        return matches.sortedWith(compareByDescending<PresetMatch> { it.score }.thenBy { it.preset.titleCn })
    }

    @JvmStatic
    @JvmOverloads
    fun searchCatalog(
        query: String?,
        category: PresetCategory? = null,
        catalog: List<PrismGamePreset> = getCatalog()
    ): List<PrismGamePreset> {
        val base = if (category == null) catalog else catalog.filter { it.category == category }
        val q = query?.trim().orEmpty()
        if (q.isEmpty()) return base
        val qLower = q.lowercase(Locale.ROOT)
        val qNorm = normalizeKey(q)
        val qAppId = q.toIntOrNull()

        return base.filter { p ->
            (qAppId != null && qAppId in p.steamAppIds) ||
                p.titleCn.lowercase(Locale.ROOT).contains(qLower) ||
                p.titleEn.lowercase(Locale.ROOT).contains(qLower) ||
                p.tipCn.lowercase(Locale.ROOT).contains(qLower) ||
                p.aliases.any { it.lowercase(Locale.ROOT).contains(qLower) || (qNorm.length >= 2 && normalizeKey(it).contains(qNorm)) } ||
                p.searchKeywords.any { it.lowercase(Locale.ROOT).contains(qLower) || (qNorm.length >= 2 && normalizeKey(it).contains(qNorm)) } ||
                p.exeNames.any { it.lowercase(Locale.ROOT).contains(qLower) } ||
                (qNorm.length >= 2 && (normalizeKey(p.titleCn).contains(qNorm) || normalizeKey(p.titleEn).contains(qNorm)))
        }
    }

    /**
     * Parses a bundled or remote JSON preset catalog (either a top-level JSON array or `{"schemaVersion":1,"presets":[...]}`).
     * Parses every [PrismGamePreset] and nested [ExpertTuningSpec] field losslessly; malformed individual items are skipped gracefully.
     */
    @JvmStatic
    fun parseRemoteCatalogJson(jsonText: String?): List<PrismGamePreset> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val trimmed = jsonText.trim()
        val array = runCatching {
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                if (root.has("schemaVersion") && root.optInt("schemaVersion", 0) < 1) {
                    return emptyList()
                }
                root.optJSONArray("presets")
            }
        }.getOrNull() ?: return emptyList()
        return parsePresetArray(array)
    }

    @JvmStatic
    fun parseEngineBaselinesJson(jsonText: String?): List<PrismGamePreset> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val trimmed = jsonText.trim()
        if (!trimmed.startsWith("{")) return emptyList()
        val array = runCatching {
            val root = JSONObject(trimmed)
            if (root.has("schemaVersion") && root.optInt("schemaVersion", 0) < 1) {
                return emptyList()
            }
            root.optJSONArray("engineBaselines")
        }.getOrNull() ?: return emptyList()
        return parsePresetArray(array)
    }

    private fun parsePresetArray(array: JSONArray): List<PrismGamePreset> {
        val result = ArrayList<PrismGamePreset>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = optSafeString(obj, "id").trim()
            val titleCn = optSafeString(obj, "titleCn").trim()
            val titleEn = optSafeString(obj, "titleEn").trim().ifEmpty { titleCn }
            val tipCn = optSafeString(obj, "tipCn").trim()
            val category = PresetCategory.fromId(optSafeString(obj, "category")) ?: PresetCategory.INDIE_LIGHT
            if (id.isEmpty() || titleCn.isEmpty() || tipCn.isEmpty()) continue

            val dxwrapper = optSafeString(obj, "dxwrapper", "dxvk").ifBlank { "dxvk" }
            val defaultDxvk = if (dxwrapper.equals("wined3d", ignoreCase = true)) "" else "2.3.1"
            val dxvkVersion = if (obj.has("dxvkVersion") && !obj.isNull("dxvkVersion")) {
                obj.optString("dxvkVersion", defaultDxvk)
            } else {
                defaultDxvk
            }

            result.add(
                PrismGamePreset(
                    id = id,
                    titleCn = titleCn,
                    titleEn = titleEn,
                    category = category,
                    aliases = readStringList(obj.optJSONArray("aliases")),
                    searchKeywords = readStringList(obj.optJSONArray("searchKeywords")),
                    exeNames = readStringList(obj.optJSONArray("exeNames")),
                    steamAppIds = readIntList(obj.optJSONArray("steamAppIds")),
                    exeSteamAppIds = readStringIntMap(obj.optJSONObject("exeSteamAppIds")),
                    screenSize = optSafeString(obj, "screenSize", "1280x720")
                        .takeIf { it.matches(Regex("""\d{3,4}x\d{3,4}""")) } ?: "1280x720",
                    displayServer = "native",
                    renderer = when (optSafeString(obj, "renderer", "Vulkan")) {
                        "DisplayX" -> "DisplayX"
                        "EGL" -> "EGL"
                        else -> "Vulkan"
                    },
                    dxwrapper = dxwrapper,
                    dxvkVersion = dxvkVersion,
                    vkd3dVersion = optSafeString(obj, "vkd3dVersion", "None").ifBlank { "None" },
                    ddrawWrapper = optSafeString(obj, "ddrawWrapper", "none").ifBlank { "none" },
                    fpsLimit = obj.optInt("fpsLimit", 60).coerceIn(0, 120),
                    controlStyle = ControlStyle.fromId(optSafeString(obj, "controlStyle", "gamepad")),
                    emulator = if (optSafeString(obj, "emulator", "FEXCore").equals("Box64", true)) "Box64" else "FEXCore",
                    fexCorePreset = optSafeString(obj, "fexCorePreset", FEXCorePreset.INTERMEDIATE)
                        .ifBlank { FEXCorePreset.INTERMEDIATE },
                    box64Preset = optSafeString(obj, "box64Preset", Box64Preset.COMPATIBILITY)
                        .ifBlank { Box64Preset.COMPATIBILITY },
                    locale = optSafeString(obj, "locale", ""),
                    ffmpegSoftVideo = obj.optBoolean("ffmpegSoftVideo", false),
                    frameGenRecommended = obj.optBoolean("frameGenRecommended", false),
                    fullscreenStretched = obj.optBoolean("fullscreenStretched", false),
                    audioDriver = optSafeString(obj, "audioDriver", "alsa-oboe").ifBlank { "alsa-oboe" },
                    execArgs = optSafeString(obj, "execArgs", ""),
                    hideVm = obj.optBoolean("hideVm", false),
                    isUnity = obj.optBoolean("isUnity", false),
                    extraEnvVars = optSafeString(obj, "extraEnvVars", ""),
                    winComponents = optSafeString(obj, "winComponents", ""),
                    startupSelection = optNullableInt(obj, "startupSelection")?.toByte(),
                    recommendedRuntimes = readStringList(obj.optJSONArray("recommendedRuntimes")),
                    tuningArchetype = TuningArchetype.fromId(optSafeString(obj, "tuningArchetype"))
                        ?: TuningArchetype.MODERN_DX_STRATEGY,
                    expertTuning = parseExpertTuningSpec(obj.optJSONObject("expertTuning")),
                    recommendedControlsKey = normalizeControlsProfileKey(optSafeString(obj, "recommendedControlsKey")),
                    recommendedRuntimePackIds = readStringList(obj.optJSONArray("recommendedRuntimePackIds"))
                        .filter { it in VALID_RUNTIME_PACK_IDS },
                    recommendedRemoteComponentNote = optSafeString(obj, "recommendedRemoteComponentNote").trim(),
                    tipCn = tipCn,
                    evidenceTier = EvidenceTier.fromId(optSafeString(obj, "evidenceTier")),
                    knownFrictionNoteCn = optSafeString(obj, "knownFrictionNoteCn").trim(),
                    knownFrictionNoteEn = optSafeString(obj, "knownFrictionNoteEn").trim(),
                    vramTier = VramTier.entries.firstOrNull {
                        it.name.equals(optSafeString(obj, "vramTier").trim(), ignoreCase = true)
                    } ?: VramTier.STANDARD,
                    cpuAffinityProfile = CpuAffinityProfile.entries.firstOrNull {
                        it.name.equals(optSafeString(obj, "cpuAffinityProfile").trim(), ignoreCase = true)
                    } ?: CpuAffinityProfile.ALL_CORES,
                    preferredDxvkChain = readStringList(obj.optJSONArray("preferredDxvkChain")),
                    preferredVkd3dChain = readStringList(obj.optJSONArray("preferredVkd3dChain")),
                    preferProprietaryDriverFallback = obj.optBoolean("preferProprietaryDriverFallback", false)
                )
            )
        }
        return result
    }

    private fun parseExpertTuningSpec(obj: JSONObject?): ExpertTuningSpec? {
        if (obj == null) return null
        return ExpertTuningSpec(
            fexEnvOverrides = readStringMap(obj.optJSONObject("fexEnvOverrides")),
            box64EnvOverrides = readStringMap(obj.optJSONObject("box64EnvOverrides")),
            dxvkMaxFrameLatency = optNullableBoolean(obj, "dxvkMaxFrameLatency"),
            dxvkConfigOverrides = readStringMap(obj.optJSONObject("dxvkConfigOverrides")),
            vkd3dLevel = optNullableString(obj, "vkd3dLevel"),
            vkd3dConfigOverrides = readStringList(obj.optJSONArray("vkd3dConfigOverrides")).toSet(),
            wined3dCsmt = optNullableBoolean(obj, "wined3dCsmt"),
            wined3dStrictShaderMath = optNullableBoolean(obj, "wined3dStrictShaderMath"),
            wined3dRenderer = optNullableString(obj, "wined3dRenderer"),
            wined3dOffscreenMode = optNullableString(obj, "wined3dOffscreenMode"),
            wined3dVideoMemoryMb = optNullableInt(obj, "wined3dVideoMemoryMb"),
            maxDeviceMemoryMb = optNullableInt(obj, "maxDeviceMemoryMb"),
            rendererPresentMode = optNullableString(obj, "rendererPresentMode"),
            rendererFilterMode = optNullableInt(obj, "rendererFilterMode"),
            frameGenMode = optNullableString(obj, "frameGenMode"),
            audioDriverOverride = optNullableString(obj, "audioDriverOverride"),
            midiSoundFont = optNullableString(obj, "midiSoundFont"),
            syncCpuTopology = optNullableBoolean(obj, "syncCpuTopology"),
            inputTypeMask = optNullableInt(obj, "inputTypeMask"),
            exclusiveXInput = optNullableBoolean(obj, "exclusiveXInput"),
            hideCursor = optNullableBoolean(obj, "hideCursor"),
            largeAddressAware = obj.optBoolean("largeAddressAware", false)
        )
    }

    private fun optSafeString(obj: JSONObject, key: String, fallback: String = ""): String {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        return obj.optString(key, fallback)
    }

    private fun optNullableString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
    }

    private fun optNullableBoolean(obj: JSONObject, key: String): Boolean? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.opt(key)
        return when (v) {
            is Boolean -> v
            is String -> when (v.trim().lowercase(Locale.ROOT)) {
                "true", "1" -> true
                "false", "0" -> false
                else -> null
            }
            else -> null
        }
    }

    private fun optNullableInt(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.opt(key)
        return when (v) {
            is Number -> v.toInt()
            is String -> v.trim().toIntOrNull()
            else -> null
        }
    }

    private fun readStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<String, String>(obj.length())
        val iter = obj.keys()
        while (iter.hasNext()) {
            val k = iter.next().trim()
            if (k.isEmpty() || obj.isNull(k)) continue
            val v = obj.optString(k, "").trim()
            if (v.isNotEmpty()) map[k] = v
        }
        return map
    }

    private fun readStringIntMap(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<String, Int>(obj.length())
        val iter = obj.keys()
        while (iter.hasNext()) {
            val k = iter.next().trim()
            if (k.isEmpty() || obj.isNull(k)) continue
            val v = obj.optInt(k, -1)
            if (v > 0) map[k] = v
        }
        return map
    }

    internal fun cleanTitleForMatch(raw: String?): String {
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

    internal fun extractDedicatedGameFolder(exePath: String?): String? {
        if (exePath.isNullOrBlank()) return null
        val segments = exePath.trim().trim('"', '\'').replace('\\', '/').split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        var idx = segments.size - 2
        var stepped = 0
        while (idx >= 0 && stepped < 2) {
            val lower = segments[idx].trim().lowercase(Locale.ROOT)
            if (lower in BINARY_SUBDIRS) {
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
        if (lower in HUB_FOLDERS || lower.endsWith("_data")) return null
        return candidate.takeIf { it.length >= 2 }
    }

    private fun isValidAutoMatchName(norm: String): Boolean {
        if (norm.length < 2) return false
        if (norm in GENERIC_TITLE_NORMS) return false
        if (CJK_REGEX.containsMatchIn(norm)) return true
        // Non-CJK strict auto-match requires >= 3 chars (blocks 2-letter ASCII codes like HK/UT/TR/VS/SG/RM/D2/H3)
        return norm.length >= 3
    }

    private fun hasExplicitExeTitleConflict(
        cleanedTitle: String,
        titleIsGeneric: Boolean,
        preset: PrismGamePreset
    ): Boolean {
        if (titleIsGeneric || cleanedTitle.isBlank()) return false
        val titleNums = extractInstallmentNums(cleanedTitle)
        if (titleNums.isNotEmpty()) {
            val presetNums = extractInstallmentNums("${preset.titleCn} ${preset.titleEn}")
            if (titleNums != presetNums) {
                val onlyOneVsImplicit = titleNums == setOf(1) && presetNums.isEmpty()
                if (!onlyOneVsImplicit) return true
            }
        }
        val titleTags = extractSubseriesTags(cleanedTitle)
        if (titleTags.isNotEmpty()) {
            val presetTags = extractSubseriesTags("${preset.titleCn} ${preset.titleEn}")
            if (titleTags != presetTags) return true
        }
        return false
    }

    private fun hasTitleInstallmentConflict(
        cleanedTitle: String,
        titleIsGeneric: Boolean,
        preset: PrismGamePreset
    ): Boolean {
        if (titleIsGeneric || cleanedTitle.isBlank()) return false
        val titleNums = extractInstallmentNums(cleanedTitle)
        val presetNums = extractInstallmentNums("${preset.titleCn} ${preset.titleEn}")
        if (titleNums != presetNums) {
            val onlyOneVsImplicit = (titleNums == setOf(1) && presetNums.isEmpty()) ||
                (presetNums == setOf(1) && titleNums.isEmpty())
            if (!onlyOneVsImplicit) return true
        }
        val titleTags = extractSubseriesTags(cleanedTitle)
        val presetTags = extractSubseriesTags("${preset.titleCn} ${preset.titleEn}")
        if (titleTags != presetTags) return true
        return false
    }

    private fun extractInstallmentNums(raw: String): Set<Int> {
        val folded = foldUnicode(raw).lowercase(Locale.ROOT)
        val tokens = NORMALIZE_REGEX.split(folded).filter { it.isNotEmpty() }
        val nums = LinkedHashSet<Int>()
        for (tok in tokens) {
            val v = tok.toIntOrNull()
            if (v != null) {
                if (v in 0..20) nums.add(v)
                continue
            }
            val roman = ROMAN_NUMERALS[tok]
            if (roman != null) {
                nums.add(roman)
                continue
            }
            val m = Regex("""^(?:[a-z\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF]+)(\d{1,2})$""").matchEntire(tok)
            if (m != null) {
                val n = m.groupValues[1].toIntOrNull()
                if (n != null && n in 0..20) nums.add(n)
            }
        }
        val cjkTail = Regex("""[\u4E00-\u9FFF]([一二三四五六七八九十])(?:\s|$|[：:\-—–/代部章版])""").findAll(folded)
        for (m in cjkTail) {
            CJK_NUMERALS[m.groupValues[1].first()]?.let { nums.add(it) }
        }
        return nums
    }

    private fun extractSubseriesTags(raw: String): Set<String> {
        val folded = foldUnicode(raw).lowercase(Locale.ROOT)
        val tokens = NORMALIZE_REGEX.split(folded).filter { it.isNotEmpty() }.toSet()
        val found = LinkedHashSet<String>()
        for (tag in DISTINCT_SUBSERIES_TAGS) {
            if (CJK_REGEX.containsMatchIn(tag)) {
                if (folded.contains(tag)) found.add(tag)
            } else if (tag in tokens) {
                found.add(tag)
            }
        }
        return found
    }

    private fun foldUnicode(text: String): String {
        val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val nfd = Normalizer.normalize(nfkc, Normalizer.Form.NFD)
        return DIACRITIC_REGEX.replace(nfd, "")
            .replace("™", "")
            .replace("®", "")
            .replace("©", "")
    }

    @JvmStatic
    @JvmOverloads
    fun refreshRemoteCatalog(
        context: Context,
        url: String = DEFAULT_REMOTE_CATALOG_URL
    ): RemoteRefreshResult {
        GitHubMirrorManager.init(context)
        val client = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
        return try {
            GitHubMirrorManager.executeWithFallback(client, url).use { resp ->
                val body = resp.body?.string().orEmpty()
                val parsed = parseRemoteCatalogJson(body)
                if (parsed.isEmpty()) {
                    return RemoteRefreshResult(
                        ok = false,
                        mergedCount = getCatalog(context).size,
                        remoteCount = 0,
                        error = "Empty remote preset catalog"
                    )
                }
                cachedRemotePresets = parsed
                val parsedBaselines = parseEngineBaselinesJson(body)
                if (parsedBaselines.isNotEmpty()) {
                    cachedRemoteEngineBaselines = parsedBaselines
                }
                cacheLoaded = true
                runCatching {
                    File(context.filesDir, CACHE_FILENAME).writeText(body, StandardCharsets.UTF_8)
                }
                RemoteRefreshResult(
                    ok = true,
                    mergedCount = getCatalog(context).size,
                    remoteCount = parsed.size
                )
            }
        } catch (e: Exception) {
            Log.d(TAG, "Remote preset refresh fell back to offline catalog: ${e.message}")
            RemoteRefreshResult(
                ok = false,
                mergedCount = getCatalog(context).size,
                remoteCount = 0,
                error = e.message
            )
        }
    }

    private fun loadCachedRemotePresets(context: Context) {
        cacheLoaded = true
        runCatching {
            val file = File(context.filesDir, CACHE_FILENAME)
            if (!file.isFile) return
            val text = file.readText(StandardCharsets.UTF_8)
            val parsed = parseRemoteCatalogJson(text)
            if (parsed.isNotEmpty()) {
                cachedRemotePresets = parsed
            }
            val parsedBaselines = parseEngineBaselinesJson(text)
            if (parsedBaselines.isNotEmpty()) {
                cachedRemoteEngineBaselines = parsedBaselines
            }
        }
    }

    private fun readStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val list = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val s = array.optString(i).trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun readIntList(array: JSONArray?): List<Int> {
        if (array == null) return emptyList()
        val list = ArrayList<Int>(array.length())
        for (i in 0 until array.length()) {
            val v = array.optInt(i, -1)
            if (v > 0) list.add(v)
        }
        return list
    }

    private fun normalizeKey(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val folded = foldUnicode(text.trim()).lowercase(Locale.ROOT)
        return NORMALIZE_REGEX.replace(folded, "")
    }
}

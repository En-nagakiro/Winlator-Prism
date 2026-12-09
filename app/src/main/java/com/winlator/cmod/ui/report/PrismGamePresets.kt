package com.winlator.cmod.ui.report

import android.content.Context
import android.os.Build
import android.util.Log
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contentdialog.GraphicsDriverConfigDialog
import com.winlator.cmod.core.ComponentResolution
import com.winlator.cmod.core.CpuAffinityProfile
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.GitHubMirrorManager
import com.winlator.cmod.core.GpuFamily
import com.winlator.cmod.core.HardwareProfile
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.core.PrismCrashRecovery
import com.winlator.cmod.core.PrismHardwareTuning
import com.winlator.cmod.core.VramTier
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.inputcontrols.InputControlsManager
import com.winlator.cmod.winhandler.WinHandler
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
    FUZZY_ALIAS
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
        if (execArgs.contains("-dx11", ignoreCase = true)) parts.add("强制 DX11")
        if (preset.hideVm) parts.add("隐藏虚拟化标识")
        if (t.largeAddressAware) parts.add("32位 4GB 大内存")
        if (t.vkd3dConfigOverrides.contains("nodxr")) parts.add("VKD3D 禁光追")
        if (payload.displayServer == "java") parts.add("X11 显示服务")
        if (preset.ffmpegSoftVideo) parts.add("FFmpeg 视频软解")
        if (!ddrawWrapper.equals("none", ignoreCase = true)) parts.add(ddrawWrapper.uppercase(Locale.ROOT))
        if (!t.midiSoundFont.isNullOrBlank()) parts.add("MIDI 音源")
        return parts.joinToString(" · ")
    }
}

data class PresetMatch(
    val preset: PrismGamePreset,
    val score: Int,
    val reason: MatchReason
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

    const val CONTROLS_KEY_PARRY_2D_NINE_SOLS = "parry_2d_nine_sols"
    const val CONTROLS_KEY_SOULS_SEKIRO_ARPG = "souls_sekiro_arpg"
    const val CONTROLS_KEY_FPS_TPS_TOUCH = "fps_tps_touch"
    const val CONTROLS_KEY_TOUCH_ASSIST_MINIMAL = "touch_assist_minimal"
    const val CONTROLS_KEY_METROIDVANIA_2D = "metroidvania_2d"
    const val CONTROLS_KEY_HACK_SLASH_3D = "hack_slash_3d"
    const val CONTROLS_KEY_ISOMETRIC_ACTION_SHMUP = "isometric_action_shmup"
    const val CONTROLS_KEY_STANDARD_GAMEPAD = "standard_gamepad"

    @JvmField
    val VALID_CONTROLS_PROFILE_KEYS: Map<String, String> = linkedMapOf(
        CONTROLS_KEY_PARRY_2D_NINE_SOLS to "2D 弹反动作（九日）",
        CONTROLS_KEY_SOULS_SEKIRO_ARPG to "3D 魂系弹反（只狼）",
        CONTROLS_KEY_FPS_TPS_TOUCH to "FPS / TPS 触屏射击",
        CONTROLS_KEY_TOUCH_ASSIST_MINIMAL to "极简触屏辅助键",
        CONTROLS_KEY_METROIDVANIA_2D to "2D 类银河 / 平台跳跃",
        CONTROLS_KEY_HACK_SLASH_3D to "3D 动作连招",
        CONTROLS_KEY_ISOMETRIC_ACTION_SHMUP to "俯视角动作 / 弹幕",
        CONTROLS_KEY_STANDARD_GAMEPAD to "标准双摇杆手柄"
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

    private val MODERN_DX11_DXVK_CHAIN = listOf(
        "2.7.1-arm64ec-gplasync-fix-leegao",
        "2.6.2-arm64ec-gplasync",
        "2.4.1-arm64ec-gplasync",
        "2.3.1-gplasync"
    )
    private val UNITY_DX11_DXVK_CHAIN = listOf(
        "2.7.1-arm64ec-gplasync-fix-leegao",
        "2.4.1-arm64ec-gplasync",
        "2.3.1-gplasync"
    )
    private val CLASSIC_DX9_DXVK_CHAIN = listOf(
        "2.4.1-arm64ec-gplasync",
        "2.3.1-gplasync",
        "1.12.0-sarek",
        "1.10.3-async"
    )
    private val MODERN_VKD3D_CHAIN = listOf(
        "3.0.1-gamesir",
        "2.14.1-arm64ec",
        "proton-3.0b-2763dd2"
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
    fun controlsProfileLabelForKey(key: String?): String =
        if (key.isNullOrBlank()) "" else VALID_CONTROLS_PROFILE_KEYS[key.trim()].orEmpty()
    const val DEFAULT_REMOTE_CATALOG_URL =
        "https://raw.githubusercontent.com/Winlator-Prism/winlator-prism/prism-5.0/presets/prism_game_presets.json"
    private const val CACHE_FILENAME = "prism_presets_cache.json"
    private const val SAFE_DXWRAPPER_CONFIG_SEED =
        "version=2.3.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"
    private const val SAFE_GFX_CONFIG_SEED =
        "vulkanVersion=1.3;version=;blacklistedExtensions=;maxDeviceMemory=0;presentMode=mailbox;syncFrame=0;disablePresentWait=0;resourceType=auto;bcnEmulation=auto;bcnEmulationType=compute;bcnEmulationCache=0;gpuName=Device"

    private const val CLASSIC_BGM_WINCOMPONENTS =
        "direct3d=1,directsound=0,directmusic=1,directshow=1,directplay=0,xaudio=0,vcrun2010=1"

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

    val BUILTIN_PRESETS: List<PrismGamePreset> = listOf(
        // =========================================================================
        // 1. 独立游戏 / 轻度 (INDIE_LIGHT) — 56 games
        // =========================================================================
        PrismGamePreset(
            id = "hollow_knight",
            titleCn = "空洞骑士",
            titleEn = "Hollow Knight",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("HollowKnight"),
            searchKeywords = listOf("空洞", "HK"),
            exeNames = listOf("hollow_knight.exe"),
            steamAppIds = listOf(367520),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            expertTuning = ExpertTuningSpec(fexEnvOverrides = mapOf("FEX_MONOHACKS" to "1")),
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 引擎经典作，已附加 -force-gfx-direct 防止读图闪退；建议连接手柄或开启极简虚拟按键。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "hollow_knight_silksong",
            titleCn = "空洞骑士：丝之歌",
            titleEn = "Hollow Knight: Silksong",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("丝之歌", "Silksong"),
            searchKeywords = listOf("空洞丝之歌"),
            exeNames = listOf("Hollow Knight Silksong.exe", "Silksong.exe"),
            steamAppIds = listOf(1030300),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            expertTuning = ExpertTuningSpec(fexEnvOverrides = mapOf("FEX_MONOHACKS" to "1")),
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "沿用 Unity 渲染管线，已自动添加 -force-gfx-direct 与 60 帧稳帧方案。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "stardew_valley",
            titleCn = "星露谷物语",
            titleEn = "Stardew Valley",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("星露谷", "Stardew"),
            searchKeywords = listOf("SMAPI"),
            exeNames = listOf("Stardew Valley.exe", "StardewModdingAPI.exe"),
            steamAppIds = listOf(413150),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            extraEnvVars = "WINEDLLOVERRIDES=icu=n",
            recommendedRuntimes = listOf(".NET Desktop / XNA"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            recommendedRuntimePackIds = listOf("dotnet_indie_pack", "vc_dx_pack"),
            tipCn = "支持直触屏点击操作；若装大量 SMAPI Mod 闪退，可在急救箱切 Box64 重试。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dead_cells",
            titleCn = "死亡细胞",
            titleEn = "Dead Cells",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("重生细胞", "DeadCells"),
            exeNames = listOf("deadcells.exe", "deadcells_gl.exe"),
            steamAppIds = listOf(588650),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "优先使用 DirectX 启动项而非 OpenGL；60 帧锁帧可兼顾手感与低发热。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "hades",
            titleCn = "哈迪斯",
            titleEn = "Hades",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("黑帝斯"),
            searchKeywords = listOf("冥界"),
            exeNames = listOf("Hades.exe"),
            steamAppIds = listOf(1145360),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "请指向 x64/Hades.exe（DirectX 11 模式），Vulkan 模式在部分驱动下易黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "hades_2",
            titleCn = "哈迪斯 2",
            titleEn = "Hades II",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("黑帝斯2", "Hades2", "Hades II"),
            exeNames = listOf("Hades2.exe"),
            steamAppIds = listOf(1145350),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "中端芯片建议保持 720p + 60 帧上限，特效拉中即可全程满帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "slay_the_spire",
            titleCn = "杀戮尖塔",
            titleEn = "Slay the Spire",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("SlayTheSpire"),
            searchKeywords = listOf("爬塔", "尖塔", "STS"),
            exeNames = listOf("SlayTheSpire.exe"),
            steamAppIds = listOf(646570),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 卡牌神作，直触屏拖牌极其跟手，WineD3D 渲染稳定且极省电。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            knownFrictionNoteCn = "内置 32 位 Java/LWJGL OpenGL 在部分驱动下易闪退；若点开即退，请尝试在急救箱切 Box64 或确认 Turnip OpenGL 正常。",
            knownFrictionNoteEn = "Bundled Java/LWJGL OpenGL can exit immediately on first launch; try switching emulator to Box64 or verify Turnip OpenGL."
        ),
        PrismGamePreset(
            id = "balatro",
            titleCn = "小丑牌",
            titleEn = "Balatro",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("巴拉特罗"),
            searchKeywords = listOf("扑克牌"),
            exeNames = listOf("Balatro.exe"),
            steamAppIds = listOf(2379780),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "LÖVE2D 引擎，已开启直触屏模式，手机直接点选出牌毫无门槛。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "cuphead",
            titleCn = "茶杯头",
            titleEn = "Cuphead",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("茶杯头大冒险"),
            exeNames = listOf("Cuphead.exe"),
            steamAppIds = listOf(268910),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            expertTuning = ExpertTuningSpec(fexEnvOverrides = mapOf("FEX_MONOHACKS" to "1")),
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 2D 动作名作，强制 -force-gfx-direct 避免过场掉帧，强烈建议外接手柄。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "celeste",
            titleCn = "蔚蓝",
            titleEn = "Celeste",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("蔚蓝山"),
            searchKeywords = listOf("爬山"),
            exeNames = listOf("Celeste.exe"),
            steamAppIds = listOf(504230),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("XNA / .NET"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("dotnet_indie_pack", "vc_dx_pack"),
            tipCn = "若遇到音频无声，可在容器运行库中心一键补齐 OpenAL 与 VC++。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "undertale",
            titleCn = "传说之下",
            titleEn = "UNDERTALE",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("地底传说"),
            searchKeywords = listOf("UT"),
            exeNames = listOf("UNDERTALE.exe"),
            steamAppIds = listOf(391540),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "Box64",
            box64Preset = Box64Preset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            expertTuning = ExpertTuningSpec(inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "32 位 GameMaker 游戏，打中文补丁后用 Box64 + WineD3D 最稳，不易弹窗闪退。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            knownFrictionNoteCn = "GameMaker 老版本手柄识别率偏低（约 70% 反馈为手柄问题）；已切换 XInput+DInput 兼容，若仍失灵请切触屏键盘映射。",
            knownFrictionNoteEn = "Legacy GameMaker has frequent gamepad detection issues; preset enables XInput+DInput compatibility, or fall back to keyboard keys."
        ),
        PrismGamePreset(
            id = "terraria",
            titleCn = "泰拉瑞亚",
            titleEn = "Terraria",
            category = PresetCategory.INDIE_LIGHT,
            aliases = emptyList(),
            searchKeywords = listOf("泰拉", "TR", "tModLoader"),
            exeNames = listOf("Terraria.exe"),
            steamAppIds = listOf(105600),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            recommendedRuntimes = listOf(".NET Framework", "XNA"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("dotnet_indie_pack", "vc_dx_pack"),
            tipCn = "PC 端 Mod 生态丰富；首次启动前请在运行库中心补全 XNA / .NET 组件。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN,
            knownFrictionNoteCn = "首次启动必须安装 .NET / XNA 运行库包（dotnet_indie_pack），否则极易黑屏或无窗口闪退。",
            knownFrictionNoteEn = "Requires .NET and XNA runtimes (dotnet_indie_pack) before first launch to prevent black screen or immediate exit."
        ),
        PrismGamePreset(
            id = "ori_wotw",
            titleCn = "精灵与萤火意志",
            titleEn = "Ori and the Will of the Wisps",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("奥日2", "Ori 2", "精灵与森林"),
            searchKeywords = listOf("奥日", "Ori"),
            exeNames = listOf("oriwotw.exe", "oriDE.exe"),
            steamAppIds = listOf(1057090, 387290),
            exeSteamAppIds = mapOf("oriwotw.exe" to 1057090, "oriDE.exe" to 387290),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "Unity 重度光影作品，已添加 -force-gfx-direct 并关闭调试日志防止显存溢出。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "vampire_survivors",
            titleCn = "吸血鬼幸存者",
            titleEn = "Vampire Survivors",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("VampireSurvivors"),
            searchKeywords = listOf("幸存者", "割草", "VS"),
            exeNames = listOf("VampireSurvivors.exe"),
            steamAppIds = listOf(1794680),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "新版已迁移至 Unity 引擎，60 帧上限可缓解后期满屏弹幕时的发热降频。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "isaac_repentance",
            titleCn = "以撒的结合：忏悔",
            titleEn = "The Binding of Isaac: Rebirth",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("以撒的结合", "Binding of Isaac"),
            searchKeywords = listOf("以撒", "忏悔", "胎衣", "Isaac"),
            exeNames = listOf("isaac-ng.exe"),
            steamAppIds = listOf(250900),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 2D 肉鸽，WineD3D 下稳定性极佳，建议关闭垂直同步以外的补帧选项。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES
        ),
        PrismGamePreset(
            id = "factorio",
            titleCn = "异星工厂",
            titleEn = "Factorio",
            category = PresetCategory.INDIE_LIGHT,
            aliases = emptyList(),
            searchKeywords = listOf("工厂", "造工厂"),
            exeNames = listOf("factorio.exe"),
            steamAppIds = listOf(427520),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "吃单核与内存，建议保持 720p 并在游戏内开启低画质贴图以容纳超大基地。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "rimworld",
            titleCn = "环世界",
            titleEn = "RimWorld",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("边缘世界"),
            searchKeywords = listOf("小人国"),
            exeNames = listOf("RimWorldWin64.exe"),
            steamAppIds = listOf(294100),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            expertTuning = ExpertTuningSpec(fexEnvOverrides = mapOf("FEX_MONOHACKS" to "1")),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "直触屏点选建造非常顺手；Unity 64 位版本建议配 8GB 以上运存，少量 Mod 更流畅。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "Unity Mono 大量 Mod 易触发内存耗尽或启动卡死（已加 -force-gfx-direct 与 FEX_MONOHACKS）；请精简 Mod 并保证 8GB+ 运存。",
            knownFrictionNoteEn = "Heavy RimWorld mod lists can exhaust RAM or stall Unity Mono boot (preset enables -force-gfx-direct + FEX_MONOHACKS)."
        ),
        PrismGamePreset(
            id = "dont_starve_together",
            titleCn = "饥荒：联机版",
            titleEn = "Don't Starve Together",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("饥荒联机版", "DontStarveTogether"),
            searchKeywords = listOf("饥荒", "DST", "Dont Starve"),
            exeNames = listOf("dontstarve_steam_x64.exe", "dontstarve_steam.exe", "dontstarve_x64.exe"),
            steamAppIds = listOf(322330, 219740),
            exeSteamAppIds = mapOf("dontstarve_steam_x64.exe" to 322330, "dontstarve_steam.exe" to 322330, "dontstarve_x64.exe" to 219740),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "优先启动 bin64/dontstarve_steam_x64.exe；直触屏与手柄均能良好适配。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES
        ),
        PrismGamePreset(
            id = "nine_sols",
            titleCn = "九日",
            titleEn = "Nine Sols",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("NineSols", "赤烛九日"),
            searchKeywords = listOf("羿"),
            exeNames = listOf("NineSols.exe"),
            steamAppIds = listOf(1809540),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_ACTION_2D,
            recommendedControlsKey = "parry_2d_nine_sols",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "Unity 2D 弹反动作作，已自动挂载右拇指弹反键位、帧队列延迟=1、-force-gfx-direct 与 60 帧上限，默认关闭补帧保障格挡手感。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "katana_zero",
            titleCn = "武士零",
            titleEn = "Katana ZERO",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("武士 零", "KatanaZero", "武士刀零"),
            exeNames = listOf("Katana ZERO.exe"),
            steamAppIds = listOf(460950),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            locale = "zh_CN.UTF-8",
            tuningArchetype = TuningArchetype.PARRY_ACTION_2D,
            recommendedControlsKey = "parry_2d_nine_sols",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "GameMaker Studio 2 DX11 渲染，保持 60 帧可避免子弹时间与画面节奏错位。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "blasphemous",
            titleCn = "神之亵渎",
            titleEn = "Blasphemous",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("神之亵渎1"),
            searchKeywords = listOf("亵渎", "渎神", "忏悔者"),
            exeNames = listOf("Blasphemous.exe"),
            steamAppIds = listOf(774361),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_ACTION_2D,
            recommendedControlsKey = "parry_2d_nine_sols",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 像素类银河城，已附加 -force-gfx-direct 防切图闪退，720p 60 帧负载较低。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "blasphemous_2",
            titleCn = "神之亵渎 2",
            titleEn = "Blasphemous 2",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("神之亵渎2", "Blasphemous II"),
            searchKeywords = listOf("亵渎2", "渎神2"),
            exeNames = listOf("Blasphemous 2.exe"),
            steamAppIds = listOf(2114740),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_ACTION_2D,
            recommendedControlsKey = "parry_2d_nine_sols",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity DX11 引擎，沿用 -force-gfx-direct 稳态参数，建议手柄操作。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "rain_world",
            titleCn = "雨世界",
            titleEn = "Rain World",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("RainWorld"),
            searchKeywords = listOf("蛞蝓猫"),
            exeNames = listOf("RainWorld.exe"),
            steamAppIds = listOf(312520),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            extraEnvVars = "WINEDLLOVERRIDES=winhttp=native,builtin",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 引擎生态生存动作作，已附带 -force-gfx-direct 减少雨季切换卡顿。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dyson_sphere_program",
            titleCn = "戴森球计划",
            titleEn = "Dyson Sphere Program",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("戴森球", "DysonSphereProgram"),
            searchKeywords = listOf("DSP", "伊卡洛斯"),
            exeNames = listOf("DSPGAME.exe"),
            steamAppIds = listOf(1366540),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 3D 工厂建造，后期星系产线吃 CPU 与内存；建议 12GB+ 运存并在中后期调低戴森球渲染层级。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "tale_of_immortal",
            titleCn = "鬼谷八荒",
            titleEn = "Tale of Immortal",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("TaleOfImmortal"),
            searchKeywords = listOf("鬼谷", "八荒"),
            exeNames = listOf("guigubahuang.exe"),
            steamAppIds = listOf(1468810),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 国产修仙作，已启用 zh_CN 与 -force-gfx-direct；直触屏适合大地图交互，副本战斗可外接手柄。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "warm_snow",
            titleCn = "暖雪",
            titleEn = "Warm Snow",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("WarmSnow"),
            searchKeywords = listOf("狴犴"),
            exeNames = listOf("WarmSnow.exe"),
            steamAppIds = listOf(1296830),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 暗黑国风肉鸽动作作，60 帧锁帧可稳住飞剑高频特效并控制发热。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "wandering_sword",
            titleCn = "逸剑风云决",
            titleEn = "Wandering Sword",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("WanderingSword"),
            searchKeywords = listOf("逸剑", "宇文逸"),
            exeNames = listOf("JH-Win64-Shipping.exe", "JH.exe"),
            steamAppIds = listOf(1876890),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 4 HD-2D 武侠 RPG，主程序位于 Wandering_Sword/Binaries/Win64/JH-Win64-Shipping.exe，中画质稳帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "amazing_cultivation_sim",
            titleCn = "了不起的修仙模拟器",
            titleEn = "Amazing Cultivation Simulator",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("了不起的修仙"),
            searchKeywords = listOf("修仙模拟器", "ACS"),
            exeNames = listOf("AmazingCultivationSimulator.exe"),
            steamAppIds = listOf(955900),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 门派经营模拟，直触屏便于点选建筑与功法界面；大型存档建议预留充足运存。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "michangsheng",
            titleCn = "觅长生",
            titleEn = "MiChangSheng",
            category = PresetCategory.INDIE_LIGHT,
            aliases = emptyList(),
            searchKeywords = listOf("MCS", "长生修仙"),
            exeNames = listOf("觅长生.exe"),
            steamAppIds = listOf(1189490),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 回合制修仙 RPG，已开启 zh_CN 区域编码与直触屏；建议游戏上级目录使用纯英文路径。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "sands_of_salzaar",
            titleCn = "部落与弯刀",
            titleEn = "Sands of Salzaar",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("SandsOfSalzaar"),
            searchKeywords = listOf("弯刀", "大漠"),
            exeNames = listOf("DesertLegend.exe"),
            steamAppIds = listOf(1094520),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 沙盒战略动作作，主程序名为 DesertLegend.exe；团战同屏人数多时可调低特效保帧。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "touhou_mystia_izakaya",
            titleCn = "东方夜雀食堂",
            titleEn = "Touhou Mystia's Izakaya",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("夜雀食堂", "TouhouMystiaIzakaya"),
            searchKeywords = listOf("夜雀", "Mystia", "米斯蒂娅"),
            exeNames = listOf("Touhou Mystia Izakaya.exe"),
            steamAppIds = listOf(1584090),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 像素经营作，已配置 -force-gfx-direct 与 60 帧稳帧，手柄出餐操作顺手。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dave_the_diver",
            titleCn = "潜水员戴夫",
            titleEn = "DAVE THE DIVER",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("DaveTheDiver"),
            searchKeywords = listOf("戴夫", "蓝洞"),
            exeNames = listOf("DaveTheDiver.exe"),
            steamAppIds = listOf(1868140),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 潜水探索 + 寿司店经营，已附加 -force-gfx-direct 防过场与场景切换崩溃。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "enter_the_gungeon",
            titleCn = "挺进地牢",
            titleEn = "Enter the Gungeon",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("EnterTheGungeon"),
            searchKeywords = listOf("地牢枪战", "EtG", "Gungeon"),
            exeNames = listOf("EtG.exe"),
            steamAppIds = listOf(311690),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 双摇杆弹幕肉鸽，主程序为 EtG.exe；建议外接双摇杆手柄游玩。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "brotato",
            titleCn = "土豆兄弟",
            titleEn = "Brotato",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("马铃薯兄弟"),
            searchKeywords = listOf("土豆肉鸽"),
            exeNames = listOf("Brotato.exe"),
            steamAppIds = listOf(1942280),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Godot 引擎 OpenGL 3 渲染，走 WineD3D 并注入 GL 4.5 覆盖参数，整局负载很低。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "realm_of_taiwu",
            titleCn = "太吾异世劫",
            titleEn = "Realm of Taiwu",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("RealmOfTaiwu"),
            searchKeywords = listOf("太吾", "螺舟", "犁浦", "幸存者肉鸽"),
            exeNames = listOf("Realm of Taiwu.exe"),
            steamAppIds = listOf(3452720),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity IL2CPP 暗黑武侠肉鸽衍生作，已附带 -force-gfx-direct 与 60 帧稳帧；弹幕刷怪密集时建议中低特效。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "legend_of_mortal",
            titleCn = "活侠传",
            titleEn = "Legend of Mortal",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("活俠傳", "LegendOfMortal"),
            searchKeywords = listOf("赵活", "唐门", "武侠RPG"),
            exeNames = listOf("Mortal.exe"),
            steamAppIds = listOf(1859910),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 2D 武侠养成 RPG，主程序为 Mortal.exe；直触屏适合剧情选项与门派日程交互。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "matchless_kungfu",
            titleCn = "绝世好武功",
            titleEn = "The Matchless Kungfu",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("MatchlessKungfu"),
            searchKeywords = listOf("水墨武侠", "沙盒武侠", "HMS_00"),
            exeNames = listOf("HMS_00-Win64-Shipping.exe", "HMS_00.exe"),
            steamAppIds = listOf(1696440),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-dx11",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 4 开放世界沙盒武侠，已附加 -dx11 走 DXVK 2.3.1 避开 DX12 卡顿；建议 12GB+ 运存与 30 帧稳帧。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "tale_of_wuxia",
            titleCn = "侠客风云传",
            titleEn = "Tale of Wuxia",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("TaleOfWuxia"),
            searchKeywords = listOf("河洛", "武林群侠传", "东方未明"),
            exeNames = listOf("wuxia.exe"),
            steamAppIds = listOf(377530),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2010", "VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 经典武侠养成战棋，主程序为 wuxia.exe；已配置 zh_CN 与直触屏。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "icey",
            titleCn = "艾希",
            titleEn = "ICEY",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("艾希ICEY"),
            searchKeywords = listOf("旁白", "横版动作"),
            exeNames = listOf("ICEY.exe"),
            steamAppIds = listOf(553640),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 2D 横版动作作，负载较轻，已附带 -force-gfx-direct 与 60 帧稳帧。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "blazblue_entropy_effect",
            titleCn = "苍翼：混沌效应",
            titleEn = "BlazBlue Entropy Effect",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("苍翼混沌效应", "混沌效应", "BBEE"),
            searchKeywords = listOf("苍翼默示录", "动作肉鸽"),
            exeNames = listOf("BlazblueEntropyEffect.exe"),
            steamAppIds = listOf(2273430),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 横版动作肉鸽，已启用 -force-gfx-direct；连招特效密集时建议调低阴影与后处理。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "gunfire_reborn",
            titleCn = "枪火重生",
            titleEn = "Gunfire Reborn",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("GunfireReborn"),
            searchKeywords = listOf("射击肉鸽", "枪火"),
            exeNames = listOf("Gunfire Reborn.exe"),
            steamAppIds = listOf(1217060),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 3D 射击肉鸽，720p 中低画质易稳 60 帧，建议外接双摇杆手柄。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "Steam 零售版依赖在线账号与反作弊校验，离线或网络受限时启动失败率高。",
            knownFrictionNoteEn = "Steam retail builds require online account and anti-cheat verification; offline launches frequently exit immediately."
        ),
        PrismGamePreset(
            id = "realm_of_ink",
            titleCn = "墨境",
            titleEn = "Realm of Ink",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("RealmOfInk"),
            searchKeywords = listOf("犁浦", "水墨肉鸽", "丹朱"),
            exeNames = listOf("Realm of Ink.exe"),
            steamAppIds = listOf(2597080),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 水墨国风俯视角动作肉鸽，已配置 -force-gfx-direct 与 60 帧稳帧。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "noita",
            titleCn = "女巫（Noita）",
            titleEn = "Noita",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("Noita女巫"),
            searchKeywords = listOf("像素模拟", "魔杖", "法术"),
            exeNames = listOf("noita.exe"),
            steamAppIds = listOf(881100),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 3.0 物理像素模拟肉鸽，走 WineD3D 并注入 GL 4.5 覆盖参数；魔杖法术叠加时主要吃单核 CPU。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            knownFrictionNoteCn = "OpenGL 像素物理引擎首次编译着色器较慢；若 WineD3D 闪退，请确认 Turnip 驱动或尝试切 Box64。",
            knownFrictionNoteEn = "OpenGL pixel-physics shader compilation can stall first boot; verify Turnip driver or try Box64 if WineD3D exits."
        ),
        PrismGamePreset(
            id = "hotline_miami",
            titleCn = "迈阿密热线",
            titleEn = "Hotline Miami",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("火线迈阿密", "HotlineMiami"),
            searchKeywords = listOf("HM1", "俯视角射击"),
            exeNames = listOf("HotlineGL.exe", "HotlineMiami.exe"),
            steamAppIds = listOf(219150),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "优先指向更新版 HotlineGL.exe，WineD3D 渲染稳定低延迟，支持手柄双摇杆瞄准。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES
        ),
        PrismGamePreset(
            id = "inscryption",
            titleCn = "邪恶冥刻",
            titleEn = "Inscryption",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("邪恶冥刻Inscryption"),
            searchKeywords = listOf("冥刻", "卡牌肉鸽", "莱西"),
            exeNames = listOf("Inscryption.exe"),
            steamAppIds = listOf(1092790),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 暗黑卡牌解谜作，已开启直触屏与 -force-gfx-direct，点选出牌和木屋解谜操作顺手。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "tunic",
            titleCn = "TUNIC",
            titleEn = "TUNIC",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("图尼克"),
            searchKeywords = listOf("小狐狸", "类塞尔达"),
            exeNames = listOf("Tunic.exe"),
            steamAppIds = listOf(553420),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 等距视角动作冒险作，已附加 -force-gfx-direct 减少读图卡顿，建议外接手柄。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "animal_well",
            titleCn = "动物井",
            titleEn = "ANIMAL WELL",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("AnimalWell"),
            searchKeywords = listOf("像素解谜", "银河城"),
            exeNames = listOf("Animal Well.exe"),
            steamAppIds = listOf(813230),
            screenSize = "1280x720",
            dxwrapper = "dxvk+vkd3d",
            dxvkVersion = "2.3.1",
            vkd3dVersion = "2.14.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            expertTuning = ExpertTuningSpec(vkd3dLevel = "12_1", vkd3dConfigOverrides = setOf("nodxr")),
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "自研 C++ DX12 引擎（需 VKD3D 支持）；包体极小但需支持 Vulkan 1.3 的驱动以运行 DX12。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferredVkd3dChain = MODERN_VKD3D_CHAIN
        ),
        PrismGamePreset(
            id = "signalis",
            titleCn = "信号（SIGNALIS）",
            titleEn = "SIGNALIS",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("信号SIGNALIS"),
            searchKeywords = listOf("生存恐怖", "像素生化"),
            exeNames = listOf("Signalis.exe"),
            steamAppIds = listOf(1262350),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 复古生存恐怖作，已附带 -force-gfx-direct 与 60 帧稳帧，低负载流畅。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "shovel_knight",
            titleCn = "铲子骑士：无尽宝藏",
            titleEn = "Shovel Knight: Treasure Trove",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("铲子骑士", "ShovelKnight"),
            searchKeywords = listOf("无尽宝藏", "横版跳跃"),
            exeNames = listOf("ShovelKnight.exe"),
            steamAppIds = listOf(250760),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("DX9"),
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "自研 C++ DX9 引擎，DXVK 1.10.3 满帧低发热，建议使用十字键手感好的手柄。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "papers_please",
            titleCn = "请出示证件",
            titleEn = "Papers, Please",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("入境检查", "PapersPlease"),
            searchKeywords = listOf("阿什托兹卡", "边检"),
            exeNames = listOf("PapersPlease.exe"),
            steamAppIds = listOf(239030),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "新版已迁移至 Unity 引擎，直触屏可直接拖拽护照与盖章；如为早期旧版可切 WineD3D。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "outer_wilds",
            titleCn = "星际拓荒",
            titleEn = "Outer Wilds",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("OuterWilds"),
            searchKeywords = listOf("宇宙探索", "时间循环"),
            exeNames = listOf("OuterWilds.exe"),
            steamAppIds = listOf(753640),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 3D 星系物理模拟，中低画质配合 30 帧稳帧可抑制黑棘星与水星场景发热；强烈建议模拟扳机手柄。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "obra_dinn",
            titleCn = "奥伯拉丁的回归",
            titleEn = "Return of the Obra Dinn",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("奥伯拉丁", "ObraDinn"),
            searchKeywords = listOf("推理解谜", "保险调查"),
            exeNames = listOf("ObraDinn.exe"),
            steamAppIds = listOf(653530),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 1-bit 风格推理解谜作，已附加 -force-gfx-direct，保持 720p 整数比例可避免抖动摩尔纹。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "core_keeper",
            titleCn = "护核纪元",
            titleEn = "Core Keeper",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("地心护核者", "CoreKeeper"),
            searchKeywords = listOf("地底沙盒", "种田建造"),
            exeNames = listOf("CoreKeeper.exe"),
            steamAppIds = listOf(1621690),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 像素地底生存建造作，已配置 -force-gfx-direct 与 60 帧稳帧，原生支持手柄操控。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "salt_and_sanctuary",
            titleCn = "盐与避难所",
            titleEn = "Salt and Sanctuary",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("SaltAndSanctuary"),
            searchKeywords = listOf("2D黑魂", "类魂"),
            exeNames = listOf("Salt.exe"),
            steamAppIds = listOf(283640),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf(".NET Framework", "XNA"),
            tuningArchetype = TuningArchetype.PARRY_ACTION_2D,
            recommendedControlsKey = "parry_2d_nine_sols",
            recommendedRuntimePackIds = listOf("dotnet_indie_pack", "vc_dx_pack"),
            tipCn = "MonoGame / XNA 框架 2D 类魂作，首次启动若提示缺失依赖请在运行库中心补齐 .NET 与 XNA。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "ender_lilies",
            titleCn = "终焉之莉莉：骑士寂夜",
            titleEn = "ENDER LILIES: Quietus of the Knights",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("终焉之莉莉", "终焉莉莉", "EnderLilies"),
            searchKeywords = listOf("骑士寂夜", "白巫女", "银河城"),
            exeNames = listOf("EnderLiliesSteam-Win64-Shipping.exe", "EnderLilies.exe"),
            steamAppIds = listOf(1369630),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            execArgs = "-dx11",
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 4 DX11 类银河城，主程序位于 EnderLilies/Binaries/Win64/EnderLiliesSteam-Win64-Shipping.exe。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "bloodstained_rotn",
            titleCn = "血污：夜之仪式",
            titleEn = "Bloodstained: Ritual of the Night",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("赤痕夜之仪式", "血污夜之仪式", "BloodstainedRotN"),
            searchKeywords = listOf("血污", "赤痕", "五十岚孝司", "恶魔城"),
            exeNames = listOf("BloodstainedRotN-Win64-Shipping.exe", "BloodstainedRotN.exe"),
            steamAppIds = listOf(692850),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            execArgs = "-dx11",
            tuningArchetype = TuningArchetype.METROIDVANIA_PLATFORMER_2D,
            recommendedControlsKey = "metroidvania_2d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 4 DX11 动作作，中低阴影与后处理可在 720p 下稳帧；请指向 Binaries/Win64 下的主程序。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "UE4 开场 .bk2 视频与 DX12 易导致黑屏（已强制 -dx11 与 FFmpeg 软解）；请指向 Binaries/Win64 下的 Shipping 主程序。",
            knownFrictionNoteEn = "UE4 .bk2 intro and DX12 can black-screen on boot (preset enables -dx11 + FFmpeg); target the Win64-Shipping executable."
        ),

        // =========================================================================
        // 2. Galgame / 视觉小说 (GALGAME_VN) — 37 games
        // =========================================================================
        PrismGamePreset(
            id = "senren_banka",
            titleCn = "千恋＊万花",
            titleEn = "Senren * Banka",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("千恋万花", "SenrenBanka"),
            searchKeywords = listOf("柚子社", "丛雨", "Yuzusoft"),
            exeNames = listOf("SenrenBanka.exe", "千恋万花.exe"),
            steamAppIds = listOf(1144400),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "Kirikiri Z 引擎，已配好直触屏、FFmpeg 防 OP 黑屏及 30 帧省电；游戏目录勿含中文路径。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "sabbat_of_the_witch",
            titleCn = "魔女的夜宴",
            titleEn = "Sabbat of the Witch",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("Sanoba Witch", "SanobaWitch"),
            searchKeywords = listOf("魔宴", "绫地宁宁", "柚子社"),
            exeNames = listOf("SabbatOfTheWitch.exe", "SanobaWitch.exe"),
            steamAppIds = listOf(888790),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "若使用民间 32 位汉化补丁，默认已选 Box64 防 FEXCore 红字报错；正版 Steam 也可直接流畅玩。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "riddle_joker",
            titleCn = "RIDDLE JOKER",
            titleEn = "RIDDLE JOKER",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("谜语小丑", "RiddleJoker"),
            searchKeywords = listOf("三司绫濑", "柚子社"),
            exeNames = listOf("RiddleJoker.exe", "RJ.exe"),
            steamAppIds = listOf(1277930),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "Kirikiri Z 引擎，建议放在容器 C 盘纯英文目录；播片黑屏已用 FFmpeg 软解规避。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "cafe_stella",
            titleCn = "星光咖啡馆与死神之蝶",
            titleEn = "Cafe Stella and the Reaper's Butterflies",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("星光咖啡馆", "死神之蝶", "CafeStella"),
            searchKeywords = listOf("四季夏目", "柚子社"),
            exeNames = listOf("CafeStella.exe"),
            steamAppIds = listOf(1829980),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "直触屏单指推进对话、双指轻点右键调出菜单；开启 30 帧锁帧可连续阅读数小时不发烫。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "tenshi_souzou",
            titleCn = "天使☆嚣嚣 RE-BOOT!",
            titleEn = "Angelic Chaos RE-BOOT!",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("天使嚣嚣", "天使骚骚", "Tenshi Souzou"),
            searchKeywords = listOf("乃爱", "柚子社"),
            exeNames = listOf("TenshiSouzou.exe", "AngelicChaos.exe"),
            steamAppIds = listOf(2574070),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "柚子社新作，自动加载本地汉化代理 DLL；若民间汉化补丁闪退请在急救箱切 Box64。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "summer_pockets_rb",
            titleCn = "夏日口袋 REFLECTION BLUE",
            titleEn = "Summer Pockets REFLECTION BLUE",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("夏日口袋", "SPRB", "Summer Pockets"),
            searchKeywords = listOf("Key社"),
            exeNames = listOf("SiglusEngine.exe", "SummerPockets.exe", "SiglusEngine_chs.exe"),
            steamAppIds = listOf(897220),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            recommendedRuntimes = listOf("VC++ 2010/2015", "DirectShow / WMP"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "SiglusEngine 32 位汉化版极易在 FEXCore 报内存错，已预设 Box64 兼容模式 + FFmpeg 播片修复。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "clannad",
            titleCn = "CLANNAD",
            titleEn = "CLANNAD",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("团子大家族", "克兰纳德"),
            searchKeywords = listOf("Key社"),
            exeNames = listOf("CLANNAD.exe", "RealLive.exe", "SiglusEngine.exe"),
            steamAppIds = listOf(324160),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "已启用 DirectMusic/DirectShow 老游戏音频组件与 FFmpeg 软解，避免 OP 卡死及无声。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            knownFrictionNoteCn = "Key 社引擎缺中文字体与 DirectShow 解码器易黑屏无字；请先在运行库中心安装 Galgame 字体与影音组件包。",
            knownFrictionNoteEn = "Missing CJK fonts or DirectShow codecs cause blank screen/text; install the Galgame font and media runtime packs first."
        ),
        PrismGamePreset(
            id = "steins_gate",
            titleCn = "命运石之门",
            titleEn = "STEINS;GATE",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("石头门", "SteinsGate", "命运石之门0"),
            searchKeywords = listOf("SG"),
            exeNames = listOf("Launcher.exe", "Game.exe", "SteinsGate.exe"),
            steamAppIds = listOf(412830, 825630),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9", "VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "Steam 版使用 DX9 渲染，DXVK 1.10.3 + FFmpeg 可完美播放全部 OP/ED 动画。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "white_album_2",
            titleCn = "白色相簿 2",
            titleEn = "WHITE ALBUM 2",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("白色相簿2", "WA2", "White Album 2"),
            searchKeywords = listOf("白学", "白2", "White Album"),
            exeNames = listOf("WA2_chs.exe", "WA2.exe", "WA2_cn.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "经典 32 位汉化作，已默认切 Box64 避开 FEXCore 汉化补丁崩溃，并保留完整目录代理 DLL 支持。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "atri_my_dear_moments",
            titleCn = "ATRI -My Dear Moments-",
            titleEn = "ATRI -My Dear Moments-",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("亚托莉", "ATRI"),
            searchKeywords = listOf("萝卜子"),
            exeNames = listOf("ATRI.exe"),
            steamAppIds = listOf(1230140),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "Kirikiri 引擎轻量化名作，WineD3D + 30 帧直触屏零卡顿且续航极佳。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "aokana",
            titleCn = "苍之彼方的四重奏",
            titleEn = "Aokana - Four Rhythms Across the Blue",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("苍之彼方的四重奏", "AokanaFourRhythms"),
            searchKeywords = listOf("苍彼", "苍之彼方", "四重奏"),
            exeNames = listOf("Aokana.exe", "BGI.exe"),
            steamAppIds = listOf(1044620),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "BGI / Ethornell 引擎，若遇到日文原版乱码请在详情中一键切换 ja_JP.UTF-8。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "sakura_no_uta",
            titleCn = "樱之诗 / 樱之刻",
            titleEn = "Sakura no Uta / Sakura no Toki",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("樱之诗", "樱之刻", "SakuraNoUta", "SakuraNoToki"),
            searchKeywords = listOf("枕社"),
            exeNames = listOf("SakuraNoUta.exe", "SakuraNoToki.exe", "BGI.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "32 位 BGI 汉化补丁推荐 Box64 兼容档 + 放容器 C 盘纯英文路径，避免小文件读取卡顿。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "grisaia_fruit",
            titleCn = "灰色的果实",
            titleEn = "The Fruit of Grisaia",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("灰色的迷宫", "灰色的乐园"),
            searchKeywords = listOf("灰色三部曲", "Grisaia", "CatSystem2"),
            exeNames = listOf("Grisaia.exe", "cs2.exe"),
            steamAppIds = listOf(345610, 345620, 345630),
            screenSize = "1280x720",
            displayServer = "java",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "CatSystem2 引擎已专门预设 X11 显示服务，彻底规避 X++ 下鼠标悬停按钮卡顿问题。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "nekopara_vol1",
            titleCn = "巧克力与香子兰 Vol.1~4",
            titleEn = "NEKOPARA Vol. 1-4",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("猫娘乐园", "NEKOPARA"),
            searchKeywords = listOf("草猫"),
            exeNames = listOf("nekopara_vol1.exe", "nekopara_vol2.exe", "nekopara_vol3.exe", "nekopara_vol4.exe"),
            steamAppIds = listOf(333600, 420110, 602520, 1406990),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "E-mote 动态立绘推荐保持 60 帧上限，WineD3D 下画面柔和流畅。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "fate_stay_night",
            titleCn = "Fate/stay night REMASTERED",
            titleEn = "Fate/stay night REMASTERED",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("命运长夜", "Fate/stay night", "FateStayNight"),
            searchKeywords = listOf("FSN", "Fate", "型月"),
            exeNames = listOf("Fate.exe", "FSN.exe", "FateStayNight.exe"),
            steamAppIds = listOf(2396980),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            execArgs = "-force-gfx-direct",
            isUnity = true,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "高清重制版采用 Unity 引擎，已添加 -force-gfx-direct 与 FFmpeg 软解保障 OP 流畅播放。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "Unity 重制版 OP 走 Media Foundation 易黑屏（实测多报无画面）；已启用 -force-gfx-direct 与 FFmpeg 软解，请安装影音包。",
            knownFrictionNoteEn = "Media Foundation OP videos frequently black-screen; preset enables -force-gfx-direct and FFmpeg soft decode (install media pack)."
        ),
        PrismGamePreset(
            id = "saya_no_uta",
            titleCn = "沙耶之歌",
            titleEn = "The Song of Saya",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("Saya no Uta", "SayaNoUta"),
            searchKeywords = listOf("沙耶", "Nitroplus"),
            exeNames = listOf("Saya.exe", "SayaNoUta.exe"),
            steamAppIds = listOf(702050),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "老牌 Nitroplus 作品，使用 Box64 + WineD3D + CNC-DDraw 兼容度最高。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "doki_doki_lc",
            titleCn = "心跳文学部",
            titleEn = "Doki Doki Literature Club!",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("DDLC", "心跳文学部Plus"),
            searchKeywords = listOf("莫妮卡"),
            exeNames = listOf("DDLC.exe"),
            steamAppIds = listOf(698780, 1388880),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack"),
            tipCn = "Ren'Py 引擎，直触屏操作完美适配；Plus 版若黑屏可切换 DXVK 2.3.1。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "rpg_maker_mv_mz",
            titleCn = "RPG Maker MV / MZ 通用预设",
            titleEn = "RPG Maker MV / MZ / VX Ace",
            category = PresetCategory.GALGAME_VN,
            aliases = emptyList(),
            searchKeywords = listOf("RPGMaker", "RM", "龙头", "太阳", "马头", "同人RPG"),
            exeNames = listOf("RPG_RT.exe", "Game.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            expertTuning = ExpertTuningSpec(midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "小文件极多的同人 RPG 强烈建议放进容器 C 盘纯英文目录，避免 D 盘 FUSE 读取慢如幻灯片。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "fata_morgana",
            titleCn = "海市蜃楼之馆",
            titleEn = "The House in Fata Morgana",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("Fata Morgana", "FataMorgana", "蜃楼馆", "Fata馆"),
            searchKeywords = listOf("海馆"),
            exeNames = listOf("fata.exe"),
            steamAppIds = listOf(303310),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "KiriKiri 2 引擎 32 位程序（fata.exe），Box64 + WineD3D + CNC-DDraw 组合可避免翻页花屏与视频黑屏。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "higurashi_hou",
            titleCn = "寒蝉鸣泣之时：鬼隐篇",
            titleEn = "Higurashi When They Cry Hou - Ch.1 Onikakushi",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("寒蝉鸣泣之时鬼隐篇", "鬼隐篇"),
            searchKeywords = listOf("寒蝉", "寒蝉鸣泣之时", "Higurashi", "07th-Mod"),
            exeNames = listOf("HigurashiEp01.exe"),
            steamAppIds = listOf(310360),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            execArgs = "-force-gfx-direct",
            isUnity = true,
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "Steam 重制版基于 Unity 引擎，已配置 -force-gfx-direct 与 FFmpeg 软解；支持 07th-Mod 语音补丁。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "umineko_when_they_cry",
            titleCn = "海猫鸣泣之时",
            titleEn = "Umineko When They Cry",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("海猫出题篇", "海猫解题篇", "Umineko"),
            searchKeywords = listOf("海猫"),
            exeNames = listOf("Umineko1to4.exe", "Umineko5to8.exe"),
            steamAppIds = listOf(406550, 639490),
            exeSteamAppIds = mapOf("Umineko1to4.exe" to 406550, "Umineko5to8.exe" to 639490),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "PONscripter（SDL/OpenGL）引擎，涵盖出题篇与解题篇；Box64 + WineD3D 兼顾语音补丁与低功耗。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "ace_attorney_trilogy",
            titleCn = "逆转裁判 123：成步堂精选集",
            titleEn = "Phoenix Wright: Ace Attorney Trilogy",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("逆转裁判123", "PWAAT"),
            searchKeywords = listOf("逆转裁判", "成步堂", "Ace Attorney"),
            exeNames = listOf("PWAAT.exe"),
            steamAppIds = listOf(787480),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "Unity DX11 移植版，已启用直触屏、-force-gfx-direct 与 FFmpeg 软解，可直接点选证物与法庭选项。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "danganronpa_thh",
            titleCn = "弹丸论破：希望的学园和绝望的高中生",
            titleEn = "Danganronpa: Trigger Happy Havoc",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("弹丸论破1", "DR1"),
            searchKeywords = listOf("弹丸论破", "枪弹辩驳", "Danganronpa"),
            exeNames = listOf("DR1_us.exe"),
            steamAppIds = listOf(413410),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "主程序为 DR1_us.exe，启动配置请选择 DirectX 9 渲染以配合 DXVK 1.10.3；已启用 FFmpeg 防过场黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "va11_hall_a",
            titleCn = "VA-11 Hall-A：赛博朋克酒保行动",
            titleEn = "VA-11 Hall-A: Cyberpunk Bartender Action",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("赛博朋克酒保行动", "酒保行动", "VA11", "VA-11"),
            exeNames = listOf("VA-11 Hall A.exe"),
            steamAppIds = listOf(447530),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack"),
            tipCn = "32 位 GameMaker Studio 引擎，走 Box64 + WineD3D 兼顾调酒直触点击与汉化补丁稳定性。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "hungry_lamb",
            titleCn = "饿殍：明末千里行",
            titleEn = "The Hungry Lamb: Traveling in the Late Ming Dynasty",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("明末千里行", "The Hungry Lamb"),
            searchKeywords = listOf("饿殍", "良与穗"),
            exeNames = listOf("The Hungry Lamb.exe"),
            steamAppIds = listOf(2593370),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "Unity IL2CPP 国产视觉小说，已配置直触屏、-force-gfx-direct 与 FFmpeg 软解防演职员视频卡顿。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "volcano_princess",
            titleCn = "火山的女儿",
            titleEn = "Volcano Princess",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("火山女儿", "VolcanoPrincess"),
            searchKeywords = listOf("养女儿"),
            exeNames = listOf("VolcanoPrincess.exe"),
            steamAppIds = listOf(1669980),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 多结局养成视觉小说，直触屏可单指完成行程排班与回合战斗操作。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "danganronpa_2",
            titleCn = "超级弹丸论破 2：再见绝望学园",
            titleEn = "Danganronpa 2: Goodbye Despair",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("超级弹丸论破2", "弹丸论破2", "Danganronpa2", "DR2"),
            searchKeywords = listOf("弹丸论破", "枪弹辩驳", "再见绝望学园", "狛枝凪斗"),
            exeNames = listOf("DR2_us.exe"),
            steamAppIds = listOf(413420),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            extraEnvVars = "WINEDLLOVERRIDES=d3dx9_43=native,builtin;d3dcompiler_43=native,builtin",
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "主程序为 DR2_us.exe，启动配置请选择 DirectX 9 渲染以配合 DXVK 1.10.3；已启用 FFmpeg 防过场黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "danganronpa_v3",
            titleCn = "新弹丸论破 V3：大家的自相残杀新学期",
            titleEn = "Danganronpa V3: Killing Harmony",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("新枪弹辩驳V3", "弹丸论破V3", "DanganronpaV3", "DRV3"),
            searchKeywords = listOf("弹丸论破", "枪弹辩驳", "Killing Harmony"),
            exeNames = listOf("Dangan3Win.exe", "V3Launcher.exe"),
            steamAppIds = listOf(567640),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "64 位 DX11 引擎，请优先直接启动 Dangan3Win.exe 跳过配置启动器；已开启 FFmpeg 软解。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "zero_escape_nonary",
            titleCn = "极限脱出：九人游戏",
            titleEn = "Zero Escape: The Nonary Games",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("极限脱出999", "善人死亡", "NonaryGames"),
            searchKeywords = listOf("极限脱出", "打越钢太郎", "999", "VLR"),
            exeNames = listOf("ze1.exe", "ze2.exe"),
            steamAppIds = listOf(477740),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "包含 999（ze1.exe）与善人死亡（ze2.exe），DX9 渲染搭配 DXVK 1.10.3 与直触屏解谜顺手。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN,
            knownFrictionNoteCn = "Spike Chunsoft 移植版开场 WMV/MP4 易卡死，请直启 ze1.exe / ze2.exe 并安装影音与 DX9 运行库包。",
            knownFrictionNoteEn = "Intro WMV/MP4 videos can hang on launch; run ze1.exe/ze2.exe directly and install DX9 + video runtime packs."
        ),
        PrismGamePreset(
            id = "ai_somnium_files",
            titleCn = "AI：梦境档案",
            titleEn = "AI: The Somnium Files",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("梦境档案", "AISomniumFiles"),
            searchKeywords = listOf("打越钢太郎", "伊达键", "瞳绊"),
            exeNames = listOf("AI_TheSomniumFiles.exe"),
            steamAppIds = listOf(948740),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "Unity DX11 推理解谜作，请直接指向 AI_TheSomniumFiles.exe 跳过 Launcher.exe；已配置 -force-gfx-direct。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "muv_luv_alternative",
            titleCn = "Muv-Luv Alternative",
            titleEn = "Muv-Luv Alternative",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("MuvLuvAlternative"),
            searchKeywords = listOf("Muv-Luv", "MLA", "age社", "战术机"),
            exeNames = listOf("Muv-Luv_Alternative16.exe"),
            steamAppIds = listOf(802890),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            ffmpegSoftVideo = true,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack", "bgm_video_pack"),
            tipCn = "rUGP / AGES 引擎，使用 Box64 + WineD3D + FFmpeg 软解保障演出与视频播片稳定。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "utawarerumono_mod",
            titleCn = "传颂之物：虚伪的假面",
            titleEn = "Utawarerumono: Mask of Deception",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("虚伪的假面", "UtawarerumonoMOD"),
            searchKeywords = listOf("传颂之物", "久远", "哈克", "AQUAPLUS"),
            exeNames = listOf("Utawarerumono Mask of Deception.exe"),
            steamAppIds = listOf(1149550),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "Unity DX11 移植版，结合 AVG 剧情与 3D 战棋；已配置 -force-gfx-direct 与 FFmpeg 防 OP 黑屏。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "witch_on_holy_night",
            titleCn = "魔法使之夜",
            titleEn = "WITCH ON THE HOLY NIGHT",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("Mahoyo", "MahoutsukaiNoYoru"),
            searchKeywords = listOf("魔夜", "型月", "苍崎青子", "TYPE-MOON"),
            exeNames = listOf("WoH.exe"),
            steamAppIds = listOf(2052410),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "TYPE-MOON 自研高清视觉小说引擎（WoH.exe）；如个别驱动下 DXVK 异常可在设置中切回 WineD3D。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "great_ace_attorney",
            titleCn = "大逆转裁判：编年史",
            titleEn = "The Great Ace Attorney Chronicles",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("大逆转裁判", "大逆转裁判12", "TGAAC"),
            searchKeywords = listOf("逆转裁判", "成步堂龙之介", "福尔摩斯"),
            exeNames = listOf("TGAAC.exe"),
            steamAppIds = listOf(1158850),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "MT Framework DX11 引擎（TGAAC.exe），已启用直触屏与 FFmpeg 软解。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "raging_loop",
            titleCn = "人狼村之谜",
            titleEn = "Raging Loop",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("人狼村", "RagingLoop"),
            searchKeywords = listOf("狼人杀", "轮回推理", "Kemco"),
            exeNames = listOf("ragingloop.exe"),
            steamAppIds = listOf(648100),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "文字推理视觉小说，主程序为 ragingloop.exe；直触屏可直接翻阅事件流程图与分支。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "needy_streamer_overload",
            titleCn = "主播女孩重度依赖",
            titleEn = "NEEDY STREAMER OVERLOAD",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("NEEDY GIRL OVERDOSE", "超天酱"),
            searchKeywords = listOf("糖糖", "主播女孩", "Windose"),
            exeNames = listOf("Windose.exe"),
            steamAppIds = listOf(1451940),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 仿桌面养成作（Windose.exe），直触屏点选桌面图标顺手，已附带 -force-gfx-direct 防开机黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "slay_the_princess",
            titleCn = "杀死公主",
            titleEn = "Slay the Princess — The Pristine Cut",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("SlayThePrincess"),
            searchKeywords = listOf("公主", "剪辑版", "RenPy"),
            exeNames = listOf("SlaythePrincess.exe"),
            steamAppIds = listOf(1989270),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            tuningArchetype = TuningArchetype.VISUAL_NOVEL_GALGAME,
            recommendedRuntimePackIds = listOf("galgame_vn_pack"),
            tipCn = "Ren'Py 视觉小说引擎，WineD3D 下画面与配音稳定流畅，直触屏即可单指阅读推进。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),

        // =========================================================================
        // 3. 复古策略 / 老游戏 (RETRO_STRATEGY) — 41 games
        // =========================================================================
        PrismGamePreset(
            id = "san11_pk",
            titleCn = "三国志 11 威力加强版",
            titleEn = "Romance of the Three Kingdoms XI PK",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("三国志11", "San11", "San11PK"),
            searchKeywords = listOf("三11", "血色衣冠", "SIRE"),
            exeNames = listOf("San11PK.exe", "San11.exe", "San11PKtc.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            recommendedRuntimes = listOf("DirectShow / WMP", "DX9"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "已预设直触屏、DirectMusic BGM 音频与 CNC-DDraw；若无背景音乐请在运行库中心补齐老游音频包。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "san10_pk",
            titleCn = "三国志 10 威力加强版",
            titleEn = "Romance of the Three Kingdoms X PK",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("三国志10", "San10", "San10PK"),
            searchKeywords = listOf("三10"),
            exeNames = listOf("San10PK.exe", "San10.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            recommendedRuntimes = listOf("DirectShow / WMP"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "经典 2D 武将扮演，已启用 CNC-DDraw 与 DirectMusic 解决切屏花屏和无音乐问题。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "heroes3_hota",
            titleCn = "英雄无敌 3（高清版 / 深渊号角）",
            titleEn = "Heroes of Might and Magic III",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("英雄无敌3", "HOMM3"),
            searchKeywords = listOf("H3", "HotA", "死亡阴影"),
            exeNames = listOf("Heroes3.exe", "h3hota.exe", "HD_Launcher.exe", "Heroes3 HD.exe"),
            steamAppIds = listOf(297000),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(wined3dOffscreenMode = "backbuffer", largeAddressAware = true, midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "直触屏点哪走哪、长按查看生物属性（右键）；HD Mod 建议渲染器选 OpenGL 或 GDI。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            knownFrictionNoteCn = "Steam HD 或 HotA 启动器在 Wine 下易崩溃，请直启 h3hota.exe / Heroes3.exe；已切换 WineD3D backbuffer 与 4 核亲和。",
            knownFrictionNoteEn = "HD launchers often crash under Wine; launch h3hota.exe or Heroes3.exe directly (preset sets WineD3D backbuffer + 4-core affinity)."
        ),
        PrismGamePreset(
            id = "red_alert_2",
            titleCn = "红色警戒 2 / 尤里的复仇",
            titleEn = "Command & Conquer: Red Alert 2",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("红警2", "红色警戒2", "尤里的复仇", "RA2"),
            searchKeywords = listOf("红警", "尤里", "心灵终结", "Mental Omega"),
            exeNames = listOf("ra2.exe", "ra2md.exe", "gamemd.exe", "yuri.exe", "Syringe.exe"),
            steamAppIds = listOf(2229850),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "已绑定 CNC-DDraw 彻底修复菜单黑屏和切图卡顿；若 Mod 自带 ddraw.dll 可按需开启 GPU 代理覆写。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            knownFrictionNoteCn = "请绕过 EA/Steam 启动器直启 ra2.exe 或 ra2md.exe；老 DDraw 游戏若 Mod 自带 ddraw.dll，需开启 GPU 代理覆写或使用 cnc-ddraw。",
            knownFrictionNoteEn = "Bypass EA/Steam launchers and run ra2.exe/ra2md.exe directly; if mods bundle ddraw.dll, enable GPU proxy override or cnc-ddraw."
        ),
        PrismGamePreset(
            id = "warcraft_3",
            titleCn = "魔兽争霸 3：冰封王座",
            titleEn = "Warcraft III: The Frozen Throne",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("魔兽3", "魔兽争霸3", "War3", "冰封王座"),
            searchKeywords = listOf("DotA", "RPG地图"),
            exeNames = listOf("War3.exe", "Frozen Throne.exe", "Warcraft III.exe"),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "1.24e/1.27a 经典版使用 DXVK 1.10.3 帧率最稳；如遇字体方块请确认容器已内置中文字体。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "starcraft_bw",
            titleCn = "星际争霸：母巢之战",
            titleEn = "StarCraft: Brood War",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("星际1", "SC1", "母巢之战"),
            searchKeywords = listOf("星际争霸", "StarCraft"),
            exeNames = listOf("StarCraft.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.INTERMEDIATE,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "1.16.1 经典版通过 CNC-DDraw 完美修复调色板花屏，直触屏即可快速点选建造。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "aoe2_hd",
            titleCn = "帝国时代 2（经典 / HD 版）",
            titleEn = "Age of Empires II",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("帝国时代2HD", "帝国2HD", "AoE2HD"),
            searchKeywords = listOf("帝国2", "帝国时代2", "AoE2", "征服者"),
            exeNames = listOf("AoK HD.exe", "empires2.exe", "age2_x1.exe"),
            steamAppIds = listOf(221380),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "经典版与 HD 版在 WineD3D + CNC-DDraw 下稳定流畅；决定版（DE）建议改用 3D DXVK 2.3.1。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            knownFrictionNoteCn = "Steam 启动器 Launcher.exe 在 Wine 下常无法拉起游戏，请直启 AoK HD.exe 并保持 cnc-ddraw。",
            knownFrictionNoteEn = "Steam Launcher.exe often fails under Wine; point shortcut directly to AoK HD.exe with cnc-ddraw enabled."
        ),
        PrismGamePreset(
            id = "diablo_2_lod",
            titleCn = "暗黑破坏神 2：毁灭之王",
            titleEn = "Diablo II: Lord of Destruction",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("暗黑2", "暗黑破坏神2", "Diablo2"),
            searchKeywords = listOf("D2", "大箱子", "PlugY"),
            exeNames = listOf("Diablo II.exe", "D2SE.exe", "PlugY.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.INTERMEDIATE,
            execArgs = "-w",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "已预设 CNC-DDraw 与窗口化兼容参数，可搭配 PlugY 大箱子补丁流畅刷图。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "civ5",
            titleCn = "文明 5",
            titleEn = "Sid Meier's Civilization V",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("文明5", "Civ5", "野蛮5"),
            exeNames = listOf("CivilizationV_DX11.exe", "CivilizationV.exe"),
            steamAppIds = listOf(8930),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2010", "DX9"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "策略回合制 30 帧非常省电，直触屏可模拟平板触控版文明 5 的操作手感。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN,
            knownFrictionNoteCn = "请跳过 2K 启动器直启 CivilizationV_DX11.exe；若开场动画卡死请在安装目录删除或跳过开场视频。",
            knownFrictionNoteEn = "Bypass the 2K Launcher by targeting CivilizationV_DX11.exe directly; skip intro movies if startup stalls."
        ),
        PrismGamePreset(
            id = "civ6",
            titleCn = "文明 6",
            titleEn = "Sid Meier's Civilization VI",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("文明6", "Civ6", "野蛮6"),
            exeNames = listOf("CivilizationVI.exe", "CivilizationVI_DX12.exe"),
            steamAppIds = listOf(289070),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "推荐直接启动 Base/Binaries/Win64Steam/CivilizationVI.exe（DX11）跳过 2K 启动器。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "pvz_goty",
            titleCn = "植物大战僵尸（年度版 / 杂交版）",
            titleEn = "Plants vs. Zombies",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("植物大战僵尸", "PlantsVsZombies"),
            searchKeywords = listOf("PVZ", "杂交版", "融合版"),
            exeNames = listOf("PlantsVsZombies.exe", "pvzHE.exe"),
            steamAppIds = listOf(3590),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "年度版与杂交版均适配直触屏收阳光/种植物；若游戏内开启 3D 加速花屏请关闭 3D 加速选项。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            knownFrictionNoteCn = "32 位老 DDraw 游戏开启游戏内“3D 加速”易花屏或闪退；请在选项中关闭 3D 加速并关闭 Steam 覆盖层。",
            knownFrictionNoteEn = "32-bit legacy DDraw crashes or glitches with in-game 3D Acceleration enabled; disable 3D Acceleration and Steam Overlay."
        ),
        PrismGamePreset(
            id = "taiko5_dx",
            titleCn = "太阁立志传 5",
            titleEn = "Taikou Risshiden V",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("太阁5", "Taiko5"),
            searchKeywords = listOf("太阁立志传"),
            exeNames = listOf("Taiko5.exe", "TRV.exe"),
            steamAppIds = listOf(1905310),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "已预设直触屏与老游戏音频组件，原版与 DX 版均可顺畅游玩。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "pal_sword",
            titleCn = "仙剑奇侠传（98 / 3 / 4）",
            titleEn = "Chinese Paladin (Sword and Fairy)",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("仙剑98", "仙剑3", "仙剑4", "PAL4"),
            searchKeywords = listOf("仙剑", "仙剑奇侠传"),
            exeNames = listOf("Pal.exe", "Pal3.exe", "PAL4.exe", "Pal3A.exe"),
            steamAppIds = listOf(1546570, 1546580),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, midiSoundFont = "wt_210k_G.sf2"),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "bgm_video_pack"),
            tipCn = "已开启 GBK 中文编码与 Box64 兼容档，防止剧情字幕乱码与老式视频播片黑屏。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "touhou_shmup",
            titleCn = "东方 Project 正作弹幕",
            titleEn = "Touhou Project",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("东方红魔乡", "东方妖妖梦", "东方永夜抄", "东方风神录", "东方虹龙洞"),
            searchKeywords = listOf("东方", "车万", "红魔乡", "妖妖梦", "永夜抄", "风神录", "Touhou"),
            exeNames = listOf("th06.exe", "th07.exe", "th08.exe", "th10.exe", "th11.exe", "th15.exe", "th18.exe"),
            steamAppIds = listOf(745880, 1079160, 1566410),
            exeSteamAppIds = mapOf("th18.exe" to 1566410),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "Box64",
            box64Preset = Box64Preset.INTERMEDIATE,
            locale = "ja_JP.UTF-8",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "弹幕速度强依赖 60 帧，已锁定 60 FPS；日文原版默认 ja_JP，如打汉化补丁可切 zh_CN。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "mount_blade_warband",
            titleCn = "骑马与砍杀：战团",
            titleEn = "Mount & Blade: Warband",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("骑砍战团", "MountBladeWarband"),
            searchKeywords = listOf("骑砍", "战团", "潘德", "Warband"),
            exeNames = listOf("mb_warband.exe"),
            steamAppIds = listOf(48700),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "启动配置里建议选 DirectX 9 渲染，关闭阴影与草地密度即可畅玩百人大战场。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "simcity_4",
            titleCn = "模拟城市 4",
            titleEn = "SimCity 4 Deluxe",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("模拟城市4", "SC4"),
            searchKeywords = listOf("模拟城市", "SimCity"),
            exeNames = listOf("SimCity 4.exe"),
            steamAppIds = listOf(24780),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            execArgs = "-CPUCount:1 -intro:off",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("retro_2d_pack", "vc_dx_pack"),
            tipCn = "已附加 -CPUCount:1 -intro:off 解决经典多核崩溃与开场动画卡死问题。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES
        ),
        PrismGamePreset(
            id = "scroll_of_taiwu",
            titleCn = "太吾绘卷",
            titleEn = "The Scroll of Taiwu",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("太吾绘卷天幕心帷", "天幕心帷", "ScrollOfTaiwu"),
            searchKeywords = listOf("太吾", "Taiwu"),
            exeNames = listOf("The Scroll Of Taiwu.exe"),
            steamAppIds = listOf(838350),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022", ".NET Desktop"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            expertTuning = ExpertTuningSpec(fexEnvOverrides = mapOf("FEX_MONOHACKS" to "1")),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 沙盒策略武侠作，正式版启动时需配套拉起后台 GameData 进程；建议 12GB+ 运存并保持纯英文路径。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "heros_adventure",
            titleCn = "大侠立志传：碧血丹心",
            titleEn = "Hero's Adventure: Road to Passion",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("大侠立志传", "HerosAdventure"),
            searchKeywords = listOf("碧血丹心", "Wulin"),
            exeNames = listOf("Wulin.exe"),
            steamAppIds = listOf(1948980),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 像素开放世界武侠战棋，主程序为 Wulin.exe；直触屏可直接点格子移动与释放招式。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "ho_tu_lo_shu",
            titleCn = "河洛群侠传",
            titleEn = "Ho Tu Lo Shu: The Books of Dragon",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("HoTuLoShu"),
            searchKeywords = listOf("河洛"),
            exeNames = listOf("J2.exe"),
            steamAppIds = listOf(952860),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 3D 无缝开放世界战棋，主程序为 J2.exe；游戏内建议关闭抗锯齿与体积阴影，锁 30 帧稳态游玩。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "aoe2_de",
            titleCn = "帝国时代 2：决定版",
            titleEn = "Age of Empires II: Definitive Edition",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("帝国2决定版", "帝国时代2决定版", "AoE2DE"),
            searchKeywords = listOf("帝国2", "AoE2"),
            exeNames = listOf("AoE2DE_s.exe"),
            steamAppIds = listOf(813780),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "64 位 DX11 重制引擎，内存开销较大；建议 12GB+ 运存并关闭增强材质包，直触屏可直接框选操作。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "决定版体量较大且吃内存，建议 12GB+ 运存并先安装 VC++ 2015-2022 运行库包。",
            knownFrictionNoteEn = "Definitive Edition has heavy RAM usage; 12GB+ RAM and VC++ 2015-2022 runtime pack are recommended."
        ),
        PrismGamePreset(
            id = "darkest_dungeon",
            titleCn = "暗黑地牢",
            titleEn = "Darkest Dungeon",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("DarkestDungeon", "DD1"),
            searchKeywords = listOf("地牢压力"),
            exeNames = listOf("Darkest.exe"),
            steamAppIds = listOf(262060),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 3.2 回合制地牢策略，主程序位于 _windows/Darkest.exe；WineD3D + GL 4.5 覆盖参数稳定且省电。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES
        ),
        PrismGamePreset(
            id = "oxygen_not_included",
            titleCn = "缺氧",
            titleEn = "Oxygen Not Included",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("科雷缺氧", "OxygenNotIncluded"),
            searchKeywords = listOf("ONI"),
            exeNames = listOf("OxygenNotIncluded.exe"),
            steamAppIds = listOf(457140),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            expertTuning = ExpertTuningSpec(fexEnvOverrides = mapOf("FEX_MONOHACKS" to "1")),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity 殖民地模拟，直触屏便于划选挖掘与管线铺设；中后期小人过多时吃 CPU 单核。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "Unity Mono 复杂模拟后期极吃 CPU 与内存；已启用 -force-gfx-direct 与 FEX_MONOHACKS 防卡死。",
            knownFrictionNoteEn = "Unity Mono simulation heavily stresses CPU/RAM late-game; preset enables -force-gfx-direct and FEX_MONOHACKS."
        ),
        PrismGamePreset(
            id = "divinity_os2",
            titleCn = "神界：原罪 2 终极版",
            titleEn = "Divinity: Original Sin 2 - Definitive Edition",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("神界原罪2", "原罪2", "DOS2", "Divinity 2"),
            exeNames = listOf("EoCApp.exe"),
            steamAppIds = listOf(435150),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "请直接指向 DefEd/bin/EoCApp.exe 跳过 Larian 启动器；支持直触屏与原生手柄界面切换。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "frostpunk",
            titleCn = "冰汽时代",
            titleEn = "Frostpunk",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("寒霜朋克", "大雪朋克"),
            exeNames = listOf("Frostpunk.exe"),
            steamAppIds = listOf(323190),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Liquid Engine DX11 城市生存策略，暴风雪粒子较吃 GPU；建议中低阴影配合 30 帧稳帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "ftl_faster_than_light",
            titleCn = "FTL：超越光速",
            titleEn = "FTL: Faster Than Light",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("超越光速", "FTL"),
            exeNames = listOf("FTLGame.exe"),
            steamAppIds = listOf(212680),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 2.0 轻量太空肉鸽，WineD3D 下兼容稳定，直触屏可直接点控舰员与武器充能。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "into_the_breach",
            titleCn = "陷阵之志",
            titleEn = "Into the Breach",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("IntoTheBreach"),
            searchKeywords = listOf("机甲战棋", "ITB"),
            exeNames = listOf("Breach.exe"),
            steamAppIds = listOf(590380),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            locale = "zh_CN.UTF-8",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 轻量回合制机甲战棋，主程序为 Breach.exe；直触屏点格落子流畅且极低功耗。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.ALL_CORES
        ),
        PrismGamePreset(
            id = "baldurs_gate_2_ee",
            titleCn = "博德之门 2：增强版",
            titleEn = "Baldur's Gate II: Enhanced Edition",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("博德之门2", "BG2EE", "BG2"),
            exeNames = listOf("Baldur.exe"),
            steamAppIds = listOf(257350),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Infinity Engine OpenGL 2.0 经典 CRPG，直触屏适配暂停布阵与法术点选。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES
        ),
        PrismGamePreset(
            id = "trails_in_the_sky_fc",
            titleCn = "英雄传说：空之轨迹 FC",
            titleEn = "The Legend of Heroes: Trails in the Sky",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("空之轨迹FC", "空轨FC", "TrailsInTheSkyFC"),
            searchKeywords = listOf("空之轨迹", "空轨", "Trails in the Sky"),
            exeNames = listOf("ed6_win_DX9.exe", "ed6_win.exe"),
            steamAppIds = listOf(251150),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "优先指向 ed6_win_DX9.exe（DX9 版）以配合 DXVK 1.10.3；已启用 FFmpeg 软解避免过场动画黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "project_zomboid",
            titleCn = "僵尸毁灭工程",
            titleEn = "Project Zomboid",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("ProjectZomboid"),
            searchKeywords = listOf("僵毁", "丧尸生存", "PZ"),
            exeNames = listOf("ProjectZomboid64.exe", "ProjectZomboid32.exe"),
            steamAppIds = listOf(108600),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Java LWJGL OpenGL 引擎，优先指向 ProjectZomboid64.exe；建议 12GB+ 运存并适度控制尸潮倍率。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "内置 Java/LWJGL OpenGL 在移动端 Wine 下启动失败率高（实测约 91% 遇错）；请直启 ProjectZomboid64.exe，12GB+ 运存并调低尸潮与贴图。",
            knownFrictionNoteEn = "Bundled Java/LWJGL OpenGL has a high startup failure rate on Android Wine; launch ProjectZomboid64.exe directly with 12GB+ RAM and reduced textures."
        ),
        PrismGamePreset(
            id = "kenshi",
            titleCn = "剑士（Kenshi）",
            titleEn = "Kenshi",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("Kenshi剑士"),
            searchKeywords = listOf("废土沙盒", "小队经营"),
            exeNames = listOf("kenshi_x64.exe"),
            steamAppIds = listOf(233860),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "OGRE DX11 开放世界策略 RPG，流式加载吃存储与内存；建议关闭阴影并调低视距稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "首次启动须先安装 VC++ 与 DirectX 运行库并直启 kenshi_x64.exe；大世界流式加载吃内存，建议 12GB+ 运存并关闭阴影。",
            knownFrictionNoteEn = "Install VC++ and DirectX runtimes first and launch kenshi_x64.exe directly; heavy streaming requires 12GB+ RAM with shadows off."
        ),
        PrismGamePreset(
            id = "xcom_2",
            titleCn = "幽浮 2",
            titleEn = "XCOM 2",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("XCOM2"),
            searchKeywords = listOf("天选者之战", "战棋", "贴脸空枪"),
            exeNames = listOf("XCom2.exe"),
            steamAppIds = listOf(268500),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 3.5 DX11 回合战棋，请直接指向 Binaries/Win64/XCom2.exe 跳过 2K 启动器；关闭 MSAA 稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "trails_in_the_sky_sc",
            titleCn = "英雄传说：空之轨迹 SC",
            titleEn = "The Legend of Heroes: Trails in the Sky SC",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("空之轨迹SC", "空轨SC", "TrailsInTheSkySC"),
            searchKeywords = listOf("空之轨迹", "空轨", "Falcom"),
            exeNames = listOf("ed6_win2_DX9.exe", "ed6_win2.exe"),
            steamAppIds = listOf(251290),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "优先指向 ed6_win2_DX9.exe（DX9 版）以配合 DXVK 1.10.3；已启用 FFmpeg 软解防止过场黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "trails_in_the_sky_3rd",
            titleCn = "英雄传说：空之轨迹 the 3rd",
            titleEn = "The Legend of Heroes: Trails in the Sky the 3rd",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("空之轨迹3rd", "空轨3rd", "TrailsInTheSky3rd"),
            searchKeywords = listOf("空之轨迹", "空轨", "凯文", "Falcom"),
            exeNames = listOf("ed6_win3_DX9.exe", "ed6_win3.exe"),
            steamAppIds = listOf(436670),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.PERFORMANCE,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "bgm_video_pack"),
            tipCn = "优先指向 ed6_win3_DX9.exe（DX9 版）以配合 DXVK 1.10.3；已启用 FFmpeg 软解防止过场黑屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "crusader_kings_3",
            titleCn = "王国风云 3",
            titleEn = "Crusader Kings III",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("十字军之王3", "CK3", "CrusaderKings3"),
            searchKeywords = listOf("P社", "大战略"),
            exeNames = listOf("ck3.exe"),
            steamAppIds = listOf(1158310),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "请直接指向 binaries/ck3.exe 跳过 Paradox 启动器；建议 12GB+ 运存，中低地图画质稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "Paradox 启动器（CEF）在 Wine 下易白屏卡死，务必直启 binaries/ck3.exe，且大地图需 12GB+ 运存。",
            knownFrictionNoteEn = "Paradox Launcher (CEF) hangs or renders blank under Wine; launch binaries/ck3.exe directly with 12GB+ RAM."
        ),
        PrismGamePreset(
            id = "stellaris",
            titleCn = "群星",
            titleEn = "Stellaris",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("群星Stellaris"),
            searchKeywords = listOf("P社", "太空战略", "第四天灾"),
            exeNames = listOf("stellaris.exe"),
            steamAppIds = listOf(281990),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "请直接指向 stellaris.exe 跳过 Paradox 启动器；星系规模建议选小至中等以缓解后期卡顿。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "hearts_of_iron_4",
            titleCn = "钢铁雄心 4",
            titleEn = "Hearts of Iron IV",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("钢丝4", "HOI4", "HeartsOfIron4"),
            searchKeywords = listOf("P社", "二战战略", "钢4"),
            exeNames = listOf("hoi4.exe"),
            steamAppIds = listOf(394360),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "请直接指向 hoi4.exe 跳过 Paradox 启动器；直触屏适合画线与界面操作，后期吃 CPU 单核。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "torchlight_2",
            titleCn = "火炬之光 2",
            titleEn = "Torchlight II",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("火炬之光II", "Torchlight2"),
            searchKeywords = listOf("暗黑刷宝", "TL2"),
            exeNames = listOf("Torchlight2.exe"),
            steamAppIds = listOf(200710),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            tuningArchetype = TuningArchetype.MODERN_DX_STRATEGY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OGRE DX9 经典刷宝 ARPG，DXVK 1.10.3 满帧流畅且功耗低。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "grim_dawn",
            titleCn = "恐怖黎明",
            titleEn = "Grim Dawn",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("GrimDawn"),
            searchKeywords = listOf("暗黑刷宝", "泰坦之旅"),
            exeNames = listOf("Grim Dawn.exe"),
            steamAppIds = listOf(219990),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.ISOMETRIC_ACTION_SHMUP,
            recommendedControlsKey = "isometric_action_shmup",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "优先启动 x64/Grim Dawn.exe（64 位 DX11），原生支持手柄 UI 与操作。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "请直接指向 64 位主程序 x64/Grim Dawn.exe 并安装 VC++ 与 DirectX 运行库，避免 32 位版本启动崩溃。",
            knownFrictionNoteEn = "Launch the 64-bit x64/Grim Dawn.exe directly and install VC++ + DirectX runtimes to avoid 32-bit startup crashes."
        ),
        PrismGamePreset(
            id = "mount_blade_bannerlord",
            titleCn = "骑马与砍杀 2：霸主",
            titleEn = "Mount & Blade II: Bannerlord",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("骑砍2", "Bannerlord"),
            searchKeywords = listOf("骑马与砍杀", "霸主", "卡拉迪亚"),
            exeNames = listOf("Bannerlord.exe", "Bannerlord.Native.exe"),
            steamAppIds = listOf(261550),
            screenSize = "960x544",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "请直接指向 bin/Win64_Shipping_Client/Bannerlord.exe 跳过启动器；建议 12GB+ 运存，战场人数上限设为 200~300。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "disco_elysium",
            titleCn = "极乐迪斯科：最终剪辑版",
            titleEn = "Disco Elysium - The Final Cut",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("极乐迪斯科", "DiscoElysium"),
            searchKeywords = listOf("CRPG", "哈里", "金 Kitsuragi"),
            exeNames = listOf("disco.exe"),
            steamAppIds = listOf(632470),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.UNITY_SIM_STRATEGY,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "Unity DX11 叙事 CRPG（disco.exe），已配置直触屏与 -force-gfx-direct，阅读与点选对话流畅。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "battle_brothers",
            titleCn = "战场兄弟",
            titleEn = "Battle Brothers",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("BattleBrothers"),
            searchKeywords = listOf("佣兵战棋", "中世纪战棋"),
            exeNames = listOf("BattleBrothers.exe"),
            steamAppIds = listOf(365360),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.COMPATIBILITY,
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tuningArchetype = TuningArchetype.RETRO_DDRAW_OPENGL,
            recommendedRuntimePackIds = listOf("vc_dx_pack"),
            tipCn = "OpenGL 3.3 硬核佣兵战棋，主程序位于 win32/BattleBrothers.exe；WineD3D + GL 4.5 覆盖参数稳定省电。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.LIGHT,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES
        ),

        // =========================================================================
        // 4. 热门 3D / Steam (POPULAR_3D_STEAM) — 51 games
        // =========================================================================
        PrismGamePreset(
            id = "gta_v",
            titleCn = "侠盗猎车手 5",
            titleEn = "Grand Theft Auto V",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("GTA5", "给她爱5", "GTAV"),
            searchKeywords = listOf("洛圣都"),
            exeNames = listOf("GTA5.exe", "PlayGTAV.exe"),
            steamAppIds = listOf(271590),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            hideVm = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "推荐 720p + DX10/DX11 + 30 帧稳帧，已开启隐藏虚拟化标识提升兼容度；建议 12GB 运存机型游玩。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "正版受 Rockstar 启动器与 BattlEye 反作弊限制，联机不可用；仅限离线单机模式且需 12GB+ 运存。",
            knownFrictionNoteEn = "Rockstar Launcher and BattlEye anti-cheat block online play; offline story mode only, requiring 12GB+ RAM."
        ),
        PrismGamePreset(
            id = "witcher_3",
            titleCn = "巫师 3：狂猎",
            titleEn = "The Witcher 3: Wild Hunt",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("巫师3", "Witcher3"),
            searchKeywords = listOf("杰洛特", "打桩机"),
            exeNames = listOf("witcher3.exe"),
            steamAppIds = listOf(292030),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            execArgs = "-dx11",
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "务必指向 bin/x64/witcher3.exe（DX11 版），避免走 DX12 与 REDlauncher 启动器。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true
        ),
        PrismGamePreset(
            id = "skyrim_se",
            titleCn = "上古卷轴 5：天际特别版",
            titleEn = "The Elder Scrolls V: Skyrim Special Edition",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("老滚5", "上古卷轴5", "Skyrim", "SkyrimSE"),
            searchKeywords = listOf("天际", "少女卷轴"),
            exeNames = listOf("SkyrimSE.exe", "SkyrimSELauncher.exe", "TESV.exe"),
            steamAppIds = listOf(489830, 72850),
            exeSteamAppIds = mapOf("SkyrimSE.exe" to 489830, "SkyrimSELauncher.exe" to 489830, "TESV.exe" to 72850),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022", "XAudio / DirectX"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "若进游戏人物对话无声，请到运行库修复中心一键补齐 XAudio / FAudio 与 VC++。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "fallout_4",
            titleCn = "辐射 4",
            titleEn = "Fallout 4",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("捡垃圾4", "Fallout4", "FO4"),
            exeNames = listOf("Fallout4.exe", "Fallout4Launcher.exe"),
            steamAppIds = listOf(377160),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "游戏内请关闭武器碎片（Weapon Debris）与灵光特效，防止波士顿市区闪退。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dark_souls_r",
            titleCn = "黑暗之魂：重制版",
            titleEn = "DARK SOULS: REMASTERED",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑魂1", "DarkSoulsRemastered"),
            searchKeywords = listOf("魂1", "DSR", "Dark Souls"),
            exeNames = listOf("DarkSoulsRemastered.exe"),
            steamAppIds = listOf(570940),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "游戏逻辑与 60 帧绑定，主流旗舰骁龙可稳跑 720p 60 帧，切勿强行锁 30 帧以免慢动作。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dark_souls_3",
            titleCn = "黑暗之魂 3",
            titleEn = "DARK SOULS III",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑魂3", "DS3", "DarkSouls3"),
            searchKeywords = listOf("魂3"),
            exeNames = listOf("DarkSoulsIII.exe"),
            steamAppIds = listOf(374320),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(dxvkConfigOverrides = mapOf("dxvk.numCompilerThreads" to "2"), syncCpuTopology = true, inputTypeMask = WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt(), exclusiveXInput = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "DX11 动作大作，已自动挂载魂系右拇指攻防键位、帧队列延迟=1并禁用补帧；非 Turnip 芯片自动按安全档回落。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "sekiro",
            titleCn = "只狼：影逝二度",
            titleEn = "Sekiro: Shadows Die Twice",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("只狼", "Sekiro"),
            searchKeywords = listOf("打铁"),
            exeNames = listOf("sekiro.exe"),
            steamAppIds = listOf(814380),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            hideVm = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(dxvkConfigOverrides = mapOf("dxvk.numCompilerThreads" to "2"), syncCpuTopology = true, inputTypeMask = WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt(), exclusiveXInput = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "强烈建议一键下载 DXVK 2.7.1 gplasync 与最新 Turnip 减轻首次挥刀与切图卡顿",
            tipCn = "弹反判定极吃输入延迟，已自动挂载只狼右拇指攻/弹/闪键位、帧队列延迟=1、限制着色器编译线程并禁用补帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "实测约 47% 反馈涉及着色器/画面异常；建议点击一键下载最新 Turnip 与 DXVK gplasync 以显著改善挥刀卡顿与贴图。",
            knownFrictionNoteEn = "Shader and rendering glitches are the top reported issue; 1-click install latest Turnip + DXVK gplasync to stabilize visuals."
        ),
        PrismGamePreset(
            id = "elden_ring",
            titleCn = "艾尔登法环",
            titleEn = "ELDEN RING",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("老头环", "EldenRing"),
            searchKeywords = listOf("法环"),
            exeNames = listOf("eldenring.exe"),
            steamAppIds = listOf(1245620),
            screenSize = "960x544",
            dxwrapper = "dxvk+vkd3d",
            dxvkVersion = "2.3.1",
            vkd3dVersion = "2.14.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            hideVm = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(vkd3dLevel = "12_1", vkd3dConfigOverrides = setOf("nodxr"), syncCpuTopology = true, inputTypeMask = WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt(), exclusiveXInput = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "DX12 重度大作，必须以离线模式绕过 EAC 并指向 eldenring.exe；建议骁龙 Turnip + 16GB 运存。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferredVkd3dChain = MODERN_VKD3D_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "必须离线绕过 EAC 并直启 eldenring.exe；DX12 重载易爆内存，需旗舰 Turnip + 12~16GB 运存与 VKD3D 2.14.1+/3.0.1。",
            knownFrictionNoteEn = "Must bypass EAC offline and launch eldenring.exe directly; heavy DX12 demands flagship Turnip, 12-16GB RAM, and VKD3D 2.14.1+/3.0.1."
        ),
        PrismGamePreset(
            id = "resident_evil_2",
            titleCn = "生化危机 2 重制版",
            titleEn = "Resident Evil 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化2", "RE2", "生化危机2", "RE2R"),
            exeNames = listOf("re2.exe"),
            steamAppIds = listOf(883710),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "建议在 Steam 属性切至 dx11_non-rt 分支走 DXVK 2.3.1，显存与帧率更稳",
            tipCn = "RE 引擎优化极佳，优先选 DX11 分支版本（dx11_non-rt）在手机端帧率与画质最均衡。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true
        ),
        PrismGamePreset(
            id = "devil_may_cry_5",
            titleCn = "鬼泣 5",
            titleEn = "Devil May Cry 5",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("鬼泣5", "DMC5"),
            searchKeywords = listOf("维吉尔"),
            exeNames = listOf("DevilMayCry5.exe"),
            steamAppIds = listOf(601150),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(inputTypeMask = WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt(), exclusiveXInput = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "修改 dmc5config.ini 中 TargetPlatform=DirectX11 后帧率暴涨，动作连招非常流畅。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "默认 DX12 易卡死，须先在 dmc5config.ini 将 TargetPlatform 改为 DirectX11；如手柄无响应请保持独占 XInput。",
            knownFrictionNoteEn = "Default DX12 often hangs; edit dmc5config.ini to set TargetPlatform=DirectX11 before launch."
        ),
        PrismGamePreset(
            id = "nier_automata",
            titleCn = "尼尔：机械纪元",
            titleEn = "NieR:Automata",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("NieRAutomata", "尼尔机械纪元"),
            searchKeywords = listOf("尼尔", "2B", "NieR"),
            exeNames = listOf("NieRAutomata.exe"),
            steamAppIds = listOf(524220),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "游戏内关闭抗锯齿（开启环境光遮蔽即可）能大幅提升帧数并减少白屏闪烁。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "persona_5_royal",
            titleCn = "女神异闻录 5 皇家版",
            titleEn = "Persona 5 Royal",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("P5R", "女神异闻录5", "Persona5Royal"),
            searchKeywords = listOf("天下第一", "Persona 5"),
            exeNames = listOf("P5R.exe"),
            steamAppIds = listOf(1687950),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            hideVm = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "风格化 3D 渲染极适合手机屏幕，已开启隐藏虚拟化标识；渲染倍率设为 75%~100% 即可稳帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "cyberpunk_2077",
            titleCn = "赛博朋克 2077",
            titleEn = "Cyberpunk 2077",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("CP2077", "Cyberpunk2077"),
            searchKeywords = listOf("2077", "赛博朋克", "夜之城"),
            exeNames = listOf("Cyberpunk2077.exe"),
            steamAppIds = listOf(1091500),
            screenSize = "960x544",
            dxwrapper = "dxvk+vkd3d",
            dxvkVersion = "2.3.1",
            vkd3dVersion = "2.14.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(vkd3dLevel = "12_1", vkd3dConfigOverrides = setOf("nodxr"), syncCpuTopology = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "高压 DX12 测试作，请直接指向 bin/x64/Cyberpunk2077.exe 并在游戏内开启 FSR 性能模式。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferredVkd3dChain = MODERN_VKD3D_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "请直启 bin/x64/Cyberpunk2077.exe 跳过 REDlauncher；纯 DX12 需 12~16GB 运存、最新 Turnip + VKD3D 并开启 FSR 性能档。",
            knownFrictionNoteEn = "Bypass REDlauncher via bin/x64/Cyberpunk2077.exe; DX12 requires 12-16GB RAM, optimal Turnip + VKD3D, and FSR Performance."
        ),
        PrismGamePreset(
            id = "red_dead_2",
            titleCn = "荒野大镖客：救赎 2",
            titleEn = "Red Dead Redemption 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("大表哥2", "RDR2", "荒野大镖客2"),
            exeNames = listOf("RDR2.exe"),
            steamAppIds = listOf(1174180),
            screenSize = "960x544",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            hideVm = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "游戏内置支持原生 Vulkan 渲染器，可在图形设置切至 Vulkan 进一步降开销",
            tipCn = "请在系统配置中将图形 API 设为 Vulkan，贴图设为中、其余低，搭配散热背夹稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "受 Rockstar 启动器与高内存占用限制（需 12~16GB 运存）；进设置后请将图形 API 切为原生 Vulkan。",
            knownFrictionNoteEn = "Requires bypassing Rockstar Launcher issues and 12-16GB RAM; switch in-game Graphics API to native Vulkan."
        ),
        PrismGamePreset(
            id = "black_myth_wukong",
            titleCn = "黑神话：悟空",
            titleEn = "Black Myth: Wukong",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑悟空", "BlackMythWukong"),
            searchKeywords = listOf("黑神话", "悟空", "BMW", "Wukong"),
            exeNames = listOf("b1-Win64-Shipping.exe", "b1.exe"),
            steamAppIds = listOf(2358720),
            screenSize = "960x544",
            dxwrapper = "dxvk+vkd3d",
            dxvkVersion = "2.3.1",
            vkd3dVersion = "2.14.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            hideVm = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(vkd3dLevel = "12_1", vkd3dConfigOverrides = setOf("nodxr"), syncCpuTopology = true, inputTypeMask = WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt(), exclusiveXInput = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "默认走 DX12(VKD3D 2.14.1 已禁光追)；显存吃紧可在启动参数追加 -dx11 改走 DXVK",
            tipCn = "虚幻 5 DX12 重载大作，仅建议旗舰骁龙 + 16GB 运存机型尝试，游戏内超采样设为 FSR 50%。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferredVkd3dChain = MODERN_VKD3D_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "UE5 DX12 重载大作，仅建议旗舰骁龙 + 16GB 运存配合最新 Turnip + VKD3D 尝试；显存吃紧可追加 -dx11。",
            knownFrictionNoteEn = "Heavy UE5 DX12 workload; recommended only on flagship Snapdragon with 16GB RAM + optimal Turnip/VKD3D (or append -dx11)."
        ),
        PrismGamePreset(
            id = "palworld",
            titleCn = "幻兽帕鲁",
            titleEn = "Palworld",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("Palworld"),
            searchKeywords = listOf("帕鲁", "打工帕鲁"),
            exeNames = listOf("Palworld-Win64-Shipping.exe", "Palworld.exe"),
            steamAppIds = listOf(1623730),
            screenSize = "960x544",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "UE5 开放世界较吃运存，建议 12GB+ 内存、960x544 低画质单机游玩，联机易触发后台回收。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true
        ),
        PrismGamePreset(
            id = "yakuza_0",
            titleCn = "如龙 0：誓约的场所",
            titleEn = "Yakuza 0",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("如龙0", "人中之龙0", "Yakuza0"),
            searchKeywords = listOf("桐生一马", "真岛吾朗"),
            exeNames = listOf("yakuza0.exe"),
            steamAppIds = listOf(638970),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "DX11 无加密版本，主程序位于 media/yakuza0.exe；关闭 SSAO 与动态阴影可在主流旗舰骁龙上稳跑 60 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "monster_hunter_world",
            titleCn = "怪物猎人：世界",
            titleEn = "Monster Hunter: World",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("怪猎世界", "MonsterHunterWorld"),
            searchKeywords = listOf("MHW", "冰原", "猛汉王"),
            exeNames = listOf("MonsterHunterWorld.exe"),
            steamAppIds = listOf(582010),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "官方已移除 Denuvo；请在游戏设置中关闭 DirectX 12 API（使用 DX11）与体积雾，以显著提升帧率与稳定性。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true
        ),
        PrismGamePreset(
            id = "resident_evil_3",
            titleCn = "生化危机 3 重制版",
            titleEn = "Resident Evil 3",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化3", "RE3", "RE3R", "生化危机3"),
            exeNames = listOf("re3.exe"),
            steamAppIds = listOf(952060),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "建议在 Steam 属性切至 dx11_non-rt 分支走 DXVK 2.3.1，显存与帧率更稳",
            tipCn = "RE 引擎无 Denuvo，建议在 Steam 测试版切 dx11_non-rt（DX11 非光追分支）搭配 DXVK 2.3.1 稳帧运行。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true
        ),
        PrismGamePreset(
            id = "resident_evil_7",
            titleCn = "生化危机 7",
            titleEn = "Resident Evil 7 Biohazard",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化7", "RE7", "生化危机7"),
            exeNames = listOf("re7.exe"),
            steamAppIds = listOf(418370),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "建议在 Steam 属性切至 dx11_non-rt 分支走 DXVK 2.3.1，显存与帧率更稳",
            tipCn = "官方已移除 Denuvo；推荐切换 Steam dx11_non-rt 分支运行，阴影缓存设为关闭可减少室内闪烁。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "Steam 默认分支已升级为 DX12 光追版，走本 DX11 预设须在 Steam 测试版切至 dx11_non-rt 分支。",
            knownFrictionNoteEn = "Default Steam branch uses DX12 RT; opt into the dx11_non-rt beta branch on Steam for this DX11 preset."
        ),
        PrismGamePreset(
            id = "devil_may_cry_4_se",
            titleCn = "鬼泣 4 特别版",
            titleEn = "Devil May Cry 4 Special Edition",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("鬼泣4", "DMC4", "DMC4SE"),
            exeNames = listOf("DevilMayCry4SpecialEdition.exe"),
            steamAppIds = listOf(329050),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("VC++ 2010", "VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "MT Framework DX10 动作作，对手机端负载友好，中端骁龙也可在 720p 下稳跑 60 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "MT Framework DX10 过场 WMV 视频缺解码器会黑屏卡死；已开启 FFmpeg 软解，并请安装 VC++ 与影音运行库包。",
            knownFrictionNoteEn = "Missing WMV codecs or VC++ 2010 cause black-screen freezes on cutscenes; install VC++ and video runtime packs."
        ),
        PrismGamePreset(
            id = "nier_replicant",
            titleCn = "尼尔：人工生命",
            titleEn = "NieR Replicant ver.1.22474487139...",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("尼尔人工生命", "NieR Replicant"),
            searchKeywords = listOf("人工生命"),
            exeNames = listOf("NieR Replicant ver.1.22474487139.exe"),
            steamAppIds = listOf(1113560),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "官方已移除 Denuvo，DX11 渲染；请将阴影与体积光调至中低，避免帧率超出 60 帧导致动作加速。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dark_souls_2_sotfs",
            titleCn = "黑暗之魂 2：原罪学者",
            titleEn = "DARK SOULS II: Scholar of the First Sin",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑魂2", "DS2", "原罪学者", "DarkSouls2"),
            searchKeywords = listOf("魂2"),
            exeNames = listOf("DarkSoulsII.exe"),
            steamAppIds = listOf(335300),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2010", "VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "64 位 DX11 重制版本，优化较轻，主流骁龙芯片在 720p 下容易稳住 60 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "god_of_war",
            titleCn = "战神（2018）",
            titleEn = "God of War",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("战神4", "战神2018"),
            searchKeywords = listOf("奎爷", "GoW", "GodOfWar"),
            exeNames = listOf("GoW.exe"),
            steamAppIds = listOf(1593500),
            screenSize = "960x544",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "原生 DX11（Feature Level 11_1）无 Denuvo；建议 12GB+ 运存机型配合 960x544 低画质与 FSR 性能档稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true
        ),
        PrismGamePreset(
            id = "fallout_new_vegas",
            titleCn = "辐射：新维加斯",
            titleEn = "Fallout: New Vegas",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("新维加斯", "辐射新维加斯", "FalloutNewVegas"),
            searchKeywords = listOf("FNV"),
            exeNames = listOf("FalloutNV.exe", "FalloutNVLauncher.exe"),
            steamAppIds = listOf(22380),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "32 位 Gamebryo DX9 经典作，使用 DXVK 1.10.3 稳帧；如打大型汉化或 4GB 补丁遇闪退可切 Box64。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN,
            knownFrictionNoteCn = "已自动修补 Bethesda 注册表路径并限制 4 核；打大型汉化或 4GB 补丁遇闪退可在急救箱切 Box64。",
            knownFrictionNoteEn = "Auto-patches Bethesda Installed Path in system.reg and caps to 4 cores; switch to Box64 if heavy mods crash."
        ),
        PrismGamePreset(
            id = "tomb_raider_2013",
            titleCn = "古墓丽影（2013）",
            titleEn = "Tomb Raider (2013)",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("古墓丽影9", "劳拉9", "TR2013"),
            searchKeywords = listOf("TombRaider"),
            exeNames = listOf("TombRaider.exe"),
            steamAppIds = listOf(203160),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2010", "DX9"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Foundation 引擎 DX11 作，游戏内关闭海飞丝发质特效（TressFX）即可大幅提帧并避免闪屏。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dishonored",
            titleCn = "耻辱",
            titleEn = "Dishonored",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("Dishonored 1", "耻辱1"),
            searchKeywords = listOf("羞辱", "科尔沃"),
            exeNames = listOf("Dishonored.exe"),
            steamAppIds = listOf(205100),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 3 DX9 潜行动作作，主程序位于 Binaries/Win32/Dishonored.exe；DXVK 1.10.3 兼顾流畅度与低发热。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "batman_arkham_city",
            titleCn = "蝙蝠侠：阿卡姆之城",
            titleEn = "Batman: Arkham City - Game of the Year Edition",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("阿卡姆之城", "蝙蝠侠阿卡姆之城", "BatmanAC"),
            searchKeywords = listOf("蝙蝠侠2"),
            exeNames = listOf("BatmanAC.exe"),
            steamAppIds = listOf(200260),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 3 无 Denuvo 经典作，主程序位于 Binaries/Win32/BatmanAC.exe；建议关闭 PhysX 与曲面细分防止卡顿。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "borderlands_2",
            titleCn = "无主之地 2",
            titleEn = "Borderlands 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("Borderlands2", "BL2"),
            searchKeywords = listOf("无主2"),
            exeNames = listOf("Borderlands2.exe"),
            steamAppIds = listOf(49520),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 3 DX9 刷宝射击作，主程序位于 Binaries/Win32/Borderlands2.exe；游戏内请将 PhysX 效果设为低。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "portal_2",
            titleCn = "传送门 2",
            titleEn = "Portal 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("传送门2", "Portal2"),
            searchKeywords = listOf("GLaDOS"),
            exeNames = listOf("portal2.exe"),
            steamAppIds = listOf(620),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("DX9"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Source 引擎 DX9 解谜名作，对硬件要求低；如遇开场卡顿可在启动参数附加 -novid。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "trails_of_cold_steel",
            titleCn = "英雄传说：闪之轨迹",
            titleEn = "The Legend of Heroes: Trails of Cold Steel",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("闪之轨迹1", "闪轨1", "TrailsOfColdSteel1"),
            searchKeywords = listOf("闪之轨迹", "闪轨", "Cold Steel"),
            exeNames = listOf("ed8.exe"),
            steamAppIds = listOf(538680),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "PhyreEngine DX11 移植版，主程序位于 bin/Win32/ed8.exe，建议跳过配置启动器直接启动；开启 Turbo 加速模式体验流畅。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "sleeping_dogs_de",
            titleCn = "热血无赖：终极版",
            titleEn = "Sleeping Dogs: Definitive Edition",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("热血无赖", "香港秘密警察", "Sleeping Dogs"),
            searchKeywords = listOf("沈威"),
            exeNames = listOf("sdhdship.exe"),
            steamAppIds = listOf(307690),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2010", "VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "DX11 开放世界港风动作作，主程序为 sdhdship.exe；游戏内将抗锯齿设为标准即可在 720p 流畅运行。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "Steam DRM 与缺少 VC++ 2010/2012 常致片头闪退；请先装运行库包、直启 sdhdship.exe，并将抗锯齿调至标准。",
            knownFrictionNoteEn = "Missing VC++ 2010/2012 or Extreme AA often crashes at splash; install VC++ runtimes, launch sdhdship.exe, and use Normal AA."
        ),
        PrismGamePreset(
            id = "risk_of_rain_2",
            titleCn = "雨中冒险 2",
            titleEn = "Risk of Rain 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("RiskOfRain2", "RoR2"),
            searchKeywords = listOf("雨中冒险", "3D肉鸽"),
            exeNames = listOf("Risk of Rain 2.exe"),
            steamAppIds = listOf(632360),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 3D 合作射击肉鸽，已附加 -force-gfx-direct；后期多循环弹幕多时建议调低尸体数量与阴影。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "subnautica",
            titleCn = "深海迷航",
            titleEn = "Subnautica",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("美丽水世界"),
            searchKeywords = listOf("水下生存", "海虾号"),
            exeNames = listOf("Subnautica.exe"),
            steamAppIds = listOf(264710),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "Unity 水下开放世界生存作，已配置 -force-gfx-direct；中低水体与阴影下锁 30 帧发热更低。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = UNITY_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "bioshock_remastered",
            titleCn = "生化奇兵：重制版",
            titleEn = "BioShock Remastered",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化奇兵1重制版", "BioShockHD"),
            searchKeywords = listOf("生化奇兵", "销魂城", "大老爹"),
            exeNames = listOf("BioshockHD.exe"),
            steamAppIds = listOf(409710),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2010", "VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "DX11 重制版，主程序位于 Build/Final/BioshockHD.exe；负载轻，主流机型 720p 易稳 60 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "bioshock_infinite",
            titleCn = "生化奇兵：无限",
            titleEn = "BioShock Infinite",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化奇兵无限", "BioShockInfinite"),
            searchKeywords = listOf("生化奇兵", "哥伦比亚", "伊丽莎白"),
            exeNames = listOf("BioShockInfinite.exe"),
            steamAppIds = listOf(8870),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2010", "DX9"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 3 DX11 引擎，主程序位于 Binaries/Win32/BioShockInfinite.exe；中画质流畅稳 60 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dragons_dogma_da",
            titleCn = "龙之信条：黑暗觉者",
            titleEn = "Dragon's Dogma: Dark Arisen",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("龙之信条1", "DDDA"),
            searchKeywords = listOf("龙之信条", "黑咒岛"),
            exeNames = listOf("DDDA.exe"),
            steamAppIds = listOf(367500),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "MT Framework DX9 动作 RPG，DXVK 1.10.3 兼容稳健；游戏内关闭 HDR 可减少夜间画面闪烁。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "metro_2033_redux",
            titleCn = "地铁 2033 归来",
            titleEn = "Metro 2033 Redux",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("地铁2033重制版", "Metro2033Redux"),
            searchKeywords = listOf("地铁2033", "阿尔乔姆"),
            exeNames = listOf("metro.exe"),
            steamAppIds = listOf(286690),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2010", "VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "4A Engine DX11 射击名作，请关闭游戏内 SSAA 与高级物理特效（PhysX）以保持 720p 流畅帧率。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "4A 引擎首次启动易因缺 VC++/PhysX 或 SSAA 过高闪退；请先装运行库，并在配置中关闭 SSAA、曲面细分与高级 PhysX。",
            knownFrictionNoteEn = "4A Engine frequently crashes on first launch without VC++/PhysX or with SSAA enabled; install runtimes and disable SSAA/PhysX."
        ),
        PrismGamePreset(
            id = "dishonored_2",
            titleCn = "耻辱 2",
            titleEn = "Dishonored 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("羞辱2", "Dishonored2"),
            searchKeywords = listOf("耻辱", "艾米丽", "科尔沃"),
            exeNames = listOf("Dishonored2.exe"),
            steamAppIds = listOf(403640),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "Void Engine DX11（官方已移除 Denuvo）；游戏内开启动态分辨率并设为中低画质稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "Void 引擎对显存、CPU 拓扑与 VC++ 2015-2022 敏感，首启易闪退；建议 12GB+ 运存并开启游戏内动态分辨率。",
            knownFrictionNoteEn = "Void Engine is sensitive to VRAM, CPU topology, and VC++ 2015-2022; use 12GB+ RAM and enable in-game dynamic resolution."
        ),
        PrismGamePreset(
            id = "prey_2017",
            titleCn = "掠食（2017）",
            titleEn = "Prey",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("掠食2017", "Prey2017"),
            searchKeywords = listOf("掠食", "塔洛斯一号", "Arkane"),
            exeNames = listOf("Prey.exe"),
            steamAppIds = listOf(480490),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "CryEngine DX11 沉浸模拟作（官方已移除 Denuvo），主程序位于 Binaries/Danielle/x64/Release/Prey.exe。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "rise_of_tomb_raider",
            titleCn = "古墓丽影：崛起",
            titleEn = "Rise of the Tomb Raider",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("古墓丽影10", "ROTTR"),
            searchKeywords = listOf("古墓丽影", "劳拉"),
            exeNames = listOf("ROTTR.exe"),
            steamAppIds = listOf(391220),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "官方已移除 Denuvo；请在设置中关闭 DirectX 12（走 DX11 + DXVK 2.3.1）并关闭 PureHair 发质特效。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "batman_arkham_asylum",
            titleCn = "蝙蝠侠：阿卡姆疯人院",
            titleEn = "Batman: Arkham Asylum GOTY",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("阿卡姆疯人院", "BatmanAA"),
            searchKeywords = listOf("蝙蝠侠1", "阿卡姆"),
            exeNames = listOf("ShippingPC-BmGame.exe", "BmLauncher.exe"),
            steamAppIds = listOf(35140),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010", "PhysX"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "虚幻 3 DX9 经典作，主程序位于 Binaries/ShippingPC-BmGame.exe；请关闭硬件 PhysX 以避免掉帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "metal_gear_rising",
            titleCn = "合金装备崛起：复仇",
            titleEn = "METAL GEAR RISING: REVENGEANCE",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("合金装备崛起", "MGRR"),
            searchKeywords = listOf("雷电", "白金工作室", "切西瓜"),
            exeNames = listOf("METAL GEAR RISING REVENGEANCE.exe"),
            steamAppIds = listOf(235460),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(largeAddressAware = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "DX9 高速动作名作，DXVK 1.10.3 满帧流畅；注意锁定 60 帧并保持 16:9 分辨率防界面错位。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "dmc_hd_collection",
            titleCn = "鬼泣 HD 合集",
            titleEn = "Devil May Cry HD Collection",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("鬼泣123合集", "DMCHD"),
            searchKeywords = listOf("鬼泣1", "鬼泣2", "鬼泣3", "但丁"),
            exeNames = listOf("dmcLauncher.exe", "dmc1.exe", "dmc2.exe", "dmc3.exe"),
            steamAppIds = listOf(631510),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "DX11 移植合集，支持直启 dmc1.exe / dmc2.exe / dmc3.exe 跳过启动器；务必锁 60 帧避免动作倍速。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            knownFrictionNoteCn = "请直启 dmc1.exe / dmc2.exe / dmc3.exe 跳过合集启动器，并安装影音运行库以防 WMV 过场黑屏。",
            knownFrictionNoteEn = "Launch dmc1.exe/dmc2.exe/dmc3.exe directly instead of dmcLauncher.exe, and install media runtimes for WMV cutscenes."
        ),
        PrismGamePreset(
            id = "resident_evil_hd",
            titleCn = "生化危机 HD 重制版",
            titleEn = "Resident Evil HD Remaster",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化危机1重制版", "RE1HD", "REHD"),
            searchKeywords = listOf("生化1", "洋馆", "克里斯", "吉尔"),
            exeNames = listOf("bhd.exe"),
            steamAppIds = listOf(304240),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.JRPG_CLASSIC_GAMEPAD,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "standard_gamepad",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "DX9 固定视角经典重制版（bhd.exe），DXVK 1.10.3 满帧省电；游戏内帧率选项选 60 或可变。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "resident_evil_village",
            titleCn = "生化危机 8：村庄",
            titleEn = "Resident Evil Village",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("生化危机8", "生化8", "RE8", "REVillage"),
            searchKeywords = listOf("村庄", "伊森", "八尺夫人"),
            exeNames = listOf("re8.exe"),
            steamAppIds = listOf(1196590),
            screenSize = "960x544",
            dxwrapper = "dxvk+vkd3d",
            dxvkVersion = "2.3.1",
            vkd3dVersion = "2.14.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(vkd3dLevel = "12_1", vkd3dConfigOverrides = setOf("nodxr"), syncCpuTopology = true),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "官方已移除 Denuvo，RE 引擎纯 DX12（需 VKD3D）；建议旗舰骁龙 12GB+ 运存配合 FSR 与关闭光追稳 30 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN,
            preferredVkd3dChain = MODERN_VKD3D_CHAIN,
            preferProprietaryDriverFallback = true,
            knownFrictionNoteCn = "RE 引擎纯 DX12 对显存与 VKD3D 要求极高，首次编译着色器可能长时间黑屏；需 12GB+ 运存并下载最新 Turnip 与 VKD3D。",
            knownFrictionNoteEn = "DX12-only RE Engine may pause during first shader compile and OOM below 12GB RAM; install optimal Turnip + VKD3D."
        ),
        PrismGamePreset(
            id = "yakuza_kiwami",
            titleCn = "如龙：极",
            titleEn = "Yakuza Kiwami",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("人中之龙极", "如龙极1", "YakuzaKiwami"),
            searchKeywords = listOf("如龙极", "桐生一马", "锦山彰"),
            exeNames = listOf("YakuzaKiwami.exe"),
            steamAppIds = listOf(834530),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            ffmpegSoftVideo = true,
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "DX11 传承版（AppID 834530），主程序位于 media/YakuzaKiwami.exe；关闭 SSAO 易稳 60 帧（2025 新版需 DX12）。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "yakuza_kiwami_2",
            titleCn = "如龙：极 2",
            titleEn = "Yakuza Kiwami 2",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("人中之龙极2", "如龙极2", "YakuzaKiwami2"),
            searchKeywords = listOf("龙引擎", "乡田龙司"),
            exeNames = listOf("YakuzaKiwami2.exe"),
            steamAppIds = listOf(927380),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.STYLISH_ACTION_3D,
            expertTuning = ExpertTuningSpec(syncCpuTopology = true),
            recommendedControlsKey = "hack_slash_3d",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            recommendedRemoteComponentNote = "可一键下载 DXVK 2.7.1 gplasync，进一步减轻首次着色器编译卡顿",
            tipCn = "Dragon Engine DX11 传承版（AppID 927380）；游戏内关闭 SSAO、抗锯齿设为 FXAA 配合 30 帧更稳。",
            evidenceTier = EvidenceTier.ENGINE_BASELINE,
            vramTier = VramTier.ULTRA_3A,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        ),
        PrismGamePreset(
            id = "fallout_3_goty",
            titleCn = "辐射 3：年度版",
            titleEn = "Fallout 3: Game of the Year Edition",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("辐射3", "Fallout3", "FO3"),
            searchKeywords = listOf("废土", "避难所"),
            exeNames = listOf("Fallout3.exe", "FalloutLauncher.exe"),
            steamAppIds = listOf(22370),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "32 位 Gamebryo DX9 经典作，使用 DXVK 1.10.3 稳帧；如打大型汉化补丁闪退可在急救箱切 Box64。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN,
            knownFrictionNoteCn = "已自动修补 Bethesda 注册表路径并限制 4 核；如遇 GFWL 或汉化补丁闪退，请安装运行库或切 Box64 重试。",
            knownFrictionNoteEn = "Auto-patches Bethesda Installed Path in system.reg and caps to 4 cores; install VC++/DX9 runtimes if modded."
        ),
        PrismGamePreset(
            id = "oblivion_goty",
            titleCn = "上古卷轴 4：湮灭",
            titleEn = "The Elder Scrolls IV: Oblivion",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("上古卷轴4", "老滚4", "Oblivion"),
            searchKeywords = listOf("湮灭", "西罗帝尔"),
            exeNames = listOf("Oblivion.exe", "OblivionLauncher.exe"),
            steamAppIds = listOf(22330),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.RELATIVE_MOUSE,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("DX9", "VC++ 2010"),
            audioDriver = "pulse-audio-gn",
            tuningArchetype = TuningArchetype.FPS_TPS_LOW_LATENCY,
            expertTuning = ExpertTuningSpec(largeAddressAware = true, inputTypeMask = (WinHandler.FLAG_INPUT_TYPE_XINPUT.toInt() or WinHandler.FLAG_INPUT_TYPE_DINPUT.toInt()), exclusiveXInput = false),
            recommendedControlsKey = "fps_tps_touch",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack", "bgm_video_pack"),
            tipCn = "32 位 Gamebryo DX9 经典作，DXVK 1.10.3 满帧流畅；原版手柄支持有限，建议配合键鼠映射或手柄补丁。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.STANDARD,
            cpuAffinityProfile = CpuAffinityProfile.PERF_4_CORES,
            preferredDxvkChain = CLASSIC_DX9_DXVK_CHAIN,
            knownFrictionNoteCn = "原版缺少 Bethesda 注册表路径会导致启动器置灰或闪退（已自动写入 system.reg 并限 4 核）；Mod 冲突时请直启 Oblivion.exe。",
            knownFrictionNoteEn = "Missing Bethesda Installed Path breaks launcher/boot (auto-patched in system.reg with 4-core cap); launch Oblivion.exe directly if modded."
        ),
        PrismGamePreset(
            id = "ys_8_dana",
            titleCn = "伊苏 8：达娜的安魂曲",
            titleEn = "Ys VIII: Lacrimosa of DANA",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("伊苏8", "达娜的安魂曲", "YsVIII"),
            searchKeywords = listOf("伊苏", "亚特鲁", "Falcom"),
            exeNames = listOf("ys8.exe"),
            steamAppIds = listOf(579180),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tuningArchetype = TuningArchetype.PARRY_SOULSLIKE_3D,
            recommendedControlsKey = "souls_sekiro_arpg",
            recommendedRuntimePackIds = listOf("vc_dx_pack", "dx11_audio_pack"),
            tipCn = "64 位 DX11 高速动作 JRPG（ys8.exe），优化出色，主流机型 720p 下易稳 60 帧。",
            evidenceTier = EvidenceTier.VERIFIED_COMMUNITY,
            vramTier = VramTier.HEAVY_3D,
            cpuAffinityProfile = CpuAffinityProfile.BIG_MID_CORES,
            preferredDxvkChain = MODERN_DX11_DXVK_CHAIN
        )
    )

    @JvmStatic
    fun getCatalog(context: Context? = null): List<PrismGamePreset> {
        if (context != null && !cacheLoaded) {
            loadCachedRemotePresets(context)
        }
        val remote = cachedRemotePresets
        if (remote.isEmpty()) return BUILTIN_PRESETS
        val merged = LinkedHashMap<String, PrismGamePreset>(BUILTIN_PRESETS.size + remote.size)
        for (item in BUILTIN_PRESETS) merged[item.id] = item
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
        return when {
            preset.isUnity -> UNITY_DX11_DXVK_CHAIN
            preset.dxvkVersion == "1.10.3" -> CLASSIC_DX9_DXVK_CHAIN
            else -> MODERN_DX11_DXVK_CHAIN
        }
    }

    private fun defaultVkd3dChainForPreset(preset: PrismGamePreset): List<String> {
        if (!preset.dxwrapper.contains("vkd3d", ignoreCase = true) || preset.vkd3dVersion.equals("None", ignoreCase = true)) {
            return emptyList()
        }
        return preset.preferredVkd3dChain.ifEmpty { MODERN_VKD3D_CHAIN }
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
            displayServer = preset.displayServer,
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

    private fun shouldFillDefaultDriverVersion(effectiveTier: SocTier, currentVersion: String): Boolean {
        if (currentVersion.isEmpty()) return true
        // Preserve ANY user-selected custom Vulkan/AdrenoTools driver (Turnip, Qualcomm v891.x/v886.x, etc.)
        // on all tiers; only upgrade an explicit blank/System default on Turnip-capable Adreno tiers.
        return when (effectiveTier) {
            SocTier.SNAPDRAGON_TURNIP, SocTier.SNAPDRAGON_8_ELITE ->
                currentVersion.equals("System", ignoreCase = true)
            else -> false
        }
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
        installedVkd3dOverride: List<String>? = null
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
        val snapshot = prepareShortcutSnapshotForApply(shortcut)

        // Snapshot user's pre-existing TU_DEBUG, audioDriver, graphicsDriverConfig, and controlsProfile before applying
        val preExistingTuDebug = EnvVars(
            shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty()
        ).get("TU_DEBUG").trim()
        val preExistingShortcutAudio = shortcut.getExtra("audioDriver", "").trim()
        val preExistingControlsProfile = shortcut.getExtra("controlsProfile", "").trim()

        // 1. Determine final Vulkan driver first so we never emit Turnip-only TU_DEBUG onto a preserved proprietary driver
        val rawGfx = shortcut.getExtra("graphicsDriverConfig", shortcut.container.graphicsDriverConfig ?: "")
            .orEmpty()
            .ifBlank { SAFE_GFX_CONFIG_SEED }
        val gfxMap = GraphicsDriverConfigDialog.parseGraphicsDriverConfig(rawGfx)
        val currentVersion = gfxMap["version"].orEmpty().trim()
        val shouldApplyDriver = (forceOptimalDriver && resolved.driverResolution.isOptimalInstalled) ||
            shouldFillDefaultDriverVersion(resolved.effectiveSocTier, currentVersion)
        if (shouldApplyDriver) {
            gfxMap["version"] = resolved.driverVersion
        }
        val finalDriverVersion = gfxMap["version"].orEmpty().trim()
        val skipTuDebugBecauseProprietary = !PrismHardwareTuning.isTurnipDriverName(finalDriverVersion) &&
            finalDriverVersion.isNotEmpty()
        val payloadToApply = stripTuDebugIfPreserved(
            resolved.payload,
            if (preExistingTuDebug.isNotEmpty() || skipTuDebugBecauseProprietary) "preserve" else ""
        )

        // 2. Apply shared PrismConfigPayload fields without clobbering user driver/filter/LSFG/HUD (single save at end)
        PrismConfigCode.applyToShortcut(shortcut, payloadToApply, save = false)
        if (expert.audioDriverOverride == null && preExistingShortcutAudio.isEmpty() && preset.audioDriver.isNotBlank()) {
            shortcut.putExtra("audioDriver", preset.audioDriver)
        }

        // 3. Apply DX wrapper config (complete WineD3D seed, optimal installed DXVK + async/asyncCache, maxFrameLatency, VKD3D level, DDraw)
        val rawDx = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig ?: "").orEmpty()
        val dxCfg = KeyValueSet(if (rawDx.contains(",")) rawDx else SAFE_DXWRAPPER_CONFIG_SEED)
        seedMissingDxWrapperKeys(dxCfg)

        val isWineD3d = resolved.payload.dxwrapper.equals("wined3d", ignoreCase = true)
        val existingDxvkVersion = dxCfg.get("version").trim()
        val keepUserAsyncDxvk = !forceOptimalDriver &&
            !isWineD3d &&
            resolved.effectiveSocTier !in setOf(SocTier.MALI_DIMENSITY, SocTier.GENERIC_LOW_END) &&
            isCustomAsyncDxvkVersion(existingDxvkVersion)
        if (!isWineD3d && resolved.dxvkVersion.isNotBlank() && !keepUserAsyncDxvk) {
            dxCfg.put("version", resolved.dxvkVersion)
            val asyncFlag = if (resolved.dxvkResolution?.supportsAsync == true) "1" else "0"
            dxCfg.put("async", asyncFlag)
            dxCfg.put("asyncCache", asyncFlag)
        }
        dxCfg.put("framerate", resolved.fpsLimit.toString())
        dxCfg.put("vkd3dVersion", resolved.vkd3dVersion)
        if (!resolved.vkd3dVersion.equals("None", ignoreCase = true)) {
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

        // 4. Write graphicsDriverConfig with dynamic RAM-aware VRAM cap (preserving explicit user maxDeviceMemory)
        val targetVram = resolved.resolvedMaxDeviceMemoryMb
        if (targetVram > 0 && (gfxMap["maxDeviceMemory"]?.toIntOrNull() ?: 0) <= 0) {
            gfxMap["maxDeviceMemory"] = targetVram.toString()
        }
        shortcut.putExtra("graphicsDriverConfig", GraphicsDriverConfigDialog.toGraphicsDriverConfig(gfxMap))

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
            val ctrlKey = resolved.recommendedControlsKey?.trim().orEmpty()
            if (ctrlKey.isNotEmpty()) {
                shortcut.putExtra(EXTRA_CONTROLS_PROFILE_KEY, ctrlKey)
                val userAlreadyHasCustomProfile = preExistingControlsProfile.isNotEmpty() && preExistingControlsProfile != "0"
                if (!userAlreadyHasCustomProfile && context != null) {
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
                val skipTuDebug = key.equals("TU_DEBUG", ignoreCase = true) &&
                    (preExistingTuDebug.isNotEmpty() || skipTuDebugBecauseProprietary || env.get("TU_DEBUG").isNotBlank())
                if (value.isNotBlank() && !skipTuDebug) {
                    PrismConfigCode.putMergedEnvVar(env, key, value)
                }
            }
            if (preExistingTuDebug.isNotEmpty()) {
                env.put("TU_DEBUG", preExistingTuDebug)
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
        return resolved.copy(payload = payloadToApply)
    }

    /**
     * Safely applies a resolved game preset to a Container (preserving drives, paths, saves, and custom drivers).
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
        installedVkd3dOverride: List<String>? = null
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

        val preExistingTuDebug = EnvVars(container.envVars.orEmpty()).get("TU_DEBUG").trim()
        val rawGfx = container.graphicsDriverConfig.orEmpty().ifBlank { SAFE_GFX_CONFIG_SEED }
        val gfxMap = GraphicsDriverConfigDialog.parseGraphicsDriverConfig(rawGfx)
        val currentVersion = gfxMap["version"].orEmpty().trim()
        val shouldApplyDriver = (forceOptimalDriver && resolved.driverResolution.isOptimalInstalled) ||
            shouldFillDefaultDriverVersion(resolved.effectiveSocTier, currentVersion)
        if (shouldApplyDriver) {
            gfxMap["version"] = resolved.driverVersion
        }
        val finalDriverVersion = gfxMap["version"].orEmpty().trim()
        val skipTuDebugBecauseProprietary = !PrismHardwareTuning.isTurnipDriverName(finalDriverVersion) &&
            finalDriverVersion.isNotEmpty()
        val payloadToApply = stripTuDebugIfPreserved(
            resolved.payload,
            if (preExistingTuDebug.isNotEmpty() || skipTuDebugBecauseProprietary) "preserve" else ""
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
        val keepUserAsyncDxvk = !forceOptimalDriver &&
            !isWineD3d &&
            resolved.effectiveSocTier !in setOf(SocTier.MALI_DIMENSITY, SocTier.GENERIC_LOW_END) &&
            isCustomAsyncDxvkVersion(existingDxvkVersion)
        if (!isWineD3d && resolved.dxvkVersion.isNotBlank() && !keepUserAsyncDxvk) {
            dxCfg.put("version", resolved.dxvkVersion)
            val asyncFlag = if (resolved.dxvkResolution?.supportsAsync == true) "1" else "0"
            dxCfg.put("async", asyncFlag)
            dxCfg.put("asyncCache", asyncFlag)
        }
        dxCfg.put("framerate", resolved.fpsLimit.toString())
        dxCfg.put("vkd3dVersion", resolved.vkd3dVersion)
        if (!resolved.vkd3dVersion.equals("None", ignoreCase = true)) {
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

        val targetVram = resolved.resolvedMaxDeviceMemoryMb
        if (targetVram > 0 && (gfxMap["maxDeviceMemory"]?.toIntOrNull() ?: 0) <= 0) {
            gfxMap["maxDeviceMemory"] = targetVram.toString()
        }
        container.setGraphicsDriverConfig(GraphicsDriverConfigDialog.toGraphicsDriverConfig(gfxMap))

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
                val skipTuDebug = key.equals("TU_DEBUG", ignoreCase = true) &&
                    (preExistingTuDebug.isNotEmpty() || skipTuDebugBecauseProprietary || env.get("TU_DEBUG").isNotBlank())
                if (value.isNotBlank() && !skipTuDebug) {
                    PrismConfigCode.putMergedEnvVar(env, key, value)
                }
            }
            if (preExistingTuDebug.isNotEmpty()) {
                env.put("TU_DEBUG", preExistingTuDebug)
            }
            if (extra.has("MESA_GL_VERSION_OVERRIDE")) {
                container.putExtra("autoMesaGlVersionOverride", "0")
            }
            container.setEnvVars(env.toString())
        }
        applyGameRegistryFixes(container, null, preset)
        container.putExtra(EXTRA_PRESET_ID, preset.id)
        container.saveData()
        return resolved.copy(payload = payloadToApply)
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
        forceOptimalDriver: Boolean = false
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
                        forceOptimalDriver = forceOptimalDriver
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
     * Parses a remote JSON preset catalog (either a top-level JSON array or `{"presets":[...]}`).
     * Malformed individual items are skipped gracefully so bad data never breaks the catalog.
     */
    @JvmStatic
    fun parseRemoteCatalogJson(jsonText: String?): List<PrismGamePreset> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val trimmed = jsonText.trim()
        val array = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).optJSONArray("presets")
        }.getOrNull() ?: return emptyList()

        val result = ArrayList<PrismGamePreset>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val titleCn = obj.optString("titleCn").trim()
            val titleEn = obj.optString("titleEn").trim().ifEmpty { titleCn }
            val tipCn = obj.optString("tipCn").trim()
            val category = PresetCategory.fromId(obj.optString("category")) ?: PresetCategory.INDIE_LIGHT
            if (id.isEmpty() || titleCn.isEmpty() || tipCn.isEmpty()) continue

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
                    screenSize = obj.optString("screenSize", "1280x720")
                        .takeIf { it.matches(Regex("""\d{3,4}x\d{3,4}""")) } ?: "1280x720",
                    displayServer = if (obj.optString("displayServer", "native") == "java") "java" else "native",
                    renderer = when (obj.optString("renderer", "Vulkan")) {
                        "DisplayX" -> "DisplayX"
                        "EGL" -> "EGL"
                        else -> "Vulkan"
                    },
                    dxwrapper = obj.optString("dxwrapper", "dxvk").ifBlank { "dxvk" },
                    dxvkVersion = obj.optString("dxvkVersion", "2.3.1"),
                    vkd3dVersion = obj.optString("vkd3dVersion", "None").ifBlank { "None" },
                    ddrawWrapper = obj.optString("ddrawWrapper", "none").ifBlank { "none" },
                    fpsLimit = obj.optInt("fpsLimit", 60).coerceIn(0, 120),
                    controlStyle = ControlStyle.fromId(obj.optString("controlStyle", "gamepad")),
                    emulator = if (obj.optString("emulator", "FEXCore").equals("Box64", true)) "Box64" else "FEXCore",
                    fexCorePreset = obj.optString("fexCorePreset", FEXCorePreset.INTERMEDIATE),
                    box64Preset = obj.optString("box64Preset", Box64Preset.COMPATIBILITY),
                    locale = obj.optString("locale", ""),
                    ffmpegSoftVideo = obj.optBoolean("ffmpegSoftVideo", false),
                    frameGenRecommended = obj.optBoolean("frameGenRecommended", false),
                    fullscreenStretched = obj.optBoolean("fullscreenStretched", false),
                    audioDriver = obj.optString("audioDriver", "alsa-oboe").ifBlank { "alsa-oboe" },
                    execArgs = obj.optString("execArgs", ""),
                    hideVm = obj.optBoolean("hideVm", false),
                    isUnity = obj.optBoolean("isUnity", false),
                    extraEnvVars = obj.optString("extraEnvVars", ""),
                    winComponents = obj.optString("winComponents", ""),
                    startupSelection = if (obj.has("startupSelection")) obj.optInt("startupSelection", 1).toByte() else null,
                    recommendedRuntimes = readStringList(obj.optJSONArray("recommendedRuntimes")),
                    tuningArchetype = TuningArchetype.fromId(obj.optString("tuningArchetype")) ?: TuningArchetype.MODERN_DX_STRATEGY,
                    recommendedControlsKey = obj.optString("recommendedControlsKey", "").trim().takeIf { it in VALID_CONTROLS_PROFILE_KEYS },
                    recommendedRuntimePackIds = readStringList(obj.optJSONArray("recommendedRuntimePackIds")).filter { it in VALID_RUNTIME_PACK_IDS },
                    recommendedRemoteComponentNote = obj.optString("recommendedRemoteComponentNote", "").trim(),
                    tipCn = tipCn,
                    evidenceTier = EvidenceTier.fromId(obj.optString("evidenceTier")),
                    knownFrictionNoteCn = obj.optString("knownFrictionNoteCn", "").trim(),
                    knownFrictionNoteEn = obj.optString("knownFrictionNoteEn", "").trim(),
                    vramTier = VramTier.entries.firstOrNull {
                        it.name.equals(obj.optString("vramTier").trim(), ignoreCase = true)
                    } ?: VramTier.STANDARD,
                    cpuAffinityProfile = CpuAffinityProfile.entries.firstOrNull {
                        it.name.equals(obj.optString("cpuAffinityProfile").trim(), ignoreCase = true)
                    } ?: CpuAffinityProfile.ALL_CORES,
                    preferredDxvkChain = readStringList(obj.optJSONArray("preferredDxvkChain")),
                    preferredVkd3dChain = readStringList(obj.optJSONArray("preferredVkd3dChain")),
                    preferProprietaryDriverFallback = obj.optBoolean("preferProprietaryDriverFallback", false)
                )
            )
        }
        return result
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
            val parsed = parseRemoteCatalogJson(file.readText(StandardCharsets.UTF_8))
            if (parsed.isNotEmpty()) {
                cachedRemotePresets = parsed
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

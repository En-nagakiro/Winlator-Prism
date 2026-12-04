package com.winlator.cmod.ui.report

import android.content.Context
import android.os.Build
import android.util.Log
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contentdialog.GraphicsDriverConfigDialog
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.GPUInformation
import com.winlator.cmod.core.GitHubMirrorManager
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.core.PrismCrashRecovery
import com.winlator.cmod.fexcore.FEXCorePreset
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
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
    val exeNames: List<String> = emptyList(),
    val steamAppIds: List<Int> = emptyList(),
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
    val tipCn: String
)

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
    val socAdaptationNote: String
) {
    fun dxSummaryLabel(): String {
        return when {
            payload.dxwrapper.equals("wined3d", ignoreCase = true) -> {
                if (ddrawWrapper.equals("cnc-ddraw", ignoreCase = true)) "WineD3D + CNC-DDraw"
                else "WineD3D"
            }
            payload.dxwrapper.contains("vkd3d", ignoreCase = true) && !vkd3dVersion.equals("None", ignoreCase = true) ->
                "DXVK $dxvkVersion + VKD3D $vkd3dVersion"
            else -> {
                val base = if (dxvkVersion.isNotBlank()) "DXVK $dxvkVersion" else "DXVK"
                if (ddrawWrapper.equals("cnc-ddraw", ignoreCase = true)) "$base + CNC-DDraw" else base
            }
        }
    }

    fun flagsSummaryLabel(): String {
        val parts = ArrayList<String>()
        if (execArgs.contains("-force-gfx-direct", ignoreCase = true)) parts.add("Unity -force-gfx-direct")
        if (preset.hideVm) parts.add("隐藏虚拟化标识")
        if (payload.displayServer == "java") parts.add("X11 显示服务")
        if (preset.ffmpegSoftVideo) parts.add("FFmpeg 视频软解")
        if (ddrawWrapper.equals("cnc-ddraw", ignoreCase = true)) parts.add("CNC-DDraw")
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
    const val DEFAULT_REMOTE_CATALOG_URL =
        "https://raw.githubusercontent.com/Winlator-Prism/winlator-prism/prism-5.0/presets/prism_game_presets.json"
    private const val CACHE_FILENAME = "prism_presets_cache.json"
    private const val SAFE_DXWRAPPER_CONFIG_SEED =
        "version=2.3.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"
    private const val SAFE_GFX_CONFIG_SEED =
        "vulkanVersion=1.3;version=;blacklistedExtensions=;maxDeviceMemory=0;presentMode=mailbox;syncFrame=0;disablePresentWait=0;resourceType=auto;bcnEmulation=auto;bcnEmulationType=compute;bcnEmulationCache=0;gpuName=Device"

    private const val CLASSIC_BGM_WINCOMPONENTS =
        "direct3d=1,directsound=0,directmusic=1,directshow=1,directplay=0,xaudio=0,vcrun2010=1"

    private val ADRENO_8XX_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?8\d{2}""", RegexOption.IGNORE_CASE)
    private val ADRENO_6_7_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?[67]\d{2}""", RegexOption.IGNORE_CASE)
    private val ADRENO_LOW_REGEX = Regex("""adreno\s*(?:\(tm\)\s*)?[1-5]\d{2}""", RegexOption.IGNORE_CASE)
    private val NORMALIZE_REGEX = Regex("""[\s\-_:：·•＊*!！?？'’"“”()（）\[\]【】.,，/\\]+""")

    @Volatile
    private var cachedRemotePresets: List<PrismGamePreset> = emptyList()

    @Volatile
    private var cacheLoaded: Boolean = false

    val BUILTIN_PRESETS: List<PrismGamePreset> = listOf(
        // =========================================================================
        // 1. 独立游戏 / 轻度 (INDIE_LIGHT) — 18 games
        // =========================================================================
        PrismGamePreset(
            id = "hollow_knight",
            titleCn = "空洞骑士",
            titleEn = "Hollow Knight",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("空洞", "HollowKnight", "HK"),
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
            extraEnvVars = "WINEDEBUG=-all",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "Unity 引擎经典作，已附加 -force-gfx-direct 防止读图闪退；建议连接手柄或开启极简虚拟按键。"
        ),
        PrismGamePreset(
            id = "hollow_knight_silksong",
            titleCn = "空洞骑士：丝之歌",
            titleEn = "Hollow Knight: Silksong",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("丝之歌", "Silksong"),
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
            extraEnvVars = "WINEDEBUG=-all",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "沿用 Unity 渲染管线，已自动添加 -force-gfx-direct 与 60 帧稳帧方案。"
        ),
        PrismGamePreset(
            id = "stardew_valley",
            titleCn = "星露谷物语",
            titleEn = "Stardew Valley",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("星露谷", "Stardew", "SMAPI"),
            exeNames = listOf("Stardew Valley.exe", "StardewModdingAPI.exe"),
            steamAppIds = listOf(413150),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            recommendedRuntimes = listOf(".NET Desktop / XNA"),
            tipCn = "支持直触屏点击操作；若装大量 SMAPI Mod 闪退，可在急救箱切 Box64 重试。"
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
            tipCn = "优先使用 DirectX 启动项而非 OpenGL；60 帧锁帧可兼顾手感与低发热。"
        ),
        PrismGamePreset(
            id = "hades",
            titleCn = "哈迪斯",
            titleEn = "Hades",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("黑帝斯", "冥界"),
            exeNames = listOf("Hades.exe"),
            steamAppIds = listOf(1145360),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "请指向 x64/Hades.exe（DirectX 11 模式），Vulkan 模式在部分驱动下易黑屏。"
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
            tipCn = "中端芯片建议保持 720p + 60 帧上限，特效拉中即可全程满帧。"
        ),
        PrismGamePreset(
            id = "slay_the_spire",
            titleCn = "杀戮尖塔",
            titleEn = "Slay the Spire",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("爬塔", "尖塔", "STS"),
            exeNames = listOf("SlayTheSpire.exe"),
            steamAppIds = listOf(646570),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tipCn = "OpenGL 卡牌神作，直触屏拖牌极其跟手，WineD3D 渲染稳定且极省电。"
        ),
        PrismGamePreset(
            id = "balatro",
            titleCn = "小丑牌",
            titleEn = "Balatro",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("巴拉特罗", "扑克牌"),
            exeNames = listOf("Balatro.exe"),
            steamAppIds = listOf(2379780),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tipCn = "LÖVE2D 引擎，已开启直触屏模式，手机直接点选出牌毫无门槛。"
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
            extraEnvVars = "WINEDEBUG=-all",
            tipCn = "Unity 2D 动作名作，强制 -force-gfx-direct 避免过场掉帧，强烈建议外接手柄。"
        ),
        PrismGamePreset(
            id = "celeste",
            titleCn = "蔚蓝",
            titleEn = "Celeste",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("爬山", "蔚蓝山"),
            exeNames = listOf("Celeste.exe"),
            steamAppIds = listOf(504230),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            recommendedRuntimes = listOf("XNA / .NET"),
            tipCn = "若遇到音频无声，可在容器运行库中心一键补齐 OpenAL 与 VC++。"
        ),
        PrismGamePreset(
            id = "undertale",
            titleCn = "传说之下",
            titleEn = "UNDERTALE",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("UT", "地底传说"),
            exeNames = listOf("UNDERTALE.exe"),
            steamAppIds = listOf(391540),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            tipCn = "32 位 GameMaker 游戏，打中文补丁后用 Box64 + WineD3D 最稳，不易弹窗闪退。"
        ),
        PrismGamePreset(
            id = "terraria",
            titleCn = "泰拉瑞亚",
            titleEn = "Terraria",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("泰拉", "TR", "tModLoader"),
            exeNames = listOf("Terraria.exe"),
            steamAppIds = listOf(105600),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            recommendedRuntimes = listOf(".NET Framework", "XNA"),
            tipCn = "PC 端 Mod 生态丰富；首次启动前请在运行库中心补全 XNA / .NET 组件。"
        ),
        PrismGamePreset(
            id = "ori_wotw",
            titleCn = "精灵与萤火意志",
            titleEn = "Ori and the Will of the Wisps",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("奥日2", "奥日", "Ori 2", "Ori"),
            exeNames = listOf("oriwotw.exe", "oriDE.exe"),
            steamAppIds = listOf(1057090, 387290),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            execArgs = "-force-gfx-direct",
            isUnity = true,
            extraEnvVars = "WINEDEBUG=-all",
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "Unity 重度光影作品，已添加 -force-gfx-direct 并关闭调试日志防止显存溢出。"
        ),
        PrismGamePreset(
            id = "vampire_survivors",
            titleCn = "吸血鬼幸存者",
            titleEn = "Vampire Survivors",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("幸存者", "割草", "VS"),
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
            extraEnvVars = "WINEDEBUG=-all",
            tipCn = "新版已迁移至 Unity 引擎，60 帧上限可缓解后期满屏弹幕时的发热降频。"
        ),
        PrismGamePreset(
            id = "isaac_repentance",
            titleCn = "以撒的结合：忏悔",
            titleEn = "The Binding of Isaac: Rebirth",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("以撒", "忏悔", "胎衣", "Isaac"),
            exeNames = listOf("isaac-ng.exe"),
            steamAppIds = listOf(250900),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            extraEnvVars = "MESA_GL_VERSION_OVERRIDE=4.5",
            tipCn = "OpenGL 2D 肉鸽，WineD3D 下稳定性极佳，建议关闭垂直同步以外的补帧选项。"
        ),
        PrismGamePreset(
            id = "factorio",
            titleCn = "异星工厂",
            titleEn = "Factorio",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("工厂", "造工厂"),
            exeNames = listOf("factorio.exe"),
            steamAppIds = listOf(427520),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tipCn = "吃单核与内存，建议保持 720p 并在游戏内开启低画质贴图以容纳超大基地。"
        ),
        PrismGamePreset(
            id = "rimworld",
            titleCn = "环世界",
            titleEn = "RimWorld",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("边缘世界", "小人国"),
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
            extraEnvVars = "WINEDEBUG=-all",
            tipCn = "直触屏点选建造非常顺手；Unity 64 位版本建议配 8GB 以上运存，少量 Mod 更流畅。"
        ),
        PrismGamePreset(
            id = "dont_starve_together",
            titleCn = "饥荒：联机版",
            titleEn = "Don't Starve Together",
            category = PresetCategory.INDIE_LIGHT,
            aliases = listOf("饥荒", "DST", "Dont Starve"),
            exeNames = listOf("dontstarve_steam_x64.exe", "dontstarve_steam.exe", "dontstarve_x64.exe"),
            steamAppIds = listOf(322330, 219740),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tipCn = "优先启动 bin64/dontstarve_steam_x64.exe；直触屏与手柄均能良好适配。"
        ),

        // =========================================================================
        // 2. Galgame / 视觉小说 (GALGAME_VN) — 18 games
        // =========================================================================
        PrismGamePreset(
            id = "senren_banka",
            titleCn = "千恋＊万花",
            titleEn = "Senren * Banka",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("千恋万花", "柚子社", "丛雨", "Yuzusoft"),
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
            tipCn = "Kirikiri Z 引擎，已配好直触屏、FFmpeg 防 OP 黑屏及 30 帧省电；游戏目录勿含中文路径。"
        ),
        PrismGamePreset(
            id = "sabbat_of_the_witch",
            titleCn = "魔女的夜宴",
            titleEn = "Sabbat of the Witch",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("魔宴", "绫地宁宁", "Sanoba Witch"),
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
            tipCn = "若使用民间 32 位汉化补丁，默认已选 Box64 防 FEXCore 红字报错；正版 Steam 也可直接流畅玩。"
        ),
        PrismGamePreset(
            id = "riddle_joker",
            titleCn = "RIDDLE JOKER",
            titleEn = "RIDDLE JOKER",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("谜语小丑", "三司绫濑", "柚子社"),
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
            tipCn = "Kirikiri Z 引擎，建议放在容器 C 盘纯英文目录；播片黑屏已用 FFmpeg 软解规避。"
        ),
        PrismGamePreset(
            id = "cafe_stella",
            titleCn = "星光咖啡馆与死神之蝶",
            titleEn = "Cafe Stella and the Reaper's Butterflies",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("星光咖啡馆", "死神之蝶", "四季夏目"),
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
            tipCn = "直触屏单指推进对话、双指轻点右键调出菜单；开启 30 帧锁帧可连续阅读数小时不发烫。"
        ),
        PrismGamePreset(
            id = "tenshi_souzou",
            titleCn = "天使☆嚣嚣 RE-BOOT!",
            titleEn = "Angelic Chaos RE-BOOT!",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("天使嚣嚣", "天使骚骚", "乃爱", "Tenshi Souzou"),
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
            tipCn = "柚子社新作，自动加载本地汉化代理 DLL；若民间汉化补丁闪退请在急救箱切 Box64。"
        ),
        PrismGamePreset(
            id = "summer_pockets_rb",
            titleCn = "夏日口袋 REFLECTION BLUE",
            titleEn = "Summer Pockets REFLECTION BLUE",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("夏日口袋", "SPRB", "Summer Pockets", "Key社"),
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
            tipCn = "SiglusEngine 32 位汉化版极易在 FEXCore 报内存错，已预设 Box64 兼容模式 + FFmpeg 播片修复。"
        ),
        PrismGamePreset(
            id = "clannad",
            titleCn = "CLANNAD",
            titleEn = "CLANNAD",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("团子大家族", "克兰纳德", "Key社"),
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
            tipCn = "已启用 DirectMusic/DirectShow 老游戏音频组件与 FFmpeg 软解，避免 OP 卡死及无声。"
        ),
        PrismGamePreset(
            id = "steins_gate",
            titleCn = "命运石之门",
            titleEn = "STEINS;GATE",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("石头门", "SteinsGate", "SG"),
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
            tipCn = "Steam 版使用 DX9 渲染，DXVK 1.10.3 + FFmpeg 可完美播放全部 OP/ED 动画。"
        ),
        PrismGamePreset(
            id = "white_album_2",
            titleCn = "白色相簿 2",
            titleEn = "WHITE ALBUM 2",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("白学", "白2", "WA2", "White Album"),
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
            tipCn = "经典 32 位汉化作，已默认切 Box64 避开 FEXCore 汉化补丁崩溃，并保留完整目录代理 DLL 支持。"
        ),
        PrismGamePreset(
            id = "atri_my_dear_moments",
            titleCn = "ATRI -My Dear Moments-",
            titleEn = "ATRI -My Dear Moments-",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("亚托莉", "萝卜子", "ATRI"),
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
            tipCn = "Kirikiri 引擎轻量化名作，WineD3D + 30 帧直触屏零卡顿且续航极佳。"
        ),
        PrismGamePreset(
            id = "aokana",
            titleCn = "苍之彼方的四重奏",
            titleEn = "Aokana - Four Rhythms Across the Blue",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("苍彼", "苍之彼方", "四重奏"),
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
            tipCn = "BGI / Ethornell 引擎，若遇到日文原版乱码请在详情中一键切换 ja_JP.UTF-8。"
        ),
        PrismGamePreset(
            id = "sakura_no_uta",
            titleCn = "樱之诗 / 樱之刻",
            titleEn = "Sakura no Uta / Sakura no Toki",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("樱之诗", "樱之刻", "枕社", "SakuraNoUta", "SakuraNoToki"),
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
            tipCn = "32 位 BGI 汉化补丁推荐 Box64 兼容档 + 放容器 C 盘纯英文路径，避免小文件读取卡顿。"
        ),
        PrismGamePreset(
            id = "grisaia_fruit",
            titleCn = "灰色的果实",
            titleEn = "The Fruit of Grisaia",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("灰色三部曲", "灰色的迷宫", "灰色的乐园", "Grisaia", "CatSystem2"),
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
            tipCn = "CatSystem2 引擎已专门预设 X11 显示服务，彻底规避 X++ 下鼠标悬停按钮卡顿问题。"
        ),
        PrismGamePreset(
            id = "nekopara_vol1",
            titleCn = "巧克力与香子兰 Vol.1~4",
            titleEn = "NEKOPARA Vol. 1-4",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("草猫", "猫娘乐园", "NEKOPARA"),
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
            tipCn = "E-mote 动态立绘推荐保持 60 帧上限，WineD3D 下画面柔和流畅。"
        ),
        PrismGamePreset(
            id = "fate_stay_night",
            titleCn = "Fate/stay night REMASTERED",
            titleEn = "Fate/stay night REMASTERED",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("FSN", "命运长夜", "Fate", "型月"),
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
            extraEnvVars = "WINEDEBUG=-all",
            tipCn = "高清重制版采用 Unity 引擎，已添加 -force-gfx-direct 与 FFmpeg 软解保障 OP 流畅播放。"
        ),
        PrismGamePreset(
            id = "saya_no_uta",
            titleCn = "沙耶之歌",
            titleEn = "The Song of Saya",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("沙耶", "Nitroplus", "Saya no Uta"),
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
            tipCn = "老牌 Nitroplus 作品，使用 Box64 + WineD3D + CNC-DDraw 兼容度最高。"
        ),
        PrismGamePreset(
            id = "doki_doki_lc",
            titleCn = "心跳文学部",
            titleEn = "Doki Doki Literature Club!",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("DDLC", "莫妮卡"),
            exeNames = listOf("DDLC.exe"),
            steamAppIds = listOf(698780, 1388880),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "FEXCore",
            locale = "zh_CN.UTF-8",
            tipCn = "Ren'Py 引擎，直触屏操作完美适配；Plus 版若黑屏可切换 DXVK 2.3.1。"
        ),
        PrismGamePreset(
            id = "rpg_maker_mv_mz",
            titleCn = "RPG Maker MV / MZ 通用预设",
            titleEn = "RPG Maker MV / MZ / VX Ace",
            category = PresetCategory.GALGAME_VN,
            aliases = listOf("RPGMaker", "RM", "龙头", "太阳", "马头", "同人RPG"),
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
            tipCn = "小文件极多的同人 RPG 强烈建议放进容器 C 盘纯英文目录，避免 D 盘 FUSE 读取慢如幻灯片。"
        ),

        // =========================================================================
        // 3. 复古策略 / 老游戏 (RETRO_STRATEGY) — 16 games
        // =========================================================================
        PrismGamePreset(
            id = "san11_pk",
            titleCn = "三国志 11 威力加强版",
            titleEn = "Romance of the Three Kingdoms XI PK",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("三11", "三国志11", "San11", "血色衣冠", "SIRE"),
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
            tipCn = "已预设直触屏、DirectMusic BGM 音频与 CNC-DDraw；若无背景音乐请在运行库中心补齐老游音频包。"
        ),
        PrismGamePreset(
            id = "san10_pk",
            titleCn = "三国志 10 威力加强版",
            titleEn = "Romance of the Three Kingdoms X PK",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("三10", "三国志10", "San10"),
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
            tipCn = "经典 2D 武将扮演，已启用 CNC-DDraw 与 DirectMusic 解决切屏花屏和无音乐问题。"
        ),
        PrismGamePreset(
            id = "heroes3_hota",
            titleCn = "英雄无敌 3（高清版 / 深渊号角）",
            titleEn = "Heroes of Might and Magic III",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("英雄无敌3", "H3", "HotA", "死亡阴影", "HOMM3"),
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
            tipCn = "直触屏点哪走哪、长按查看生物属性（右键）；HD Mod 建议渲染器选 OpenGL 或 GDI。"
        ),
        PrismGamePreset(
            id = "red_alert_2",
            titleCn = "红色警戒 2 / 尤里的复仇",
            titleEn = "Command & Conquer: Red Alert 2",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("红警2", "红警", "尤里", "RA2", "心灵终结", "Mental Omega"),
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
            tipCn = "已绑定 CNC-DDraw 彻底修复菜单黑屏和切图卡顿；若 Mod 自带 ddraw.dll 可按需开启 GPU 代理覆写。"
        ),
        PrismGamePreset(
            id = "warcraft_3",
            titleCn = "魔兽争霸 3：冰封王座",
            titleEn = "Warcraft III: The Frozen Throne",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("魔兽3", "War3", "冰封王座", "DotA", "RPG地图"),
            exeNames = listOf("War3.exe", "Frozen Throne.exe", "Warcraft III.exe"),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "1.10.3",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "zh_CN.UTF-8",
            ffmpegSoftVideo = true,
            recommendedRuntimes = listOf("DX9"),
            tipCn = "1.24e/1.27a 经典版使用 DXVK 1.10.3 帧率最稳；如遇字体方块请确认容器已内置中文字体。"
        ),
        PrismGamePreset(
            id = "starcraft_bw",
            titleCn = "星际争霸：母巢之战",
            titleEn = "StarCraft: Brood War",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("星际1", "星际争霸", "StarCraft", "SC1"),
            exeNames = listOf("StarCraft.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            winComponents = CLASSIC_BGM_WINCOMPONENTS,
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            tipCn = "1.16.1 经典版通过 CNC-DDraw 完美修复调色板花屏，直触屏即可快速点选建造。"
        ),
        PrismGamePreset(
            id = "aoe2_hd",
            titleCn = "帝国时代 2（经典 / HD 版）",
            titleEn = "Age of Empires II",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("帝国2", "帝国时代2", "AoE2", "征服者"),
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
            tipCn = "经典版与 HD 版在 WineD3D + CNC-DDraw 下稳定流畅；决定版（DE）建议改用 3D DXVK 2.3.1。"
        ),
        PrismGamePreset(
            id = "diablo_2_lod",
            titleCn = "暗黑破坏神 2：毁灭之王",
            titleEn = "Diablo II: Lord of Destruction",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("暗黑2", "D2", "Diablo2", "大箱子", "PlugY"),
            exeNames = listOf("Diablo II.exe", "D2SE.exe", "PlugY.exe"),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.DIRECT_TOUCH,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            execArgs = "-w",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            tipCn = "已预设 CNC-DDraw 与窗口化兼容参数，可搭配 PlugY 大箱子补丁流畅刷图。"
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
            tipCn = "策略回合制 30 帧非常省电，直触屏可模拟平板触控版文明 5 的操作手感。"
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
            tipCn = "推荐直接启动 Base/Binaries/Win64Steam/CivilizationVI.exe（DX11）跳过 2K 启动器。"
        ),
        PrismGamePreset(
            id = "pvz_goty",
            titleCn = "植物大战僵尸（年度版 / 杂交版）",
            titleEn = "Plants vs. Zombies",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("植物大战僵尸", "PVZ", "杂交版", "融合版"),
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
            tipCn = "年度版与杂交版均适配直触屏收阳光/种植物；若游戏内开启 3D 加速花屏请关闭 3D 加速选项。"
        ),
        PrismGamePreset(
            id = "taiko5_dx",
            titleCn = "太阁立志传 5",
            titleEn = "Taikou Risshiden V",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("太阁5", "太阁立志传", "Taiko5"),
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
            tipCn = "已预设直触屏与老游戏音频组件，原版与 DX 版均可顺畅游玩。"
        ),
        PrismGamePreset(
            id = "pal_sword",
            titleCn = "仙剑奇侠传（98 / 3 / 4）",
            titleEn = "Chinese Paladin (Sword and Fairy)",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("仙剑", "仙剑3", "仙剑4", "仙剑奇侠传", "PAL4"),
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
            tipCn = "已开启 GBK 中文编码与 Box64 兼容档，防止剧情字幕乱码与老式视频播片黑屏。"
        ),
        PrismGamePreset(
            id = "touhou_shmup",
            titleCn = "东方 Project 正作弹幕",
            titleEn = "Touhou Project",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("东方", "车万", "红魔乡", "妖妖梦", "永夜抄", "风神录", "Touhou"),
            exeNames = listOf("th06.exe", "th07.exe", "th08.exe", "th10.exe", "th11.exe", "th15.exe", "th18.exe"),
            steamAppIds = listOf(745880, 1079160, 1566410),
            screenSize = "1280x720",
            dxwrapper = "wined3d",
            dxvkVersion = "",
            ddrawWrapper = "cnc-ddraw",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "Box64",
            box64Preset = Box64Preset.COMPATIBILITY,
            locale = "ja_JP.UTF-8",
            startupSelection = Container.STARTUP_SELECTION_NORMAL,
            tipCn = "弹幕速度强依赖 60 帧，已锁定 60 FPS；日文原版默认 ja_JP，如打汉化补丁可切 zh_CN。"
        ),
        PrismGamePreset(
            id = "mount_blade_warband",
            titleCn = "骑马与砍杀：战团",
            titleEn = "Mount & Blade: Warband",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("骑砍", "战团", "潘德", "Warband"),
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
            tipCn = "启动配置里建议选 DirectX 9 渲染，关闭阴影与草地密度即可畅玩百人大战场。"
        ),
        PrismGamePreset(
            id = "simcity_4",
            titleCn = "模拟城市 4",
            titleEn = "SimCity 4 Deluxe",
            category = PresetCategory.RETRO_STRATEGY,
            aliases = listOf("模拟城市", "SC4", "SimCity"),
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
            tipCn = "已附加 -CPUCount:1 -intro:off 解决经典多核崩溃与开场动画卡死问题。"
        ),

        // =========================================================================
        // 4. 热门 3D / Steam (POPULAR_3D_STEAM) — 16 games
        // =========================================================================
        PrismGamePreset(
            id = "gta_v",
            titleCn = "侠盗猎车手 5",
            titleEn = "Grand Theft Auto V",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("GTA5", "给她爱5", "洛圣都", "GTAV"),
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
            tipCn = "推荐 720p + DX10/DX11 + 30 帧稳帧，已开启隐藏虚拟化标识提升兼容度；建议 12GB 运存机型游玩。"
        ),
        PrismGamePreset(
            id = "witcher_3",
            titleCn = "巫师 3：狂猎",
            titleEn = "The Witcher 3: Wild Hunt",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("巫师3", "杰洛特", "打桩机", "Witcher3"),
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
            tipCn = "务必指向 bin/x64/witcher3.exe（DX11 版），避免走 DX12 与 REDlauncher 启动器。"
        ),
        PrismGamePreset(
            id = "skyrim_se",
            titleCn = "上古卷轴 5：天际特别版",
            titleEn = "The Elder Scrolls V: Skyrim Special Edition",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("老滚5", "天际", "Skyrim", "少女卷轴"),
            exeNames = listOf("SkyrimSE.exe", "SkyrimSELauncher.exe", "TESV.exe"),
            steamAppIds = listOf(489830, 72850),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 60,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022", "XAudio / DirectX"),
            tipCn = "若进游戏人物对话无声，请到运行库修复中心一键补齐 XAudio / FAudio 与 VC++。"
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
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "游戏内请关闭武器碎片（Weapon Debris）与灵光特效，防止波士顿市区闪退。"
        ),
        PrismGamePreset(
            id = "dark_souls_r",
            titleCn = "黑暗之魂：重制版",
            titleEn = "DARK SOULS: REMASTERED",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑魂1", "魂1", "DSR", "Dark Souls"),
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
            tipCn = "游戏逻辑与 60 帧绑定，骁龙 8 Gen 2/3 可稳跑 720p 60 帧，切勿强行锁 30 帧以免慢动作。"
        ),
        PrismGamePreset(
            id = "dark_souls_3",
            titleCn = "黑暗之魂 3",
            titleEn = "DARK SOULS III",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑魂3", "魂3", "DS3"),
            exeNames = listOf("DarkSoulsIII.exe"),
            steamAppIds = listOf(374320),
            screenSize = "1280x720",
            dxwrapper = "dxvk",
            dxvkVersion = "2.3.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            frameGenRecommended = true,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "720p 低画质在旗舰骁龙上可稳 30+ 帧，配合 WFG 2x 补帧体验顺滑；天玑芯片会自动降回原生 30 帧。"
        ),
        PrismGamePreset(
            id = "sekiro",
            titleCn = "只狼：影逝二度",
            titleEn = "Sekiro: Shadows Die Twice",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("只狼", "打铁", "Sekiro"),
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
            tipCn = "弹反手感对延迟敏感，默认关闭插帧以保持低输入延迟；建议全程外接低延迟手柄。"
        ),
        PrismGamePreset(
            id = "elden_ring",
            titleCn = "艾尔登法环",
            titleEn = "ELDEN RING",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("老头环", "法环", "EldenRing"),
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
            tipCn = "DX12 重度大作，必须以离线模式绕过 EAC 并指向 eldenring.exe；建议骁龙 Turnip + 16GB 运存。"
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
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "RE 引擎优化极佳，优先选 DX11 分支版本（dx11_non-rt）在手机端帧率与画质最均衡。"
        ),
        PrismGamePreset(
            id = "devil_may_cry_5",
            titleCn = "鬼泣 5",
            titleEn = "Devil May Cry 5",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("鬼泣5", "DMC5", "维吉尔"),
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
            tipCn = "修改 dmc5config.ini 中 TargetPlatform=DirectX11 后帧率暴涨，动作连招非常流畅。"
        ),
        PrismGamePreset(
            id = "nier_automata",
            titleCn = "尼尔：机械纪元",
            titleEn = "NieR:Automata",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("尼尔", "2B", "NieR"),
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
            tipCn = "游戏内关闭抗锯齿（开启环境光遮蔽即可）能大幅提升帧数并减少白屏闪烁。"
        ),
        PrismGamePreset(
            id = "persona_5_royal",
            titleCn = "女神异闻录 5 皇家版",
            titleEn = "Persona 5 Royal",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("P5R", "天下第一", "Persona 5"),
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
            tipCn = "风格化 3D 渲染极适合手机屏幕，已开启隐藏虚拟化标识；渲染倍率设为 75%~100% 即可稳帧。"
        ),
        PrismGamePreset(
            id = "cyberpunk_2077",
            titleCn = "赛博朋克 2077",
            titleEn = "Cyberpunk 2077",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("2077", "赛博朋克", "夜之城", "CP2077"),
            exeNames = listOf("Cyberpunk2077.exe"),
            steamAppIds = listOf(1091500),
            screenSize = "960x544",
            dxwrapper = "dxvk+vkd3d",
            dxvkVersion = "2.3.1",
            vkd3dVersion = "2.14.1",
            fpsLimit = 30,
            controlStyle = ControlStyle.GAMEPAD,
            emulator = "FEXCore",
            fexCorePreset = FEXCorePreset.INTERMEDIATE,
            recommendedRuntimes = listOf("VC++ 2015-2022"),
            tipCn = "高压 DX12 测试作，请直接指向 bin/x64/Cyberpunk2077.exe 并在游戏内开启 FSR 性能模式。"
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
            tipCn = "请在系统配置中将图形 API 设为 Vulkan，贴图设为中、其余低，搭配散热背夹稳 30 帧。"
        ),
        PrismGamePreset(
            id = "black_myth_wukong",
            titleCn = "黑神话：悟空",
            titleEn = "Black Myth: Wukong",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("黑悟空", "黑神话", "悟空", "BMW", "Wukong"),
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
            tipCn = "虚幻 5 DX12 重载大作，仅建议旗舰骁龙 + 16GB 运存机型尝试，游戏内超采样设为 FSR 50%。"
        ),
        PrismGamePreset(
            id = "palworld",
            titleCn = "幻兽帕鲁",
            titleEn = "Palworld",
            category = PresetCategory.POPULAR_3D_STEAM,
            aliases = listOf("帕鲁", "打工帕鲁"),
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
            tipCn = "UE5 开放世界较吃运存，建议 12GB+ 内存、960x544 低画质单机游玩，联机易触发后台回收。"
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
     * - Adreno 8xx / SM8750 / SM8735 / 8 Elite / 8s Gen 4 -> SNAPDRAGON_8_ELITE (System wrapper safe)
     * - Adreno 6xx / 7xx -> SNAPDRAGON_TURNIP (Turnip 27)
     * - Mali / Immortalis / Dimensity / Kirin Maleoon / Exynos -> MALI_DIMENSITY (DXVK 1.10.3 + System)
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

        if (ADRENO_8XX_REGEX.containsMatchIn(r) ||
            combined.contains("sm8750") ||
            combined.contains("sm8735") ||
            combined.contains("sm8850") ||
            combined.contains("8 elite") ||
            combined.contains("8s gen 4") ||
            combined.contains("adreno 830") ||
            combined.contains("adreno 825")
        ) {
            return SocTier.SNAPDRAGON_8_ELITE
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
    @JvmOverloads
    fun resolveForSoc(
        preset: PrismGamePreset,
        requestedTier: SocTier,
        detectedTier: SocTier = SocTier.SNAPDRAGON_TURNIP
    ): ResolvedPreset {
        val effective = when {
            requestedTier != SocTier.AUTO -> requestedTier
            detectedTier != SocTier.AUTO -> detectedTier
            else -> SocTier.GENERIC_LOW_END
        }

        val isWineD3dBase = preset.dxwrapper.equals("wined3d", ignoreCase = true)
        var screenSize = preset.screenSize
        var dxwrapper = preset.dxwrapper
        var dxvkVersion = preset.dxvkVersion
        var vkd3dVersion = preset.vkd3dVersion
        var frameGen = preset.frameGenRecommended
        var fpsLimit = preset.fpsLimit
        val driverVersion: String
        val socNote: String

        when (effective) {
            SocTier.SNAPDRAGON_TURNIP -> {
                driverVersion = "turnip27.0.0"
                socNote = "已针对骁龙 Adreno 启用 Turnip 驱动与推荐 DXVK 配置。"
            }
            SocTier.SNAPDRAGON_8_ELITE -> {
                driverVersion = "System"
                frameGen = false
                if (!isWineD3dBase && dxvkVersion.isBlank()) dxvkVersion = "2.3.1"
                socNote = "已针对骁龙 8 Elite / 8s Gen 4 自动选用系统安全驱动，避免旧版 Turnip 闪退。"
            }
            SocTier.MALI_DIMENSITY -> {
                driverVersion = "System"
                frameGen = false
                if (!isWineD3dBase) {
                    dxwrapper = "dxvk"
                    dxvkVersion = "1.10.3"
                    vkd3dVersion = "None"
                }
                if (preset.category == PresetCategory.POPULAR_3D_STEAM) {
                    screenSize = "960x544"
                    fpsLimit = minOf(if (fpsLimit == 0) 30 else fpsLimit, 30)
                }
                socNote = "已针对天玑 / Mali 自动切换系统驱动与 DXVK 1.10.3，并关闭补帧防闪退。"
            }
            SocTier.GENERIC_LOW_END, SocTier.AUTO -> {
                driverVersion = "System"
                frameGen = false
                if (!isWineD3dBase) {
                    dxwrapper = "dxvk"
                    dxvkVersion = "1.10.3"
                    vkd3dVersion = "None"
                }
                if (preset.category == PresetCategory.POPULAR_3D_STEAM) {
                    screenSize = "960x544"
                    fpsLimit = 30
                }
                socNote = "已按通用兼容档降级分辨率与 DXVK 1.10.3，优先保证稳态运行。"
            }
        }

        val combinedEnv = EnvVars(preset.extraEnvVars).apply {
            if (preset.hideVm) put("FEX_HIDEHYPERVISORBIT", "1")
            if (preset.isUnity) put("WINEDEBUG", "-all")
        }

        val safeEnvForPayload = EnvVars().apply {
            if (combinedEnv.has("MESA_GL_VERSION_OVERRIDE")) {
                put("MESA_GL_VERSION_OVERRIDE", combinedEnv.get("MESA_GL_VERSION_OVERRIDE"))
            }
            if (combinedEnv.has("WINEESYNC")) {
                put("WINEESYNC", combinedEnv.get("WINEESYNC"))
            }
        }.toString()

        val payload = PrismConfigPayload(
            version = 1,
            label = preset.titleCn.take(48),
            screenSize = screenSize,
            displayServer = preset.displayServer,
            renderer = preset.renderer,
            presentMode = "fifo",
            filterMode = 0,
            graphicsDriver = "wrapper",
            dxwrapper = dxwrapper,
            frameGenEnabled = frameGen,
            frameGenEngine = "wfg",
            frameGenMultiplier = 2,
            frameGenTargetRate = -1,
            frameGenFlowScale = 70,
            emulator = preset.emulator,
            fexCorePreset = preset.fexCorePreset,
            box64Preset = preset.box64Preset,
            fullscreenStretched = preset.fullscreenStretched,
            audioDriver = preset.audioDriver,
            safeEnvVars = safeEnvForPayload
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
            socAdaptationNote = socNote
        )
    }

    /**
     * Safely applies a resolved game preset to a Shortcut.
     * Reuses PrismConfigCode.applyToShortcut and preserves local game paths, saves,
     * custom installed Turnip drivers (on Turnip SoCs), and existing user launch args/env vars.
     */
    @JvmStatic
    @JvmOverloads
    fun applyPresetToShortcut(
        context: Context?,
        shortcut: Shortcut,
        preset: PrismGamePreset,
        requestedTier: SocTier = SocTier.AUTO,
        detectedTierOverride: SocTier? = null
    ): ResolvedPreset {
        val detected = detectedTierOverride ?: detectDeviceSocTier(context)
        val resolved = resolveForSoc(preset, requestedTier, detected)

        // 1. Apply shared PrismConfigPayload fields cleanly
        PrismConfigCode.applyToShortcut(shortcut, resolved.payload)

        // 2. Apply DX wrapper config (version, framerate cap, VKD3D, CNC-DDraw)
        val rawDx = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig ?: "").orEmpty()
        val dxCfg = KeyValueSet(if (rawDx.contains(",")) rawDx else SAFE_DXWRAPPER_CONFIG_SEED)
        if (!resolved.payload.dxwrapper.equals("wined3d", ignoreCase = true) && resolved.dxvkVersion.isNotBlank()) {
            dxCfg.put("version", resolved.dxvkVersion)
        }
        dxCfg.put("framerate", resolved.fpsLimit.toString())
        dxCfg.put("vkd3dVersion", resolved.vkd3dVersion)
        dxCfg.put("ddrawrapper", resolved.ddrawWrapper)
        dxCfg.put("async", "0")
        dxCfg.put("asyncCache", "0")
        shortcut.putExtra("dxwrapperConfig", dxCfg.toString())

        // 3. Adapt graphicsDriverConfig safely (preserves custom Turnip on Snapdragon Turnip SoCs)
        val rawGfx = shortcut.getExtra("graphicsDriverConfig", shortcut.container.graphicsDriverConfig ?: "")
            .orEmpty()
            .ifBlank { SAFE_GFX_CONFIG_SEED }
        val gfxMap = GraphicsDriverConfigDialog.parseGraphicsDriverConfig(rawGfx)
        val currentVersion = gfxMap["version"].orEmpty().trim()
        val shouldWriteDriverVersion = when (resolved.effectiveSocTier) {
            SocTier.SNAPDRAGON_TURNIP ->
                currentVersion.isEmpty() || currentVersion.equals("System", ignoreCase = true)
            else -> true
        }
        if (shouldWriteDriverVersion) {
            gfxMap["version"] = resolved.driverVersion
        }
        if ((preset.isUnity || preset.category == PresetCategory.POPULAR_3D_STEAM) &&
            (gfxMap["maxDeviceMemory"]?.toIntOrNull() ?: 0) <= 0
        ) {
            gfxMap["maxDeviceMemory"] = "4096"
        }
        shortcut.putExtra("graphicsDriverConfig", GraphicsDriverConfigDialog.toGraphicsDriverConfig(gfxMap))

        // 4. Control style (Direct Touch / Gamepad / Relative Mouse)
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

        // 5. Locale, FFmpeg software video decoding, WinComponents, StartupSelection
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

        // 6. Merge execArgs (deduplicated)
        if (resolved.execArgs.isNotBlank()) {
            var mergedArgs = shortcut.getExtra("execArgs")
            for (token in resolved.execArgs.trim().split(Regex("\\s+"))) {
                mergedArgs = PrismCrashRecovery.appendExecArgIfMissing(mergedArgs, token)
            }
            shortcut.putExtra("execArgs", mergedArgs)
        }

        // 7. Merge extended envVars (e.g. FEX_HIDEHYPERVISORBIT, WINEDEBUG) without dropping existing keys
        if (resolved.extraEnvVars.isNotBlank()) {
            val env = EnvVars(shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty())
            val extra = EnvVars(resolved.extraEnvVars)
            for (key in extra) {
                val value = extra.get(key)
                if (value.isNotBlank()) env.put(key, value)
            }
            shortcut.putExtra("envVars", env.toString())
        }

        shortcut.putExtra("prismPresetId", preset.id)
        shortcut.saveData()
        return resolved
    }

    /**
     * Safely applies a resolved game preset to a Container (preserving drives, paths, saves).
     */
    @JvmStatic
    @JvmOverloads
    fun applyPresetToContainer(
        context: Context?,
        container: Container,
        preset: PrismGamePreset,
        requestedTier: SocTier = SocTier.AUTO,
        detectedTierOverride: SocTier? = null
    ): ResolvedPreset {
        val detected = detectedTierOverride ?: detectDeviceSocTier(context)
        val resolved = resolveForSoc(preset, requestedTier, detected)

        PrismConfigCode.applyToContainer(container, resolved.payload)

        val rawDx = container.dxWrapperConfig.orEmpty()
        val dxCfg = KeyValueSet(if (rawDx.contains(",")) rawDx else SAFE_DXWRAPPER_CONFIG_SEED)
        if (!resolved.payload.dxwrapper.equals("wined3d", ignoreCase = true) && resolved.dxvkVersion.isNotBlank()) {
            dxCfg.put("version", resolved.dxvkVersion)
        }
        dxCfg.put("framerate", resolved.fpsLimit.toString())
        dxCfg.put("vkd3dVersion", resolved.vkd3dVersion)
        dxCfg.put("ddrawrapper", resolved.ddrawWrapper)
        dxCfg.put("async", "0")
        dxCfg.put("asyncCache", "0")
        container.setDXWrapperConfig(dxCfg.toString())

        val rawGfx = container.graphicsDriverConfig.orEmpty().ifBlank { SAFE_GFX_CONFIG_SEED }
        val gfxMap = GraphicsDriverConfigDialog.parseGraphicsDriverConfig(rawGfx)
        val currentVersion = gfxMap["version"].orEmpty().trim()
        val shouldWriteDriverVersion = when (resolved.effectiveSocTier) {
            SocTier.SNAPDRAGON_TURNIP ->
                currentVersion.isEmpty() || currentVersion.equals("System", ignoreCase = true)
            else -> true
        }
        if (shouldWriteDriverVersion) {
            gfxMap["version"] = resolved.driverVersion
        }
        container.setGraphicsDriverConfig(GraphicsDriverConfigDialog.toGraphicsDriverConfig(gfxMap))

        container.putExtra("simTouchScreen", if (preset.controlStyle == ControlStyle.DIRECT_TOUCH) "1" else "0")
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
                if (value.isNotBlank()) env.put(key, value)
            }
            container.setEnvVars(env.toString())
        }
        container.saveData()
        return resolved
    }

    /**
     * Convenience helper for container-level preset import dialogs where the host callback
     * subsequently runs PrismConfigCode.applyToContainer(container, payload).
     */
    @JvmStatic
    fun applyPresetToContainerById(
        context: Context,
        containerId: Int,
        preset: PrismGamePreset,
        requestedTier: SocTier = SocTier.AUTO
    ): ResolvedPreset {
        val detected = detectDeviceSocTier(context)
        val resolved = resolveForSoc(preset, requestedTier, detected)
        if (containerId > 0) {
            runCatching {
                val container = ContainerManager(context).getContainerById(containerId)
                if (container != null) {
                    applyPresetToContainer(context, container, preset, requestedTier, detected)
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

    @JvmStatic
    @JvmOverloads
    fun matchPresets(
        gameTitle: String?,
        exePath: String?,
        steamAppId: Int? = null,
        catalog: List<PrismGamePreset> = getCatalog()
    ): List<PresetMatch> {
        val cleanTitle = gameTitle?.trim().orEmpty()
        val normTitle = normalizeKey(cleanTitle)
        val cleanPath = exePath?.trim()?.trim('"')?.trim('\'').orEmpty().replace('\\', '/')
        val segments = cleanPath.split('/').filter { it.isNotBlank() }
        val exeFileName = segments.lastOrNull()?.lowercase(Locale.ROOT).orEmpty()
        val exeStem = exeFileName.removeSuffix(".exe")
        val folderNames = segments.dropLast(1).map { normalizeKey(it) }.filter { it.length >= 2 }

        val matches = ArrayList<PresetMatch>()
        for (preset in catalog) {
            var bestScore = 0
            var bestReason: MatchReason? = null

            // 1. Exact Steam AppID match
            if (steamAppId != null && steamAppId > 0 && steamAppId in preset.steamAppIds) {
                bestScore = 1000
                bestReason = MatchReason.STEAM_APP_ID
            }

            // 2. Exact .exe filename match (skip overly generic "game.exe" / "launcher.exe" unless title also fits)
            if (bestScore < 900 && exeFileName.isNotEmpty()) {
                val isGenericExe = exeFileName == "game.exe" || exeFileName == "launcher.exe"
                val exactExe = preset.exeNames.any { it.equals(exeFileName, ignoreCase = true) }
                if (exactExe && !isGenericExe) {
                    bestScore = 900
                    bestReason = MatchReason.EXE_NAME
                } else if (exactExe && isGenericExe && normTitle.isNotEmpty()) {
                    val titleMatches = listOf(preset.titleCn, preset.titleEn).plus(preset.aliases)
                        .map(::normalizeKey)
                        .any { it.length >= 2 && (normTitle.contains(it) || it.contains(normTitle)) }
                    if (titleMatches) {
                        bestScore = 880
                        bestReason = MatchReason.EXE_NAME
                    }
                }
            }

            // 3. Exact normalized Chinese/English title or alias match
            val allNames = buildList {
                add(preset.titleCn)
                add(preset.titleEn)
                addAll(preset.aliases)
            }.map(::normalizeKey).filter { it.length >= 2 }

            if (bestScore < 800 && normTitle.length >= 2) {
                if (allNames.any { it == normTitle }) {
                    bestScore = 800
                    bestReason = MatchReason.TITLE_EXACT
                }
            }

            // 4. Folder name match against title / aliases / exe stems
            if (bestScore < 650 && folderNames.isNotEmpty()) {
                val exeStems = preset.exeNames
                    .map { normalizeKey(it.removeSuffix(".exe")) }
                    .filter { it.length >= 3 && it != "game" && it != "launcher" }
                val folderHit = folderNames.any { folder ->
                    allNames.any { name -> name.length >= 2 && (folder == name || folder.contains(name)) } ||
                        exeStems.any { stem -> folder == stem || folder.contains(stem) }
                }
                if (folderHit) {
                    bestScore = 650
                    bestReason = MatchReason.FOLDER_NAME
                }
            }

            // 5. Fuzzy partial match on title / exe stem
            if (bestScore < 500 && (normTitle.length >= 2 || exeStem.length >= 3)) {
                val titleContainsPreset = normTitle.length >= 2 && allNames.any { name ->
                    name.length >= 2 && (normTitle.contains(name) || name.contains(normTitle))
                }
                val stemHit = exeStem.length >= 3 && exeStem != "game" && exeStem != "launcher" &&
                    preset.exeNames.any { normalizeKey(it.removeSuffix(".exe")) == normalizeKey(exeStem) }
                if (titleContainsPreset || stemHit) {
                    bestScore = if (stemHit) 560 else 480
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
                    tipCn = tipCn
                )
            )
        }
        return result
    }

    /**
     * Optional online catalog refresh routed through GitHubMirrorManager with silent fallback
     * to the built-in offline catalog when offline or unreachable.
     */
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
        return NORMALIZE_REGEX.replace(text.trim().lowercase(Locale.ROOT), "")
    }
}

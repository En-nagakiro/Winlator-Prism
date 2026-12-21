package com.winlator.cmod.core.model

import com.winlator.cmod.core.AudioOutputSettings
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.xserver.ScreenInfo

enum class DisplayServer(val wireValue: String) {
    NATIVE_X11("native"),
    JAVA_LEGACY("java");

    companion object {
        @JvmStatic
        fun fromWire(value: String?): DisplayServer =
            if ("java".equals(value?.trim(), ignoreCase = true)) JAVA_LEGACY else NATIVE_X11
    }
}

enum class RendererBackend {
    VULKAN,
    EGL,
    DISPLAYX;

    companion object {
        @JvmStatic
        fun fromFlags(useDisplayX: Boolean, rendererNative: Boolean): RendererBackend = when {
            useDisplayX -> DISPLAYX
            rendererNative -> EGL
            else -> VULKAN
        }
    }
}

enum class SurfaceFormat(val wireValue: String) {
    BGRA8("bgra8"),
    RGBA8("rgba8");

    companion object {
        @JvmStatic
        fun fromWire(value: String?, fallback: SurfaceFormat = BGRA8): SurfaceFormat {
            if (value.isNullOrBlank()) return fallback
            return if ("bgra8".equals(value.trim(), ignoreCase = true)) BGRA8 else RGBA8
        }
    }
}

data class FrameGenConfig(
    val engine: String = "wfg",
    val enabled: Boolean = false,
    val multiplier: Int = 2,
    val targetRate: Int = -1,
    val flowScale: Int = 70,
)

data class DisplayConfig(
    val screenSize: ScreenInfo = ScreenInfo("1280x720"),
    val displayServer: DisplayServer = DisplayServer.NATIVE_X11,
    val rendererBackend: RendererBackend = RendererBackend.VULKAN,
    val rendererNative: Boolean = false,
    val useDisplayX: Boolean = false,
    val surfaceFormat: SurfaceFormat = SurfaceFormat.BGRA8,
    val presentMode: String = "fifo",
    val rendererDriverId: String = "system",
    val filterMode: Int = 0,
    val swapRB: Boolean = false,
    val fullscreenStretched: Boolean = false,
    val simTouchScreen: Boolean = false,
    val trueDisplayX: Boolean = false,
    val displayXPerformanceMode: Boolean = true,
    val displayXPresentAtRefreshRate: Boolean = false,
    val displayXPresentMode: String = "auto",
    val displayXDynamicRange: String = "sdr",
    val displayXPrecisePresentation: Boolean = false,
    val frameGen: FrameGenConfig = FrameGenConfig(),
    val postFxMode: Int = 0,
    val colorMode: Int = 0,
    val sharpness: Int = 50,
    val fpsLimit: Int = 0,
    val fpsLimiterEnabled: Boolean? = null,
    val fpsPreset: Int = 0,
    val hudMode: Int = 0,
    val showFPS: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DisplayConfig) return false
        return screenSize.width == other.screenSize.width &&
            screenSize.height == other.screenSize.height &&
            displayServer == other.displayServer &&
            rendererBackend == other.rendererBackend &&
            rendererNative == other.rendererNative &&
            useDisplayX == other.useDisplayX &&
            surfaceFormat == other.surfaceFormat &&
            presentMode == other.presentMode &&
            rendererDriverId == other.rendererDriverId &&
            filterMode == other.filterMode &&
            swapRB == other.swapRB &&
            fullscreenStretched == other.fullscreenStretched &&
            simTouchScreen == other.simTouchScreen &&
            trueDisplayX == other.trueDisplayX &&
            displayXPerformanceMode == other.displayXPerformanceMode &&
            displayXPresentAtRefreshRate == other.displayXPresentAtRefreshRate &&
            displayXPresentMode == other.displayXPresentMode &&
            displayXDynamicRange == other.displayXDynamicRange &&
            displayXPrecisePresentation == other.displayXPrecisePresentation &&
            frameGen == other.frameGen &&
            postFxMode == other.postFxMode &&
            colorMode == other.colorMode &&
            sharpness == other.sharpness &&
            fpsLimit == other.fpsLimit &&
            fpsLimiterEnabled == other.fpsLimiterEnabled &&
            fpsPreset == other.fpsPreset &&
            hudMode == other.hudMode &&
            showFPS == other.showFPS
    }

    override fun hashCode(): Int {
        var result = screenSize.width.toInt()
        result = 31 * result + screenSize.height.toInt()
        result = 31 * result + displayServer.hashCode()
        result = 31 * result + rendererBackend.hashCode()
        result = 31 * result + rendererNative.hashCode()
        result = 31 * result + useDisplayX.hashCode()
        result = 31 * result + surfaceFormat.hashCode()
        result = 31 * result + presentMode.hashCode()
        result = 31 * result + rendererDriverId.hashCode()
        result = 31 * result + filterMode
        result = 31 * result + swapRB.hashCode()
        result = 31 * result + fullscreenStretched.hashCode()
        result = 31 * result + simTouchScreen.hashCode()
        result = 31 * result + trueDisplayX.hashCode()
        result = 31 * result + displayXPerformanceMode.hashCode()
        result = 31 * result + displayXPresentAtRefreshRate.hashCode()
        result = 31 * result + displayXPresentMode.hashCode()
        result = 31 * result + displayXDynamicRange.hashCode()
        result = 31 * result + displayXPrecisePresentation.hashCode()
        result = 31 * result + frameGen.hashCode()
        result = 31 * result + postFxMode
        result = 31 * result + colorMode
        result = 31 * result + sharpness
        result = 31 * result + fpsLimit
        result = 31 * result + (fpsLimiterEnabled?.hashCode() ?: 0)
        result = 31 * result + fpsPreset
        result = 31 * result + hudMode
        result = 31 * result + showFPS.hashCode()
        return result
    }

    companion object {
        @JvmStatic
        fun normalizeDisplayXPresentMode(value: String?): String = when {
            "fifo".equals(value?.trim(), ignoreCase = true) -> "fifo"
            "mailbox".equals(value?.trim(), ignoreCase = true) -> "mailbox"
            else -> "auto"
        }

        @JvmStatic
        fun normalizeDynamicRange(value: String?): String =
            if ("hdr".equals(value?.trim(), ignoreCase = true)) "hdr" else "sdr"
    }
}

data class GraphicsConfig(
    val driver: String = DEFAULT_DRIVER,
    val vulkanVersion: String = "1.3",
    val version: String = "",
    val blacklistedExtensions: String = "",
    val maxDeviceMemoryMb: Int = 0,
    val presentMode: String = "mailbox",
    val syncFrame: Boolean = false,
    val disablePresentWait: Boolean = false,
    val resourceType: String = "auto",
    val bcnEmulation: String = "auto",
    val bcnEmulationType: String = "compute",
    val bcnEmulationCache: Boolean = false,
    val gpuName: String = "Device",
    val freedrenoVersion: String = "Bundled",
    val extraParams: Map<String, String> = emptyMap(),
) {
    companion object {
        const val DEFAULT_DRIVER = "wrapper"

        @JvmStatic
        fun normalizeLegacyDriver(driver: String?): String {
            if (driver.isNullOrBlank()) return DEFAULT_DRIVER
            return when (driver.trim()) {
                "wrapper", "turnip-zink", "turnip", "llvmpipe" -> DEFAULT_DRIVER
                else -> driver.trim()
            }
        }
    }
}

data class DxWrapperConfig(
    val wrapper: String = DEFAULT_WRAPPER,
    val dxvkVersion: String = DEFAULT_DXVK_VERSION,
    val vkd3dVersion: String = DEFAULT_VKD3D_VERSION,
    val vkd3dFeatureLevel: String = "12_1",
    val ddrawWrapper: String = "none",
    val framerate: Int = 60,
    val maxFrameLatency: Int = 0,
    val async: Boolean = false,
    val asyncCache: Boolean = false,
    val csmt: Int = 3,
    val gpuName: String = "NVIDIA GeForce GTX 480",
    val videoMemorySizeMb: Int = 2048,
    val strictShaderMath: Boolean = true,
    val offscreenRenderingMode: String = "fbo",
    val wineD3dRenderer: String = "gl",
    val extraParams: Map<String, String> = emptyMap(),
) {
    companion object {
        const val DEFAULT_WRAPPER = "dxvk+vkd3d"
        const val DEFAULT_DXVK_VERSION = "3.2.1"
        const val DEFAULT_VKD3D_VERSION = "None"

        @JvmStatic
        fun normalizeLegacyWrapper(wrapper: String?): String {
            if (wrapper.isNullOrBlank()) return DEFAULT_WRAPPER
            val trimmed = wrapper.trim()
            return if (trimmed == "original-wined3d") DEFAULT_WRAPPER else trimmed
        }
    }
}

data class EmulatorConfig(
    val emulator: String = DEFAULT_EMULATOR,
    /** Empty string means runtime-resolved (`DefaultVersion.WOWBOX64` on ARM64EC, `DefaultVersion.BOX64` otherwise). */
    val box64Version: String = "",
    val box64Preset: String = "COMPATIBILITY",
    val fexcoreVersion: String = DEFAULT_FEXCORE_VERSION,
    val fexcorePreset: String = "INTERMEDIATE",
    val forceSsbs: Boolean = true,
    val cpuList: String = "",
    val cpuListWoW64: String = "",
    val syncCpuTopology: Boolean = false,
) {
    companion object {
        const val DEFAULT_EMULATOR = "FEXCore"
        const val DEFAULT_BOX64_VERSION = "0.4.5"
        const val DEFAULT_WOWBOX64_VERSION = "0.4.2"
        const val DEFAULT_FEXCORE_VERSION = "2612.1"
    }
}

data class AudioConfig(
    val driver: String = DEFAULT_DRIVER,
    val alsaAudioApi: String = AudioOutputSettings.AUTO,
    val alsaBufferSize: String = AudioOutputSettings.AUTO,
    val pulseLatencyMs: String = AudioOutputSettings.AUTO,
    val midiSoundFont: String = "",
) {
    companion object {
        const val DEFAULT_DRIVER = "alsa-oboe"
        const val PULSE_DRIVER = "pulse-audio-gn"

        @JvmStatic
        fun normalizeDriver(driver: String?): String {
            if (driver.isNullOrBlank()) return DEFAULT_DRIVER
            val id = driver.trim().lowercase().replace(Regex("[^a-z0-9-]+"), "-")
            return when (id) {
                "pulseaudio", "pulse-audio", "pulse-audio-gn" -> PULSE_DRIVER
                else -> DEFAULT_DRIVER
            }
        }
    }
}

data class VideoConfig(
    val builtinDecoder: String = DEFAULT_DECODER,
    val softwareDecoding: Boolean = false,
) {
    companion object {
        const val DEFAULT_DECODER = "gstreamer"

        @JvmStatic
        fun normalizeDecoder(value: String?): String =
            if ("ffmpeg".equals(value?.trim(), ignoreCase = true)
                || "winedmo".equals(value?.trim(), ignoreCase = true)
            ) "ffmpeg" else DEFAULT_DECODER
    }
}

data class InputConfig(
    val inputType: Int = 4,
    val exclusiveXInput: Boolean = true,
    val primaryController: Int? = null,
    val controllerMapping: String? = null,
    val mouseWarpOverride: String? = null,
)

data class WineConfig(
    val wineVersion: String = MAIN_WINE_VERSION,
    val startupSelection: Byte = STARTUP_SELECTION_ESSENTIAL,
    val lcAll: String = "",
    val desktopTheme: String = DEFAULT_DESKTOP_THEME,
) {
    companion object {
        const val MAIN_WINE_VERSION = "proton-11.0-7-arm64ec"
        const val STARTUP_SELECTION_NORMAL: Byte = 0
        const val STARTUP_SELECTION_ESSENTIAL: Byte = 1
        const val STARTUP_SELECTION_AGGRESSIVE: Byte = 2
        const val DEFAULT_DESKTOP_THEME = "LIGHT,IMAGE,#0277bd"
    }
}

data class DriveMapping(
    val letter: Char,
    val path: String,
) {
    companion object {
        @JvmStatic
        fun parseAll(drives: String?): List<DriveMapping> {
            if (drives.isNullOrEmpty()) return emptyList()
            val result = ArrayList<DriveMapping>()
            var colon = drives.indexOf(':')
            while (colon != -1) {
                val nextColon = drives.indexOf(':', colon + 1)
                if (colon > 0) {
                    val letter = drives[colon - 1]
                    val pathEnd = if (nextColon != -1) (nextColon - 1).coerceAtLeast(colon + 1) else drives.length
                    val path = drives.substring(colon + 1, pathEnd)
                    if (letter.isLetter()) {
                        result.add(DriveMapping(letter.uppercaseChar(), path))
                    }
                }
                colon = nextColon
            }
            return result
        }

        @JvmStatic
        fun formatAll(drives: List<DriveMapping>): String =
            drives.joinToString(separator = "") { "${it.letter.uppercaseChar()}:${it.path}" }
    }
}

data class ContainerConfig(
    val id: Int,
    val name: String = "Container-$id",
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val display: DisplayConfig = DisplayConfig(),
    val graphics: GraphicsConfig = GraphicsConfig(),
    val dxWrapper: DxWrapperConfig = DxWrapperConfig(),
    val emulator: EmulatorConfig = EmulatorConfig(),
    val audio: AudioConfig = AudioConfig(),
    val video: VideoConfig = VideoConfig(),
    val input: InputConfig = InputConfig(),
    val wine: WineConfig = WineConfig(),
    val drives: List<DriveMapping> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val winComponents: Map<String, Boolean> = DEFAULT_WIN_COMPONENTS,
    val unknownExtras: Map<String, String> = emptyMap(),
    val unknownTopLevel: Map<String, String> = emptyMap(),
) {
    /**
     * Space-aware environment variable check (fixes legacy Container.hasEnvVar comma-split bug).
     * Accepts either a bare variable name ("WINEESYNC") or a key=value pair ("WINEESYNC=1").
     */
    fun hasEnvVar(keyOrKeyValue: String): Boolean {
        val needle = keyOrKeyValue.trim()
        if (needle.isEmpty()) return false
        val eq = needle.indexOf('=')
        return if (eq > 0) {
            val targetKey = needle.substring(0, eq).trim()
            val targetVal = needle.substring(eq + 1).trim()
            env.entries.any { (k, v) ->
                k.equals(targetKey, ignoreCase = true) && v.trim().equals(targetVal, ignoreCase = true)
            }
        } else {
            env.keys.any { it.equals(needle, ignoreCase = true) }
        }
    }

    fun toEnvVars(): EnvVars = EnvVars(env)

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2

        @JvmField
        val DEFAULT_WIN_COMPONENTS: Map<String, Boolean> = linkedMapOf(
            "direct3d" to true,
            "directsound" to false,
            "directmusic" to false,
            "directshow" to false,
            "directplay" to false,
            "xaudio" to false,
            "vcrun2010" to true,
        )
    }
}

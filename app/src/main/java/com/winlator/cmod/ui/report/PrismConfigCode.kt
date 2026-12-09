package com.winlator.cmod.ui.report

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Base64
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.ui.uiStr
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater
import java.util.zip.Inflater

data class PrismConfigPayload(
    val version: Int = 1,
    val label: String = "",
    val screenSize: String = "1280x720",
    val displayServer: String = "native",
    val renderer: String = "Vulkan",
    val presentMode: String = "fifo",
    val filterMode: Int = 0,
    val graphicsDriver: String = "wrapper",
    val dxwrapper: String = "dxvk",
    val frameGenEnabled: Boolean = false,
    val frameGenEngine: String = "wfg",
    val frameGenMultiplier: Int = 2,
    val frameGenTargetRate: Int = -1,
    val frameGenFlowScale: Int = 70,
    val emulator: String = "FEXCore",
    val fexCorePreset: String = "",
    val box64Preset: String = "",
    val fullscreenStretched: Boolean = false,
    val audioDriver: String = "alsa",
    val safeEnvVars: String = "",
    val controlsProfileKey: String = "",
    val applyGraphicsDriver: Boolean = true,
    val applyPresentMode: Boolean = true,
    val applyFilterMode: Boolean = true,
    val applyFrameGenEnabled: Boolean = true,
    val applyFrameGenParams: Boolean = true,
    val applyFullscreenStretched: Boolean = true,
    val applyAudioDriver: Boolean = true
) {
    fun summaryRows(): List<Pair<String, String>> {
        val displayLabel = if (displayServer == "native") "X++" else "X11"
        val fgLabel = if (frameGenEnabled) {
            val eng = if (frameGenEngine.equals("lsfg", true)) "LSFG" else "WFG"
            if (frameGenTargetRate > 0) "$eng · ${frameGenTargetRate} FPS"
            else "$eng · ${frameGenMultiplier}x"
        } else {
            uiStr(R.string.prism_config_fg_off)
        }
        val presetLabel = buildString {
            append(emulator.ifBlank { "FEXCore" })
            val p = if (emulator.equals("Box64", true)) box64Preset else fexCorePreset
            if (p.isNotBlank()) append(" · ").append(p)
        }
        return listOf(
            uiStr(R.string.prism_config_row_res) to screenSize.replace("x", "×"),
            uiStr(R.string.prism_config_row_render) to "$displayLabel · $renderer",
            uiStr(R.string.prism_config_row_fg) to fgLabel,
            uiStr(R.string.prism_config_row_driver) to graphicsDriver.ifBlank { "保留当前驱动" },
            uiStr(R.string.prism_config_row_dx) to dxwrapper.uppercase(),
            uiStr(R.string.prism_config_row_emu) to presetLabel
        )
    }
}

object PrismConfigCode {
    private const val PREFIX = "PRISM1:"
    private val TOKEN_REGEX = Regex("""PRISM1:[A-Za-z0-9_-]{12,}""")
    private val SAFE_ENV_KEYS = setOf(
        "TU_DEBUG",
        "TU_AUTOTUNE_ALGO",
        "FD_MESA_DEBUG",
        "MESA_GL_VERSION_OVERRIDE",
        "MESA_GLSL_VERSION_OVERRIDE",
        "ZINK_DESCRIPTORS",
        "ZINK_DEBUG",
        "WINEESYNC",
        "WINEFSYNC",
        "WINE_FAST_YIELD",
        "WINE_LARGE_ADDRESS_AWARE",
        "WINE_USE_DMO",
        "WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER",
        "WINEDLLOVERRIDES",
        "DXVK_CONFIG",
        "DXVK_ASYNC",
        "DXVK_GPLASYNCCACHE",
        "VKD3D_CONFIG",
        "VKD3D_SHADER_MODEL",
        "WRAPPER_MAX_IMAGE_COUNT",
        "mesa_glthread",
        "FEX_TSOENABLED",
        "FEX_HALFBARRIERTSOENABLED",
        "FEX_VECTORTSOENABLED",
        "FEX_MEMCPYSETTSOENABLED",
        "FEX_VOLATILEMETADATA",
        "FEX_MULTIBLOCK",
        "FEX_X87REDUCEDPRECISION",
        "FEX_MONOHACKS",
        "FEX_SMCCHECKS",
        "FEX_DYNAMICL1CACHE",
        "FEX_DISABLEL2CACHE",
        "FEX_MAXINST",
        "FEX_HOSTFEATURES",
        "FEX_SMALLTSCSCALE",
        "FEX_HIDEHYPERVISORBIT",
        "BOX64_DYNAREC_STRONGMEM",
        "BOX64_DYNAREC_BIGBLOCK",
        "BOX64_DYNAREC_SAFEFLAGS",
        "BOX64_DYNAREC_FASTNAN",
        "BOX64_DYNAREC_FASTROUND",
        "BOX64_DYNAREC_X87DOUBLE",
        "BOX64_DYNAREC_FORWARD",
        "BOX64_DYNAREC_CALLRET",
        "BOX64_AVX"
    )

    @JvmStatic
    fun encodeFromContainer(container: Container, label: String? = null): String {
        val renderer = when {
            container.getUseDisplayX() -> "DisplayX"
            container.isRendererNative() -> "EGL"
            else -> "Vulkan"
        }
        val payload = PrismConfigPayload(
            version = 1,
            label = (label ?: container.name).orEmpty().take(48),
            screenSize = container.screenSize.ifBlank { "1280x720" },
            displayServer = container.getExtra("displayServer", "native"),
            renderer = renderer,
            presentMode = container.rendererPresentMode.ifBlank { "fifo" },
            filterMode = container.rendererFilterMode,
            graphicsDriver = container.graphicsDriver.ifBlank { "wrapper" },
            dxwrapper = container.dxWrapper.ifBlank { "dxvk" },
            frameGenEnabled = container.getExtra("frameGen", "0") == "1",
            frameGenEngine = if (container.getExtra("frameGenEngine", "wfg").equals("lsfg", true)) "lsfg" else "wfg",
            frameGenMultiplier = container.getExtra("frameGenMultiplier", "2").toIntOrNull()?.coerceIn(2, 4) ?: 2,
            frameGenTargetRate = container.getExtra("frameGenTargetRate", "-1").toIntOrNull()?.coerceAtLeast(-1) ?: -1,
            frameGenFlowScale = container.getExtra("frameGenFlowScale", "70").toIntOrNull()?.coerceIn(25, 100) ?: 70,
            emulator = container.emulator.ifBlank { "FEXCore" },
            fexCorePreset = container.fexCorePreset.orEmpty(),
            box64Preset = container.box64Preset.orEmpty(),
            fullscreenStretched = container.isFullscreenStretched(),
            audioDriver = container.audioDriver.ifBlank { "alsa" },
            safeEnvVars = filterSafeEnvVars(container.envVars)
        )
        return encode(payload)
    }

    @JvmStatic
    fun encodeFromShortcut(shortcut: Shortcut): String {
        val c = shortcut.container
        val renderer = when {
            shortcut.getUseDisplayX() -> "DisplayX"
            shortcut.getRendererNative() -> "EGL"
            else -> "Vulkan"
        }
        val envStr = shortcut.getExtra("envVars", c.envVars)
        val payload = PrismConfigPayload(
            version = 1,
            label = shortcut.name.orEmpty().take(48),
            screenSize = shortcut.getExtra("screenSize", c.screenSize).ifBlank { "1280x720" },
            displayServer = shortcut.getExtra("displayServer", c.getExtra("displayServer", "native")),
            renderer = renderer,
            presentMode = shortcut.getRendererPresentMode().ifBlank { "fifo" },
            filterMode = shortcut.getRendererFilterMode(),
            graphicsDriver = shortcut.getExtra("graphicsDriver", c.graphicsDriver).ifBlank { "wrapper" },
            dxwrapper = shortcut.getExtra("dxwrapper", c.dxWrapper).ifBlank { "dxvk" },
            frameGenEnabled = shortcut.getExtra("frameGen", c.getExtra("frameGen", "0")) == "1",
            frameGenEngine = if (shortcut.getExtra("frameGenEngine", c.getExtra("frameGenEngine", "wfg")).equals("lsfg", true)) "lsfg" else "wfg",
            frameGenMultiplier = shortcut.getExtra("frameGenMultiplier", c.getExtra("frameGenMultiplier", "2")).toIntOrNull()?.coerceIn(2, 4) ?: 2,
            frameGenTargetRate = shortcut.getExtra("frameGenTargetRate", c.getExtra("frameGenTargetRate", "-1")).toIntOrNull()?.coerceAtLeast(-1) ?: -1,
            frameGenFlowScale = shortcut.getExtra("frameGenFlowScale", c.getExtra("frameGenFlowScale", "70")).toIntOrNull()?.coerceIn(25, 100) ?: 70,
            emulator = shortcut.getExtra("emulator", c.emulator).ifBlank { "FEXCore" },
            fexCorePreset = shortcut.getExtra("fexcorePreset", c.fexCorePreset).orEmpty(),
            box64Preset = shortcut.getExtra("box64Preset", c.box64Preset).orEmpty(),
            fullscreenStretched = shortcut.getExtra("fullscreenStretched", if (c.isFullscreenStretched()) "1" else "0") == "1",
            audioDriver = shortcut.getAudioDriver().ifBlank { "alsa" },
            safeEnvVars = filterSafeEnvVars(envStr),
            controlsProfileKey = shortcut.getExtra("prismControlsProfileKey", "").trim()
        )
        return encode(payload)
    }

    fun encode(p: PrismConfigPayload): String {
        val json = JSONObject().apply {
            put("v", p.version)
            if (p.label.isNotBlank()) put("n", p.label)
            put("s", p.screenSize)
            put("ds", p.displayServer)
            put("r", p.renderer)
            if (p.presentMode != "fifo" && p.presentMode.isNotBlank()) put("pm", p.presentMode)
            if (p.filterMode > 0) put("fm", p.filterMode)
            if (p.graphicsDriver.isNotBlank()) put("gd", p.graphicsDriver)
            put("dx", p.dxwrapper)
            put("fg", if (p.frameGenEnabled) 1 else 0)
            put("fge", p.frameGenEngine)
            if (p.frameGenMultiplier != 2) put("fgm", p.frameGenMultiplier)
            if (p.frameGenTargetRate != -1) put("fgt", p.frameGenTargetRate)
            if (p.frameGenFlowScale != 70) put("fgq", p.frameGenFlowScale)
            put("em", p.emulator)
            if (p.fexCorePreset.isNotBlank()) put("fp", p.fexCorePreset)
            if (p.box64Preset.isNotBlank()) put("bp", p.box64Preset)
            if (p.fullscreenStretched) put("fs", 1)
            if (p.audioDriver != "alsa" && p.audioDriver.isNotBlank()) put("ad", p.audioDriver)
            if (p.safeEnvVars.isNotBlank()) put("env", p.safeEnvVars)
            if (p.controlsProfileKey.isNotBlank()) put("cpk", p.controlsProfileKey)
        }
        val raw = json.toString().toByteArray(StandardCharsets.UTF_8)
        val compressed = deflate(raw)
        val b64 = Base64.encodeToString(compressed, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return PREFIX + b64
    }

    @JvmStatic
    fun extractToken(rawInput: String?): String? {
        if (rawInput.isNullOrBlank()) return null
        return TOKEN_REGEX.find(rawInput.trim())?.value
    }

    @JvmStatic
    fun decode(rawInput: String?): PrismConfigPayload? {
        val token = extractToken(rawInput) ?: return null
        return runCatching {
            val encoded = token.removePrefix(PREFIX)
            val compressed = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP)
            val raw = inflate(compressed)
            val json = JSONObject(String(raw, StandardCharsets.UTF_8))
            val version = json.optInt("v", 0)
            if (version !in 1..2) return null
            val screen = json.optString("s", "1280x720").takeIf { it.matches(Regex("""\d{3,4}x\d{3,4}""")) } ?: "1280x720"
            val displayServer = if (json.optString("ds", "native") == "java") "java" else "native"
            val renderer = when (json.optString("r", "Vulkan")) {
                "DisplayX" -> "DisplayX"
                "EGL" -> "EGL"
                else -> "Vulkan"
            }
            val fgEngine = if (json.optString("fge", "wfg").equals("lsfg", true)) "lsfg" else "wfg"
            PrismConfigPayload(
                version = version,
                label = json.optString("n", "").take(60),
                screenSize = screen,
                displayServer = displayServer,
                renderer = renderer,
                presentMode = json.optString("pm", "fifo").ifBlank { "fifo" },
                filterMode = json.optInt("fm", 0).coerceIn(0, 5),
                graphicsDriver = json.optString("gd", "wrapper").ifBlank { "wrapper" },
                dxwrapper = json.optString("dx", "dxvk").ifBlank { "dxvk" },
                frameGenEnabled = json.optInt("fg", 0) == 1,
                frameGenEngine = fgEngine,
                frameGenMultiplier = json.optInt("fgm", 2).coerceIn(2, 4),
                frameGenTargetRate = json.optInt("fgt", -1).coerceAtLeast(-1),
                frameGenFlowScale = json.optInt("fgq", 70).coerceIn(25, 100),
                emulator = if (json.optString("em", "FEXCore").equals("Box64", true)) "Box64" else "FEXCore",
                fexCorePreset = json.optString("fp", ""),
                box64Preset = json.optString("bp", ""),
                fullscreenStretched = json.optInt("fs", 0) == 1,
                audioDriver = json.optString("ad", "alsa").ifBlank { "alsa" },
                safeEnvVars = filterSafeEnvVars(json.optString("env", "")),
                controlsProfileKey = json.optString("cpk", "").trim().take(48)
            )
        }.getOrNull()
    }

    @JvmStatic
    @JvmOverloads
    fun applyToContainer(container: Container, p: PrismConfigPayload, save: Boolean = true) {
        container.setScreenSize(p.screenSize)
        container.putExtra("displayServer", p.displayServer)
        container.setUseDisplayX(p.renderer == "DisplayX")
        container.setRendererNative(p.renderer == "EGL")
        if (p.applyPresentMode && p.presentMode.isNotBlank()) {
            container.setRendererPresentMode(p.presentMode)
        }
        if (p.applyFilterMode && p.filterMode >= 0) {
            container.setRendererFilterMode(p.filterMode)
        }
        if (p.applyGraphicsDriver && p.graphicsDriver.isNotBlank()) {
            container.setGraphicsDriver(p.graphicsDriver)
        } else if (container.graphicsDriver.isNullOrBlank()) {
            container.setGraphicsDriver(p.graphicsDriver.ifBlank { "wrapper" })
        }
        container.setDXWrapper(p.dxwrapper)
        if (p.applyFrameGenEnabled) {
            container.putExtra("frameGen", if (p.frameGenEnabled) "1" else "0")
        }
        if (p.applyFrameGenParams) {
            container.putExtra("frameGenEngine", p.frameGenEngine)
            container.putExtra("frameGenMultiplier", p.frameGenMultiplier.toString())
            container.putExtra("frameGenTargetRate", p.frameGenTargetRate.toString())
            container.putExtra("frameGenFlowScale", p.frameGenFlowScale.toString())
        }
        container.setEmulator(p.emulator)
        if (p.fexCorePreset.isNotBlank()) container.setFEXCorePreset(p.fexCorePreset)
        if (p.box64Preset.isNotBlank()) container.setBox64Preset(p.box64Preset)
        if (p.applyFullscreenStretched) {
            container.setFullscreenStretched(p.fullscreenStretched)
        }
        if (p.applyAudioDriver && p.audioDriver.isNotBlank()) {
            container.setAudioDriver(p.audioDriver)
        }
        if (p.safeEnvVars.isNotBlank()) {
            val merged = EnvVars(container.envVars)
            val incoming = EnvVars(p.safeEnvVars)
            for (key in incoming) {
                if (key in SAFE_ENV_KEYS) {
                    putMergedEnvVar(merged, key, incoming.get(key))
                }
            }
            container.setEnvVars(merged.toString())
        }
        if (save) container.saveData()
    }

    @JvmStatic
    @JvmOverloads
    fun applyToShortcut(shortcut: Shortcut, p: PrismConfigPayload, save: Boolean = true) {
        shortcut.putExtra("screenSize", p.screenSize)
        shortcut.putExtra("displayServer", p.displayServer)
        shortcut.setUseDisplayX(p.renderer == "DisplayX")
        shortcut.setRendererNative(p.renderer == "EGL")
        if (p.applyPresentMode && p.presentMode.isNotBlank()) {
            shortcut.setRendererPresentMode(p.presentMode)
        }
        if (p.applyFilterMode && p.filterMode >= 0) {
            shortcut.setRendererFilterMode(p.filterMode)
        }
        val existingDriver = shortcut.getExtra("graphicsDriver", shortcut.container.graphicsDriver ?: "").orEmpty().trim()
        if (p.applyGraphicsDriver && p.graphicsDriver.isNotBlank()) {
            shortcut.putExtra("graphicsDriver", p.graphicsDriver)
        } else if (existingDriver.isEmpty()) {
            shortcut.putExtra("graphicsDriver", p.graphicsDriver.ifBlank { "wrapper" })
        }
        shortcut.putExtra("dxwrapper", p.dxwrapper)
        if (p.applyFrameGenEnabled) {
            shortcut.putExtra("frameGen", if (p.frameGenEnabled) "1" else "0")
        }
        if (p.applyFrameGenParams) {
            shortcut.putExtra("frameGenEngine", p.frameGenEngine)
            shortcut.putExtra("frameGenMultiplier", p.frameGenMultiplier.toString())
            shortcut.putExtra("frameGenTargetRate", p.frameGenTargetRate.toString())
            shortcut.putExtra("frameGenFlowScale", p.frameGenFlowScale.toString())
        }
        shortcut.putExtra("emulator", p.emulator)
        if (p.fexCorePreset.isNotBlank()) shortcut.putExtra("fexcorePreset", p.fexCorePreset)
        if (p.box64Preset.isNotBlank()) shortcut.putExtra("box64Preset", p.box64Preset)
        if (p.applyFullscreenStretched) {
            shortcut.putExtra("fullscreenStretched", if (p.fullscreenStretched) "1" else "0")
        }
        if (p.applyAudioDriver && p.audioDriver.isNotBlank()) {
            shortcut.putExtra("audioDriver", p.audioDriver)
        }
        if (p.safeEnvVars.isNotBlank()) {
            val merged = EnvVars(shortcut.getExtra("envVars", shortcut.container.envVars))
            val incoming = EnvVars(p.safeEnvVars)
            for (key in incoming) {
                if (key in SAFE_ENV_KEYS) {
                    putMergedEnvVar(merged, key, incoming.get(key))
                }
            }
            shortcut.putExtra("envVars", merged.toString())
        }
        if (save) shortcut.saveData()
    }

    internal fun putMergedEnvVar(target: EnvVars, key: String, incomingValue: String) {
        val cleanIncoming = incomingValue.trim()
        if (cleanIncoming.isEmpty()) return
        when {
            key.equals("DXVK_CONFIG", ignoreCase = true) ||
                key.equals("WINEDLLOVERRIDES", ignoreCase = true) -> {
                val existing = target.get(key)
                target.put(key, mergeSemicolonKeyValues(existing, cleanIncoming))
            }
            key.equals("VKD3D_CONFIG", ignoreCase = true) ||
                key.equals("TU_DEBUG", ignoreCase = true) ||
                key.equals("MESA_VK_WSI_DEBUG", ignoreCase = true) -> {
                val existing = target.get(key)
                target.put(key, mergeCommaTokens(existing, cleanIncoming))
            }
            else -> target.put(key, cleanIncoming)
        }
    }

    internal fun mergeSemicolonKeyValues(base: String?, overrides: String?): String {
        val map = LinkedHashMap<String, String>()
        fun ingest(raw: String?) {
            if (raw.isNullOrBlank()) return
            for (part in raw.split(';')) {
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0 && eq < trimmed.lastIndex) {
                    val k = trimmed.substring(0, eq).trim()
                    val v = trimmed.substring(eq + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
                }
            }
        }
        ingest(base)
        ingest(overrides)
        return map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    internal fun mergeCommaTokens(base: String?, overrides: String?): String {
        val tokens = LinkedHashSet<String>()
        fun ingest(raw: String?) {
            if (raw.isNullOrBlank()) return
            for (part in raw.split(',')) {
                val t = part.trim()
                if (t.isNotEmpty()) tokens.add(t)
            }
        }
        ingest(base)
        ingest(overrides)
        return tokens.joinToString(",")
    }

    @JvmStatic
    fun copyToClipboard(context: Context, code: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Prism Config Code", code))
    }

    @JvmStatic
    fun readClipboardToken(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return null
        return extractToken(text)
    }

    private fun filterSafeEnvVars(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val src = EnvVars(raw)
        val out = EnvVars()
        for (key in src) {
            if (key in SAFE_ENV_KEYS) {
                val value = src.get(key)
                if (value.isNotBlank()) out.put(key, value)
            }
        }
        return out.toString()
    }

    private fun deflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val buf = ByteArray(512)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                if (count <= 0) break
                out.write(buf, 0, count)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun inflate(input: ByteArray): ByteArray {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream(input.size * 2)
            val buf = ByteArray(1024)
            var total = 0
            while (!inflater.finished() && total < 16384) {
                val count = inflater.inflate(buf)
                if (count <= 0) break
                out.write(buf, 0, count)
                total += count
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }
}

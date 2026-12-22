package com.winlator.cmod.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.components.WindowsComponents
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.config.GraphicsDriverConfigParser
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.runtime.PrismCrashFingerprint
import com.winlator.cmod.runtime.PrismGuestOutputTail
import com.winlator.cmod.ui.AtelierHairlineDivider
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZMotion
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.uiStr
import com.winlator.cmod.xenvironment.ImageFs
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Game-adaptive Compatibility Rescue & Crash Recovery hub.
 *
 * Supports both:
 * - Permanent on-demand entry from Game Detail ("Compat Rescue")
 * - Automatic crash / black-screen / manual in-game Rescue triggers
 *
 * Every mutation captures an idempotent pre-rescue snapshot on the shortcut (`prismRescueBackup`)
 * so players can freely experiment and revert cleanly in one tap without losing their original config.
 */
object PrismCrashRecovery {
    private const val PREFS_NAME = "prism_crash_recovery"
    private const val LAST_FP_PREFS_NAME = "prism_last_crash_fingerprint"
    private const val EARLY_EXIT_THRESHOLD_MS = 15_000L
    private const val BLACK_SCREEN_MIN_MS = 3_000L
    private const val BLACK_SCREEN_MAX_MS = 60_000L
    private const val PENDING_TTL_MS = 5 * 60_000L
    private const val LAST_FP_TTL_MS = 24 * 60 * 60_000L
    private const val RECENT_LOG_MAX_AGE_MS = 10 * 60_000L
    private const val LOG_TAIL_MAX_BYTES = 64 * 1024
    private const val PERSISTED_TAIL_MAX_CHARS = 32 * 1024

    private const val KEY_PATH = "shortcut_path"
    private const val KEY_CONTAINER = "container_id"
    private const val KEY_NAME = "game_name"
    private const val KEY_EXIT_CODE = "exit_code"
    private const val KEY_RUNTIME_MS = "runtime_ms"
    private const val KEY_BLACK_SCREEN = "black_screen"
    private const val KEY_RECORDED_AT = "recorded_at"
    private const val KEY_GUEST_TAIL = "guest_tail"
    private const val KEY_FP_SUMMARY = "fp_summary"
    private const val KEY_FP_RECORDED_AT = "fp_recorded_at"

    const val EXTRA_RESCUE_BACKUP = "prismRescueBackup"
    const val UNITY_FORCE_GFX_DIRECT_ARG = "-force-gfx-direct"
    const val GODOT_RENDER_FLAG = "--rendering-driver"
    const val CHROMIUM_IN_PROCESS_GPU_ARG = "--in-process-gpu"
    const val CHROMIUM_DISABLE_SANDBOX_ARG = "--disable-gpu-sandbox"

    private const val SAFE_DXWRAPPER_CONFIG_SEED =
        "version=3.2.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"

    private val RESCUE_SNAPSHOT_KEYS = listOf(
        "execArgs",
        "dxwrapper",
        "dxwrapperConfig",
        "graphicsDriverConfig",
        "emulator",
        "box64Preset",
        "fexcorePreset",
        "lc_all",
        "builtinDecoder",
        "softwareDecoding",
        "frameGen",
        "envVars",
        "audioDriver",
        "midiSoundFont"
    )

    private val MISSING_DLL_PATTERNS: List<Regex> = listOf(
        Regex("""import_dll\s+Library\s+([A-Za-z0-9_.\-]+\.dll)""", RegexOption.IGNORE_CASE),
        Regex("""(?:cannot find|could not load|failed to load|unable to load|missing)\s+['"]?([A-Za-z0-9_.\-]+\.dll)['"]?""", RegexOption.IGNORE_CASE),
        Regex("""Module\s+['"]?([A-Za-z0-9_.\-]+\.dll)['"]?\s+not\s+found""", RegexOption.IGNORE_CASE),
        Regex("""LoadLibrary[AW]?\s*\(\s*['"]?([A-Za-z0-9_.\-]+\.dll)['"]?\s*\)\s*failed""", RegexOption.IGNORE_CASE)
    )

    enum class DiagnosticSeverity { WARN, INFO }

    enum class RescueActionKind {
        UNITY_FIX,
        GODOT_RENDER,
        CHROMIUM_GPU,
        ESYNC_OFF,
        EMULATOR_SWITCH,
        DXVK_231,
        WINED3D,
        DXVK_1103,
        AUDIO_DRIVER,
        LOCALE,
        VIDEO,
        RUNTIME_CENTER
    }

    data class DiagnosticHint(
        val severity: DiagnosticSeverity,
        val message: String,
        val recommendedAction: RescueActionKind?,
        val missingDll: String? = null
    )

    data class PendingCrash(
        val shortcutPath: String,
        val containerId: Int,
        val gameName: String,
        val exitCode: Int,
        val runtimeMs: Long,
        val blackScreenNoWindow: Boolean = false,
        val guestTail: String = ""
    )

    private fun capTailForPrefs(tail: String?): String {
        val raw = tail.orEmpty()
        if (raw.length <= PERSISTED_TAIL_MAX_CHARS) return raw
        return raw.substring(raw.length - PERSISTED_TAIL_MAX_CHARS)
    }

    private fun save(context: Context?, crash: PendingCrash) {
        if (context == null) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PATH, crash.shortcutPath)
            .putInt(KEY_CONTAINER, crash.containerId)
            .putString(KEY_NAME, crash.gameName)
            .putInt(KEY_EXIT_CODE, crash.exitCode)
            .putLong(KEY_RUNTIME_MS, crash.runtimeMs)
            .putBoolean(KEY_BLACK_SCREEN, crash.blackScreenNoWindow)
            .putString(KEY_GUEST_TAIL, capTailForPrefs(crash.guestTail))
            .putLong(KEY_RECORDED_AT, System.currentTimeMillis())
            .commit()
    }

    @JvmStatic
    fun consumePending(context: Context?): PendingCrash? {
        if (context == null) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(KEY_PATH, null) ?: return null
        val containerId = prefs.getInt(KEY_CONTAINER, -1)
        val recordedAt = prefs.getLong(KEY_RECORDED_AT, 0L)
        val crash = PendingCrash(
            shortcutPath = path,
            containerId = containerId,
            gameName = prefs.getString(KEY_NAME, null).orEmpty().ifBlank { File(path).nameWithoutExtension },
            exitCode = prefs.getInt(KEY_EXIT_CODE, 0),
            runtimeMs = prefs.getLong(KEY_RUNTIME_MS, 1000L),
            blackScreenNoWindow = prefs.getBoolean(KEY_BLACK_SCREEN, false),
            guestTail = prefs.getString(KEY_GUEST_TAIL, "").orEmpty()
        )
        prefs.edit().clear().commit()
        if (containerId <= 0 || System.currentTimeMillis() - recordedAt > PENDING_TTL_MS) return null
        return crash
    }

    @JvmStatic
    fun recordLastCrashFingerprint(
        context: Context?,
        gameName: String?,
        exitCode: Int,
        runtimeMs: Long,
        guestTail: String?
    ) {
        if (context == null) return
        val fp = PrismCrashFingerprint.extract(guestTail, exitCode) ?: return
        val formatted = buildString {
            append("Game: ").append(gameName.orEmpty().ifBlank { "Unknown" })
                .append(" | ExitCode: ").append(exitCode)
                .append(" | RuntimeMs: ").append(runtimeMs.coerceAtLeast(0L)).append('\n')
            append("Signature: ").append(fp.formatSummary()).append('\n')
            if (fp.frames.isNotEmpty()) {
                append("Frames: ").append(fp.frames.joinToString(" -> ")).append('\n')
            }
            if (fp.sample.isNotEmpty()) {
                append("Sample:\n")
                fp.sample.forEach { append("  ").append(it).append('\n') }
            }
        }.trimEnd()
        context.applicationContext
            .getSharedPreferences(LAST_FP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FP_SUMMARY, formatted)
            .putLong(KEY_FP_RECORDED_AT, System.currentTimeMillis())
            .apply()
    }

    @JvmStatic
    fun readLastCrashSummary(context: Context?): String {
        if (context == null) return ""
        val prefs = context.applicationContext.getSharedPreferences(LAST_FP_PREFS_NAME, Context.MODE_PRIVATE)
        val recordedAt = prefs.getLong(KEY_FP_RECORDED_AT, 0L)
        if (recordedAt <= 0L || System.currentTimeMillis() - recordedAt > LAST_FP_TTL_MS) return ""
        return prefs.getString(KEY_FP_SUMMARY, "").orEmpty()
    }

    @JvmStatic
    @JvmOverloads
    fun recordIfEarlyCrash(
        context: Context?,
        shortcutPath: String?,
        containerId: Int,
        gameName: String?,
        exitCode: Int,
        runtimeMs: Long,
        userInitiatedExit: Boolean,
        hasMappedGameWindow: Boolean = false,
        guestTail: String? = null
    ) {
        if (userInitiatedExit || shortcutPath.isNullOrBlank() || containerId <= 0) return
        if (exitCode == 0 && hasMappedGameWindow) return
        if (runtimeMs <= 0L || runtimeMs >= EARLY_EXIT_THRESHOLD_MS) return
        save(
            context,
            PendingCrash(
                shortcutPath = shortcutPath,
                containerId = containerId,
                gameName = gameName.orEmpty().ifBlank { File(shortcutPath).nameWithoutExtension },
                exitCode = exitCode,
                runtimeMs = runtimeMs,
                blackScreenNoWindow = false,
                guestTail = guestTail.orEmpty()
            )
        )
    }

    @JvmStatic
    fun recordBlackScreenExit(
        context: Context?,
        shortcutPath: String?,
        containerId: Int,
        gameName: String?,
        runtimeMs: Long
    ) {
        if (shortcutPath.isNullOrBlank() || containerId <= 0) return
        if (runtimeMs < BLACK_SCREEN_MIN_MS || runtimeMs > BLACK_SCREEN_MAX_MS) return
        save(
            context,
            PendingCrash(
                shortcutPath = shortcutPath,
                containerId = containerId,
                gameName = gameName.orEmpty().ifBlank { File(shortcutPath).nameWithoutExtension },
                exitCode = 0,
                runtimeMs = runtimeMs,
                blackScreenNoWindow = true,
                guestTail = PrismGuestOutputTail.snapshot()
            )
        )
    }

    @JvmStatic
    fun recordManualRescue(
        context: Context?,
        shortcutPath: String?,
        containerId: Int,
        gameName: String?,
        runtimeMs: Long
    ) {
        if (shortcutPath.isNullOrBlank() || containerId <= 0) return
        save(
            context,
            PendingCrash(
                shortcutPath = shortcutPath,
                containerId = containerId,
                gameName = gameName.orEmpty().ifBlank { File(shortcutPath).nameWithoutExtension },
                exitCode = 0,
                runtimeMs = runtimeMs.coerceAtLeast(1000L),
                blackScreenNoWindow = true,
                guestTail = PrismGuestOutputTail.snapshot()
            )
        )
    }

    @JvmStatic
    fun clear(context: Context?) {
        context?.applicationContext
            ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.clear()?.commit()
    }

    // ------------------------------------------------------------------------
    // Lossless Pre-Rescue Snapshot (Idempotent Capture & 1-Tap Restore)
    // ------------------------------------------------------------------------

    @JvmStatic
    fun hasRescueSnapshot(shortcut: Shortcut): Boolean =
        !shortcut.getExtra(EXTRA_RESCUE_BACKUP, null).isNullOrBlank()

    /**
     * Captures the shortcut's original pre-rescue values once. Subsequent calls are no-ops
     * until [restoreRescueSnapshot] is invoked, ensuring multi-step experiments always revert
     * back to the user's untouched baseline.
     */
    @JvmStatic
    fun captureRescueSnapshotIfNeeded(shortcut: Shortcut): Boolean {
        if (hasRescueSnapshot(shortcut)) return false
        val json = JSONObject()
        for (key in RESCUE_SNAPSHOT_KEYS) {
            val raw = shortcut.getExtra(key, null)
            json.put(key, raw ?: JSONObject.NULL)
        }
        shortcut.putExtra(EXTRA_RESCUE_BACKUP, json.toString())
        return true
    }

    /**
     * Restores all rescue-modified keys to their exact pre-rescue values (removing any key
     * that was originally absent) and clears the backup marker.
     */
    @JvmStatic
    fun restoreRescueSnapshot(shortcut: Shortcut): Boolean {
        val encoded = shortcut.getExtra(EXTRA_RESCUE_BACKUP, null) ?: return false
        val parsed = runCatching { JSONObject(encoded) }.getOrNull() ?: return false
        for (key in RESCUE_SNAPSHOT_KEYS) {
            if (!parsed.has(key) || parsed.isNull(key)) {
                shortcut.putExtra(key, null)
            } else {
                shortcut.putExtra(key, parsed.optString(key, ""))
            }
        }
        shortcut.putExtra(EXTRA_RESCUE_BACKUP, null)
        return true
    }

    // ------------------------------------------------------------------------
    // Surgical Rescue Actions
    // ------------------------------------------------------------------------

    @JvmStatic
    fun appendExecArgIfMissing(existing: String?, flag: String): String {
        val cleanFlag = flag.trim()
        val base = existing?.trim().orEmpty()
        if (cleanFlag.isEmpty()) return base
        if (base.isEmpty()) return cleanFlag
        val tokens = base.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.any { it.equals(cleanFlag, ignoreCase = true) }) {
            return base
        }
        return "$base $cleanFlag"
    }

    /**
     * Replaces or appends a `--rendering-driver <driver>` pair in [existing] without leaving
     * conflicting duplicate `--rendering-driver` tokens behind.
     */
    @JvmStatic
    fun upsertKeyValueArg(existing: String?, flag: String, value: String): String {
        val tokens = existing?.trim().orEmpty()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        val filtered = ArrayList<String>(tokens.size + 2)
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.equals(flag, ignoreCase = true)) {
                i += if (i + 1 < tokens.size && !tokens[i + 1].startsWith("-")) 2 else 1
                continue
            }
            if (tok.startsWith("$flag=", ignoreCase = true)) {
                i++
                continue
            }
            filtered.add(tok)
            i++
        }
        filtered.add(flag)
        filtered.add(value)
        return filtered.joinToString(" ")
    }

    @JvmStatic
    fun isGodotOpenGlMode(execArgs: String?): Boolean {
        val lower = execArgs.orEmpty().lowercase(Locale.ROOT)
        return lower.contains("--rendering-driver opengl3") ||
            lower.contains("--rendering-driver=opengl3") ||
            lower.contains("--rendering-driver opengl3_angle")
    }

    /**
     * Toggles Godot's `--rendering-driver` cleanly between `opengl3` and `vulkan`.
     * Returns the newly selected driver token (`"opengl3"` or `"vulkan"`).
     */
    @JvmStatic
    fun applyGodotRenderFix(shortcut: Shortcut): String {
        val currentArgs = shortcut.getExtra("execArgs", null)
        val nextDriver = if (isGodotOpenGlMode(currentArgs)) "vulkan" else "opengl3"
        shortcut.putExtra("execArgs", upsertKeyValueArg(currentArgs, GODOT_RENDER_FLAG, nextDriver))
        return nextDriver
    }

    /**
     * Applies Chromium / NW.js / RPG Maker MV·MZ GPU compatibility flags so Electron/NW.js
     * titles do not white-screen or hang inside Wine.
     */
    @JvmStatic
    fun applyChromiumNwjsFix(shortcut: Shortcut): String {
        var args = appendExecArgIfMissing(shortcut.getExtra("execArgs", null), CHROMIUM_IN_PROCESS_GPU_ARG)
        args = appendExecArgIfMissing(args, CHROMIUM_DISABLE_SANDBOX_ARG)
        shortcut.putExtra("execArgs", args)
        return args
    }

    /**
     * Disables Wine ESYNC (`WINEESYNC=0`) to resolve `eventfd: Too many open files` crashes.
     */
    @JvmStatic
    fun applyEsyncDisableFix(shortcut: Shortcut) {
        val env = EnvVars(shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty())
        env.put("WINEESYNC", "0")
        shortcut.putExtra("envVars", env.toString())
    }

    /**
     * Toggles the shortcut's audio backend between PulseAudio and ALSA.
     * Returns the newly applied driver id (`"alsa"` or `"pulseaudio"`).
     */
    @JvmStatic
    fun applyAudioDriverToggleFix(shortcut: Shortcut): String {
        val current = shortcut.getExtra("audioDriver", shortcut.container.audioDriver ?: "pulseaudio").orEmpty()
        val next = if (current.equals("alsa", ignoreCase = true)) "pulseaudio" else "alsa"
        shortcut.putExtra("audioDriver", next)
        return next
    }

    @JvmStatic
    fun applyToggleEmulatorFix(shortcut: Shortcut): String {
        val containerEmu = shortcut.container.emulator ?: "FEXCore"
        val current = shortcut.getExtra("emulator", containerEmu).orEmpty().ifBlank { "FEXCore" }
        val next = if (current.equals("Box64", ignoreCase = true)) "FEXCore" else "Box64"
        shortcut.putExtra("emulator", next)
        if (next == "Box64") {
            val shortcutBox = shortcut.getExtra("box64Preset").orEmpty()
            if (!shortcutBox.equals(Box64Preset.STABILITY, ignoreCase = true) &&
                !shortcutBox.equals(Box64Preset.COMPATIBILITY, ignoreCase = true)
            ) {
                shortcut.putExtra("box64Preset", Box64Preset.COMPATIBILITY)
            }
        } else {
            val shortcutFex = shortcut.getExtra("fexcorePreset").orEmpty()
            if (!shortcutFex.equals(FEXCorePreset.STABILITY, ignoreCase = true) &&
                !shortcutFex.equals(FEXCorePreset.COMPATIBILITY, ignoreCase = true)
            ) {
                shortcut.putExtra("fexcorePreset", FEXCorePreset.COMPATIBILITY)
            }
        }
        return next
    }

    @JvmStatic
    @JvmOverloads
    fun applyUnityFix(shortcut: Shortcut, preferLegacyDxvk: Boolean = false): String {
        val updatedArgs = appendExecArgIfMissing(shortcut.getExtra("execArgs"), UNITY_FORCE_GFX_DIRECT_ARG)
        shortcut.putExtra("execArgs", updatedArgs)

        val env = EnvVars(shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty())
        env.put("WINEDEBUG", "-all")
        if (!env.has("WINEESYNC")) env.put("WINEESYNC", "1")
        shortcut.putExtra("envVars", env.toString())

        val dxVersion = if (preferLegacyDxvk) "1.10.3" else "3.2.1"
        shortcut.putExtra("dxwrapper", "dxvk")
        val dxCfg = loadSafeDxConfig(shortcut)
        dxCfg.put("version", dxVersion)
        dxCfg.put("async", "0")
        dxCfg.put("asyncCache", "0")
        dxCfg.put("videoMemorySize", "2048")
        shortcut.putExtra("dxwrapperConfig", dxCfg.toString())
        shortcut.putExtra("frameGen", "0")

        val rawGfx = shortcut.getExtra("graphicsDriverConfig", shortcut.container.graphicsDriverConfig ?: "").orEmpty()
        if (rawGfx.isNotBlank()) {
            val gfxMap = GraphicsDriverConfigParser.parseGraphicsDriverConfig(rawGfx)
            val curMem = gfxMap["maxDeviceMemory"]?.toIntOrNull() ?: 0
            if (curMem <= 0) {
                gfxMap["maxDeviceMemory"] = "4096"
                shortcut.putExtra("graphicsDriverConfig", GraphicsDriverConfigParser.toGraphicsDriverConfig(gfxMap))
            }
        }
        return updatedArgs
    }

    @JvmStatic
    fun applyClassicDxvkRollbackFix(shortcut: Shortcut) {
        shortcut.putExtra("dxwrapper", "dxvk")
        val cfg = loadSafeDxConfig(shortcut)
        cfg.put("version", "1.10.3")
        cfg.put("async", "0")
        cfg.put("asyncCache", "0")
        shortcut.putExtra("dxwrapperConfig", cfg.toString())
    }

    internal fun loadSafeDxConfig(shortcut: Shortcut): KeyValueSet {
        val raw = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig ?: "").orEmpty()
        return KeyValueSet(if (raw.contains(",")) raw else SAFE_DXWRAPPER_CONFIG_SEED)
    }

    // ------------------------------------------------------------------------
    // Game-Adaptive Diagnostic Analyzer (PE + Engine + Log Signals)
    // ------------------------------------------------------------------------

    @JvmStatic
    @JvmOverloads
    fun analyzeCrashDiagnostics(
        exePath: String?,
        exeDir: File?,
        recentLogText: String?,
        probe: PrismPeInspector.GameCompatibilityProbe? = null
    ): List<DiagnosticHint> {
        val hints = ArrayList<DiagnosticHint>()
        val log = recentLogText.orEmpty()
        val logLower = log.lowercase(Locale.ROOT)
        val effectiveProbe = probe ?: PrismPeInspector.probeGame(
            exeFile = null,
            exeDir = exeDir,
            containerWindowsDir = null
        )

        // 1. Missing DLL from Wine logs (highest precision)
        val missingDll = extractMissingDll(log)
        if (missingDll != null) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "日志提示缺少 $missingDll，建议点击下方运行库修复中心",
                    recommendedAction = RescueActionKind.RUNTIME_CENTER,
                    missingDll = missingDll
                )
            )
        } else if (effectiveProbe.likelyMissingRuntimes.isNotEmpty()) {
            val first = effectiveProbe.likelyMissingRuntimes.first()
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "PE 依赖检测到可能缺少 ${first.dllName}（${first.runtimePackage}），建议先打开运行库修复中心",
                    recommendedAction = RescueActionKind.RUNTIME_CENTER,
                    missingDll = first.dllName
                )
            )
        }

        // 2. Non-ASCII / Chinese path & D-drive Galgame hint
        val pathAnalysis = PrismGameCompatEngine.analyzePathWarning(exePath, exeDir)
        if (pathAnalysis.hasNonAscii) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "检测到游戏路径包含中文字符，建议移至纯英文目录",
                    recommendedAction = null
                )
            )
        } else if (pathAnalysis.isSmallFileGalgameHint) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "游戏位于 D 盘外部存储，小文件较多的 Galgame 建议移至容器 C 盘以减少卡顿",
                    recommendedAction = null
                )
            )
        }

        // 3. Engine-specific hints (strictly matched to the actual game)
        val isGodot = effectiveProbe.engine == PrismPeInspector.DetectedEngine.GODOT ||
            (logLower.contains("godot") && (logLower.contains("rendering") || logLower.contains("vulkan") || logLower.contains("opengl")))
        val isChromiumNwjs = effectiveProbe.engine == PrismPeInspector.DetectedEngine.CHROMIUM_NWJS ||
            logLower.contains("nw.dll") ||
            logLower.contains("chrome_elf") ||
            (logLower.contains("gpu process") && logLower.contains("chromium"))
        val isUnity = effectiveProbe.engine == PrismPeInspector.DetectedEngine.UNITY ||
            logLower.contains("unityplayer.dll") ||
            logLower.contains("d3d11: failed to create") ||
            logLower.contains("gfxdevice")

        when {
            isGodot -> hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "检测到 Godot 引擎，黑屏或闪退可优先尝试切换 OpenGL3 / Vulkan 渲染后端",
                    recommendedAction = RescueActionKind.GODOT_RENDER
                )
            )

            isChromiumNwjs -> hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "检测到 NW.js / RPG Maker 引擎，白屏或黑屏推荐启用 Chromium 进程内 GPU 参数",
                    recommendedAction = RescueActionKind.CHROMIUM_GPU
                )
            )

            isUnity -> hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "检测到 Unity 引擎，推荐优先尝试 Unity 一键修复",
                    recommendedAction = RescueActionKind.UNITY_FIX
                )
            )

            effectiveProbe.engine == PrismPeInspector.DetectedEngine.CLASSIC_DDRAW -> hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "检测到 DirectDraw 老 2D 游戏，黑屏或花屏优先尝试 WineD3D + CNC-DDraw",
                    recommendedAction = RescueActionKind.WINED3D
                )
            )

            effectiveProbe.engine == PrismPeInspector.DetectedEngine.LEGACY_OPENGL -> hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "检测到纯 OpenGL 游戏（不经过 DXVK），黑屏建议在配置页切换图形驱动版本或 WineD3D",
                    recommendedAction = null
                )
            )
        }

        // 4. 32-bit FEXCore / CN patch crash cues
        val hasFexCrashCue = logLower.contains("libwow64fex") ||
            logLower.contains("0xc0000005") ||
            logLower.contains("status_access_violation") ||
            logLower.contains("page fault on read access") ||
            (logLower.contains("fex") && logLower.contains("sigsegv"))
        if (hasFexCrashCue) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "检测到 32 位内存/汉化补丁异常特征，推荐切换 Box64 重试",
                    recommendedAction = RescueActionKind.EMULATOR_SWITCH
                )
            )
        }

        // 5. DXVK / Vulkan errors
        val hasDxvkError = logLower.contains("vk_error_device_lost") ||
            logLower.contains("vkcreatedevice") ||
            logLower.contains("d3d11createdevice") ||
            (logLower.contains("dxvk") && (logLower.contains("err:") || logLower.contains("failed")))
        if (hasDxvkError) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "日志存在 Vulkan / DXVK 报错，推荐回退 DXVK 1.10.3 或切换 WineD3D",
                    recommendedAction = RescueActionKind.DXVK_231
                )
            )
        }

        // 6. Wine ESYNC eventfd FD exhaustion (Ludashi #692) -> now actionable!
        val hasFdExhaustion = logLower.contains("eventfd: too many open files") ||
            (logLower.contains("too many open files") && (logLower.contains("esync") || logLower.contains("eventfd")))
        if (hasFdExhaustion) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "日志提示文件句柄耗尽（eventfd: Too many open files），推荐一键关闭 WINEESYNC=0",
                    recommendedAction = RescueActionKind.ESYNC_OFF
                )
            )
        }

        // 7. Media Foundation / GStreamer / video playback errors
        val hasMediaError = (logLower.contains("gstreamer") || logLower.contains("mfplat") || logLower.contains("winegstreamer")) &&
            (logLower.contains("err:") || logLower.contains("failed") || logLower.contains("missing"))
        if (hasMediaError) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "日志存在视频/媒体解码异常，过场黑屏或无声推荐切换 FFmpeg 软解",
                    recommendedAction = RescueActionKind.VIDEO
                )
            )
        }

        // 8. MIDI BGM detection
        if (effectiveProbe.hasMidiAssets) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "检测到目录包含 MIDI 音频文件，若缺少背景音乐可在配置中开启 MIDI 音色库或切换音频驱动",
                    recommendedAction = RescueActionKind.AUDIO_DRIVER
                )
            )
        }

        // 9. Structured crash fingerprint hints (conservative phrasing, deduplicated against above)
        val fp = PrismCrashFingerprint.extract(log)
        if (fp != null) {
            when {
                fp.component == "vkd3d" && fp.kind == "shader_compile" &&
                    hints.none { it.recommendedAction == RescueActionKind.RUNTIME_CENTER } -> {
                    hints.add(
                        DiagnosticHint(
                            severity = DiagnosticSeverity.WARN,
                            message = "检测到疑似着色器编译报错（${fp.code}），建议尝试在运行库中心启用原生 Direct3D 运行库",
                            recommendedAction = RescueActionKind.RUNTIME_CENTER
                        )
                    )
                }

                fp.component == "wine" && fp.kind == "unimplemented" -> {
                    hints.add(
                        DiagnosticHint(
                            severity = DiagnosticSeverity.WARN,
                            message = "检测到疑似未实现系统接口（${fp.code}），可尝试切换 Wine/Proton 版本或安装对应运行库",
                            recommendedAction = RescueActionKind.RUNTIME_CENTER
                        )
                    )
                }

                (fp.component == "box64" || fp.component == "fex") &&
                    (fp.kind == "unimplemented" || fp.kind == "unimplemented_syscall" || fp.kind == "signal") &&
                    hints.none { it.recommendedAction == RescueActionKind.EMULATOR_SWITCH } -> {
                    hints.add(
                        DiagnosticHint(
                            severity = DiagnosticSeverity.WARN,
                            message = "检测到疑似转译器异常（${fp.component}/${fp.code}），建议尝试切换 Box64 / FEXCore 重试",
                            recommendedAction = RescueActionKind.EMULATOR_SWITCH
                        )
                    )
                }

                fp.component == "wine" && fp.kind == "wineserver_lost" -> {
                    hints.add(
                        DiagnosticHint(
                            severity = DiagnosticSeverity.INFO,
                            message = "检测到 Wine 后台服务异常中断（常见于系统内存不足或后台被查杀），建议释放内存后重试",
                            recommendedAction = null
                        )
                    )
                }
            }
        }

        return hints
    }

    @JvmStatic
    fun extractMissingDll(logText: String?): String? {
        if (logText.isNullOrBlank()) return null
        for (pattern in MISSING_DLL_PATTERNS) {
            val match = pattern.find(logText)
            if (match != null && match.groupValues.size > 1) {
                val dll = match.groupValues[1].trim()
                if (dll.isNotEmpty() && !dll.equals("ntdll.dll", ignoreCase = true)) {
                    return dll
                }
            }
        }
        return null
    }

    private fun readRecentLogSnippet(context: Context): String {
        return runCatching {
            val sp = PreferenceManager.getDefaultSharedPreferences(context)
            val customUri = sp.getString("winlator_path_uri", null)
            val logsDir = if (!customUri.isNullOrBlank()) {
                val resolved = FileUtils.getFilePathFromUri(context, Uri.parse(customUri))
                if (resolved != null) File(resolved, "logs") else File(PrismPaths.defaultWinlatorPath(), "logs")
            } else {
                File(PrismPaths.defaultWinlatorPath(), "logs")
            }
            if (!logsDir.isDirectory) return@runCatching ""
            val now = System.currentTimeMillis()
            val latest = logsDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".txt", ignoreCase = true) && now - it.lastModified() <= RECENT_LOG_MAX_AGE_MS }
                ?.maxByOrNull { it.lastModified() }
                ?: return@runCatching ""
            readTailUtf8(latest, LOG_TAIL_MAX_BYTES)
        }.getOrDefault("")
    }

    private fun readTailUtf8(file: File, maxBytes: Int): String {
        val len = file.length()
        if (len <= 0L) return ""
        val toRead = minOf(len, maxBytes.toLong()).toInt()
        val buf = ByteArray(toRead)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(len - toRead)
            raf.readFully(buf)
        }
        return String(buf, StandardCharsets.UTF_8)
    }

    private fun isMaliDeviceSafe(context: Context): Boolean {
        val renderer = runCatching { GPUInformation.getRenderer(null, context) }.getOrNull().orEmpty()
        return renderer.contains("Mali", ignoreCase = true) || renderer.contains("Immortalis", ignoreCase = true)
    }

    private fun resolveContainerWindowsDir(container: Container): File? {
        val winePrefix = File(container.rootDir, ".wine/drive_c/windows")
        if (winePrefix.isDirectory) return winePrefix
        val legacy = File(container.rootDir, ImageFs.WINEPREFIX + "/drive_c/windows")
        return legacy.takeIf { it.isDirectory }
    }

    @JvmStatic
    fun showIfPending(activity: Activity) {
        val crash = consumePending(activity) ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val shortcutFile = File(crash.shortcutPath)
        if (!shortcutFile.isFile) return
        val manager = ContainerManager(activity)
        val container = manager.getContainerById(crash.containerId) ?: return
        val shortcut = Shortcut(container, shortcutFile)
        showDialogInternal(activity, shortcut, crash = crash, onModified = null)
    }

    /**
     * Permanent on-demand Compat Rescue entry invoked from Game Detail ("快捷操作 → 兼容急救").
     */
    @JvmStatic
    @JvmOverloads
    fun showForShortcut(
        activity: Activity,
        shortcut: Shortcut,
        onModified: Runnable? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        showDialogInternal(activity, shortcut, crash = null, onModified = onModified)
    }

    private fun showDialogInternal(
        activity: Activity,
        shortcut: Shortcut,
        crash: PendingCrash?,
        onModified: Runnable?
    ) {
        val container = shortcut.container ?: return
        val exeFile = PrismGameCompatEngine.resolveShortcutExeFile(container, shortcut)
        val exeDir = exeFile?.parentFile
        val containerWinDir = resolveContainerWindowsDir(container)
        val probe = PrismPeInspector.probeGame(exeFile, exeDir, containerWinDir)
        val recentLog = buildString {
            val capturedTail = crash?.guestTail?.takeIf { it.isNotBlank() }
                ?: PrismGuestOutputTail.snapshot().takeIf { it.isNotBlank() }
            if (!capturedTail.isNullOrBlank()) {
                append(capturedTail)
            }
            val fileSnippet = readRecentLogSnippet(activity)
            if (fileSnippet.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(fileSnippet)
            }
        }
        val diagnostics = analyzeCrashDiagnostics(shortcut.path, exeDir, recentLog, probe)
        val isMali = isMaliDeviceSafe(activity)

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setContentView(ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        CrashRecoveryDialogContent(
                            crash = crash,
                            shortcut = shortcut,
                            probe = probe,
                            isMaliDevice = isMali,
                            diagnostics = diagnostics,
                            onShortcutModified = {
                                shortcut.saveData()
                                onModified?.run()
                            },
                            onLaunchGame = {
                                shortcut.saveData()
                                dialog.dismiss()
                                if (activity is MainActivity) {
                                    activity.relaunchShortcutFromRecovery(shortcut)
                                } else {
                                    val intent = Intent().apply {
                                        setClassName(activity.packageName, "com.winlator.cmod.XServerDisplayActivity")
                                        putExtra("container_id", container.id)
                                        putExtra("shortcut_path", shortcut.file.absolutePath)
                                        putExtra("shortcut_name", shortcut.name)
                                        putExtra("disableXinput", shortcut.getExtra("disableXinput", "0"))
                                        putExtra("native_rendering", shortcut.getRendererNative())
                                    }
                                    activity.startActivity(intent)
                                }
                            },
                            onOpenComponents = {
                                dialog.dismiss()
                                WindowsComponents.show(activity, container)
                            },
                            onShowToast = { msg ->
                                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                            },
                            onDismiss = { dialog.dismiss() }
                        )
                    }
                }
            }
        })
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }
}

@Composable
private fun CrashRecoveryDialogContent(
    crash: PrismCrashRecovery.PendingCrash?,
    shortcut: Shortcut,
    probe: PrismPeInspector.GameCompatibilityProbe,
    isMaliDevice: Boolean,
    diagnostics: List<PrismCrashRecovery.DiagnosticHint>,
    onShortcutModified: () -> Unit,
    onLaunchGame: () -> Unit,
    onOpenComponents: () -> Unit,
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val maxCardHeight = com.winlator.cmod.ui.PrismEdgeLayout.dialogMaxHeightDp(
        LocalConfiguration.current.screenHeightDp,
        fraction = 0.84f,
        minPreferredDp = 300f
    ).dp
    val buttonShape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(13.dp)

    var revision by remember { mutableIntStateOf(0) }
    var lastAppliedNote by remember { mutableStateOf<String?>(null) }
    var showMoreFixes by remember { mutableStateOf(false) }

    @Suppress("UNUSED_VARIABLE") val snap = revision
    val hasSnapshot = PrismCrashRecovery.hasRescueSnapshot(shortcut)
    val currentWrapper = shortcut.getExtra("dxwrapper", shortcut.container.dxWrapper ?: "").orEmpty()
    val isWineD3d = currentWrapper.equals("wined3d", ignoreCase = true)
    val currentLocale = shortcut.getExtra("lc_all", shortcut.container.getLC_ALL() ?: "").orEmpty()
    val isJpLocale = currentLocale.equals("ja_JP.UTF-8", ignoreCase = true)
    val currentEmulator = shortcut.getExtra("emulator", shortcut.container.emulator ?: "FEXCore").orEmpty().ifBlank { "FEXCore" }
    val isBox64 = currentEmulator.equals("Box64", ignoreCase = true)
    val currentAudio = shortcut.getExtra("audioDriver", shortcut.container.audioDriver ?: "pulseaudio").orEmpty()
    val isAlsa = currentAudio.equals("alsa", ignoreCase = true)
    val isGodotGl = PrismCrashRecovery.isGodotOpenGlMode(shortcut.getExtra("execArgs", null))

    val topRecommended = remember(probe, diagnostics) {
        when {
            diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER } ->
                PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER
            diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.GODOT_RENDER } ->
                PrismCrashRecovery.RescueActionKind.GODOT_RENDER
            diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.CHROMIUM_GPU } ->
                PrismCrashRecovery.RescueActionKind.CHROMIUM_GPU
            diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.UNITY_FIX } ->
                PrismCrashRecovery.RescueActionKind.UNITY_FIX
            diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.ESYNC_OFF } ->
                PrismCrashRecovery.RescueActionKind.ESYNC_OFF
            else -> diagnostics.firstOrNull { it.recommendedAction != null }?.recommendedAction
        }
    }

    val isGodot = probe.engine == PrismPeInspector.DetectedEngine.GODOT ||
        diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.GODOT_RENDER }
    val isChromium = probe.engine == PrismPeInspector.DetectedEngine.CHROMIUM_NWJS ||
        diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.CHROMIUM_GPU }
    val isUnity = probe.engine == PrismPeInspector.DetectedEngine.UNITY ||
        diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.UNITY_FIX }
    val showEsyncFix = diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.ESYNC_OFF }
    val promoteVideo = probe.engine == PrismPeInspector.DetectedEngine.GALGAME_VN ||
        diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.VIDEO }
    val promoteAudio = probe.hasMidiAssets ||
        diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.AUDIO_DRIVER }
    val promoteDxvk231 = topRecommended == PrismCrashRecovery.RescueActionKind.DXVK_231

    fun applyRescue(note: String, block: () -> Unit) {
        PrismCrashRecovery.captureRescueSnapshotIfNeeded(shortcut)
        block()
        onShortcutModified()
        lastAppliedNote = note
        revision++
    }

    val engineTag = remember(probe) {
        val parts = ArrayList<String>(2)
        probe.engineDisplayLabel?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        if (probe.pe.isValidPe) {
            parts.add(if (probe.pe.is64Bit) "64-bit" else "32-bit")
        }
        parts.joinToString(" · ")
    }

    val emuSwitchTitle = if (isBox64) uiStr(R.string.prism_crash_fix_to_fex) else uiStr(R.string.prism_crash_fix_to_box64)
    val emuSwitchSub = uiStr(R.string.prism_crash_fix_emu_sub)
    val emuNextName = if (isBox64) "FEXCore" else "Box64"
    val emuApplied = uiStr(R.string.prism_rescue_applied_fmt, emuSwitchTitle)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
        shadowElevation = tokens.cardShadowElevation,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .widthIn(max = 500.dp)
            .heightIn(max = maxCardHeight)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (crash != null) uiStr(R.string.prism_crash_title) else uiStr(R.string.prism_detail_action_compat_rescue),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (engineTag.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = engineTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = when {
                            crash == null -> uiStr(R.string.prism_rescue_manual_summary, shortcut.name)
                            crash.blackScreenNoWindow -> uiStr(R.string.prism_crash_summary_blackscreen, crash.gameName)
                            else -> {
                                val secs = (crash.runtimeMs / 1000.0).coerceAtLeast(0.1)
                                uiStr(R.string.prism_crash_summary, crash.gameName, String.format(Locale.US, "%.1f", secs), crash.exitCode)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = uiStr(R.string.ui_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Reversible restore banner whenever a pre-rescue snapshot exists
            if (hasSnapshot) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.statusGreen.copy(alpha = if (tokens.isLight) 0.09f else 0.13f),
                    border = BorderStroke(0.75.dp, tokens.statusGreen.copy(alpha = 0.36f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = tokens.statusGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = lastAppliedNote ?: uiStr(R.string.prism_rescue_snapshot_ready),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                if (PrismCrashRecovery.restoreRescueSnapshot(shortcut)) {
                                    onShortcutModified()
                                    lastAppliedNote = null
                                    revision++
                                    onShowToast(uiStr(R.string.prism_rescue_restored_toast))
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Outlined.History, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = uiStr(R.string.prism_rescue_restore_btn),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Scrollable diagnostics + adaptive rescue list
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (diagnostics.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(13.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = uiStr(R.string.prism_crash_diag_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            diagnostics.take(3).forEach { hint ->
                                Text(
                                    text = "• ${hint.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Engine-specific adaptive actions (ONLY shown when detected for this game)
                if (isGodot) {
                    val godotTitle = if (isGodotGl) uiStr(R.string.prism_rescue_godot_to_vk) else uiStr(R.string.prism_rescue_godot_to_gl)
                    RecoveryActionCard(
                        title = godotTitle,
                        subtitle = uiStr(R.string.prism_rescue_godot_sub),
                        recommended = topRecommended == PrismCrashRecovery.RescueActionKind.GODOT_RENDER,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, godotTitle)) {
                                PrismCrashRecovery.applyGodotRenderFix(shortcut)
                            }
                        }
                    )
                }

                if (isChromium) {
                    val nwTitle = uiStr(R.string.prism_rescue_chromium_title)
                    RecoveryActionCard(
                        title = nwTitle,
                        subtitle = uiStr(R.string.prism_rescue_chromium_sub),
                        recommended = topRecommended == PrismCrashRecovery.RescueActionKind.CHROMIUM_GPU,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, nwTitle)) {
                                PrismCrashRecovery.applyChromiumNwjsFix(shortcut)
                            }
                        }
                    )
                }

                if (isUnity) {
                    val unityTitle = uiStr(R.string.prism_crash_fix_unity)
                    RecoveryActionCard(
                        title = unityTitle,
                        subtitle = uiStr(R.string.prism_crash_fix_unity_sub),
                        recommended = topRecommended == PrismCrashRecovery.RescueActionKind.UNITY_FIX,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, unityTitle)) {
                                PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = isMaliDevice)
                            }
                        }
                    )
                }

                if (showEsyncFix) {
                    val esyncTitle = uiStr(R.string.prism_rescue_esync_title)
                    RecoveryActionCard(
                        title = esyncTitle,
                        subtitle = uiStr(R.string.prism_rescue_esync_sub),
                        recommended = topRecommended == PrismCrashRecovery.RescueActionKind.ESYNC_OFF,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, esyncTitle)) {
                                PrismCrashRecovery.applyEsyncDisableFix(shortcut)
                            }
                        }
                    )
                }

                // Core universal rescue cards
                val dxTitle = if (isWineD3d) uiStr(R.string.prism_crash_fix_dxvk) else uiStr(R.string.prism_crash_fix_wined3d)
                RecoveryActionCard(
                    title = dxTitle,
                    subtitle = if (isWineD3d) uiStr(R.string.prism_crash_fix_dxvk_sub) else uiStr(R.string.prism_crash_fix_wined3d_sub),
                    recommended = topRecommended == PrismCrashRecovery.RescueActionKind.WINED3D ||
                        topRecommended == PrismCrashRecovery.RescueActionKind.DXVK_1103,
                    onClick = {
                        applyRescue(uiStr(R.string.prism_rescue_applied_fmt, dxTitle)) {
                            if (isWineD3d) {
                                shortcut.putExtra("dxwrapper", "dxvk")
                                val cfg = PrismCrashRecovery.loadSafeDxConfig(shortcut)
                                cfg.put("version", "1.10.3")
                                cfg.put("async", "0")
                                cfg.put("asyncCache", "0")
                                shortcut.putExtra("dxwrapperConfig", cfg.toString())
                            } else {
                                shortcut.putExtra("dxwrapper", "wined3d")
                                val cfg = PrismCrashRecovery.loadSafeDxConfig(shortcut)
                                cfg.put("ddrawrapper", "cnc-ddraw")
                                shortcut.putExtra("dxwrapperConfig", cfg.toString())
                            }
                        }
                    }
                )

                RecoveryActionCard(
                    title = emuSwitchTitle,
                    subtitle = emuSwitchSub,
                    recommended = topRecommended == PrismCrashRecovery.RescueActionKind.EMULATOR_SWITCH,
                    onClick = {
                        applyRescue(emuApplied) {
                            PrismCrashRecovery.applyToggleEmulatorFix(shortcut)
                        }
                    }
                )

                if (promoteAudio) {
                    val audioTitle = if (isAlsa) uiStr(R.string.prism_rescue_audio_to_pulse) else uiStr(R.string.prism_rescue_audio_to_alsa)
                    RecoveryActionCard(
                        title = audioTitle,
                        subtitle = uiStr(R.string.prism_rescue_audio_sub),
                        recommended = topRecommended == PrismCrashRecovery.RescueActionKind.AUDIO_DRIVER,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, audioTitle)) {
                                PrismCrashRecovery.applyAudioDriverToggleFix(shortcut)
                            }
                        }
                    )
                }

                if (promoteVideo) {
                    val videoTitle = uiStr(R.string.prism_crash_fix_video)
                    RecoveryActionCard(
                        title = videoTitle,
                        subtitle = uiStr(R.string.prism_crash_fix_video_sub),
                        recommended = topRecommended == PrismCrashRecovery.RescueActionKind.VIDEO,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, videoTitle)) {
                                shortcut.putExtra("builtinDecoder", "ffmpeg")
                                shortcut.putExtra("softwareDecoding", "1")
                                shortcut.putExtra("frameGen", "0")
                            }
                        }
                    )
                }

                if (promoteDxvk231) {
                    val dxLegacyTitle = uiStr(R.string.prism_crash_fix_dxvk231)
                    RecoveryActionCard(
                        title = dxLegacyTitle,
                        subtitle = uiStr(R.string.prism_crash_fix_dxvk231_sub),
                        recommended = true,
                        onClick = {
                            applyRescue(uiStr(R.string.prism_rescue_applied_fmt, dxLegacyTitle)) {
                                PrismCrashRecovery.applyClassicDxvkRollbackFix(shortcut)
                            }
                        }
                    )
                }

                // Runtime & BGM Fix Center
                RecoveryActionCard(
                    title = uiStr(R.string.prism_crash_fix_runtime),
                    subtitle = uiStr(R.string.prism_crash_fix_runtime_sub),
                    recommended = topRecommended == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER,
                    onClick = onOpenComponents
                )

                // Expandable secondary options so unrelated fixes stay out of the way
                Surface(
                    onClick = { showMoreFixes = !showMoreFixes },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                    border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiStr(R.string.prism_rescue_more_fixes),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        val moreAngle by animateFloatAsState(
                            targetValue = if (showMoreFixes) 180f else 0f,
                            animationSpec = WinZMotion.springSnappy(),
                            label = "rescueMoreChevron"
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = moreAngle }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showMoreFixes,
                    enter = WinZMotion.expandSpring(),
                    exit = WinZMotion.shrinkSpring()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!promoteDxvk231) {
                            val dxLegacyTitle = uiStr(R.string.prism_crash_fix_dxvk231)
                            RecoveryActionCard(
                                title = dxLegacyTitle,
                                subtitle = uiStr(R.string.prism_crash_fix_dxvk231_sub),
                                onClick = {
                                    applyRescue(uiStr(R.string.prism_rescue_applied_fmt, dxLegacyTitle)) {
                                        PrismCrashRecovery.applyClassicDxvkRollbackFix(shortcut)
                                    }
                                }
                            )
                        }

                        if (!promoteAudio) {
                            val audioTitle = if (isAlsa) uiStr(R.string.prism_rescue_audio_to_pulse) else uiStr(R.string.prism_rescue_audio_to_alsa)
                            RecoveryActionCard(
                                title = audioTitle,
                                subtitle = uiStr(R.string.prism_rescue_audio_sub),
                                onClick = {
                                    applyRescue(uiStr(R.string.prism_rescue_applied_fmt, audioTitle)) {
                                        PrismCrashRecovery.applyAudioDriverToggleFix(shortcut)
                                    }
                                }
                            )
                        }

                        val localeTitle = if (isJpLocale) uiStr(R.string.prism_crash_fix_locale_cn) else uiStr(R.string.prism_crash_fix_locale_jp)
                        RecoveryActionCard(
                            title = localeTitle,
                            subtitle = uiStr(R.string.prism_crash_fix_locale_sub),
                            onClick = {
                                val next = if (isJpLocale) "zh_CN.UTF-8" else "ja_JP.UTF-8"
                                applyRescue(uiStr(R.string.prism_rescue_applied_fmt, localeTitle)) {
                                    shortcut.putExtra("lc_all", next)
                                    shortcut.putExtra(PrismGameCompatEngine.EXTRA_LOCALE_EXPLICIT, "1")
                                    shortcut.putExtra(PrismGameCompatEngine.EXTRA_LOCALE_AUTO, null)
                                }
                            }
                        )

                        if (!promoteVideo) {
                            val videoTitle = uiStr(R.string.prism_crash_fix_video)
                            RecoveryActionCard(
                                title = videoTitle,
                                subtitle = uiStr(R.string.prism_crash_fix_video_sub),
                                onClick = {
                                    applyRescue(uiStr(R.string.prism_rescue_applied_fmt, videoTitle)) {
                                        shortcut.putExtra("builtinDecoder", "ffmpeg")
                                        shortcut.putExtra("softwareDecoding", "1")
                                        shortcut.putExtra("frameGen", "0")
                                    }
                                }
                            )
                        }
                    }
                }
            }

            AtelierHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(42.dp),
                    shape = buttonShape,
                    border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
                ) {
                    Text(
                        text = uiStr(R.string.ui_close),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onLaunchGame,
                    modifier = Modifier.weight(1.3f).height(42.dp),
                    shape = buttonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = uiStr(R.string.prism_rescue_launch_test),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RecoveryActionCard(
    title: String,
    subtitle: String,
    recommended: Boolean = false,
    onClick: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (recommended)
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.46f else 0.36f),
        border = BorderStroke(
            if (recommended) 1.dp else tokens.cardBorderWidth,
            if (recommended) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else tokens.cardBorderColor
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (recommended) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = uiStr(R.string.prism_crash_recommended_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

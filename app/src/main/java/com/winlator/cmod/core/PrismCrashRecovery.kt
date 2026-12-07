package com.winlator.cmod.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.winlator.cmod.MainActivity
import com.winlator.cmod.R
import com.winlator.cmod.SettingsFragment
import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.components.WindowsComponents
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contentdialog.GraphicsDriverConfigDialog
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.uiStr
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Detects premature game termination (< 15s without user exit), black-screen exits
 * (no visible game window mapped), or manual in-game Rescue triggers, and persists the
 * event synchronously to SharedPreferences so it survives Winlator's System.exit(0)
 * restart when returning to MainActivity.
 */
object PrismCrashRecovery {
    private const val PREFS_NAME = "prism_crash_recovery"
    private const val EARLY_EXIT_THRESHOLD_MS = 15_000L
    private const val BLACK_SCREEN_MIN_MS = 3_000L
    private const val BLACK_SCREEN_MAX_MS = 60_000L
    private const val PENDING_TTL_MS = 5 * 60_000L
    private const val RECENT_LOG_MAX_AGE_MS = 10 * 60_000L
    private const val LOG_TAIL_MAX_BYTES = 64 * 1024

    private const val KEY_PATH = "shortcut_path"
    private const val KEY_CONTAINER = "container_id"
    private const val KEY_NAME = "game_name"
    private const val KEY_EXIT_CODE = "exit_code"
    private const val KEY_RUNTIME_MS = "runtime_ms"
    private const val KEY_BLACK_SCREEN = "black_screen"
    private const val KEY_RECORDED_AT = "recorded_at"

    const val UNITY_FORCE_GFX_DIRECT_ARG = "-force-gfx-direct"
    private const val SAFE_DXWRAPPER_CONFIG_SEED =
        "version=2.3.1,framerate=0,async=0,asyncCache=0,vkd3dVersion=None,vkd3dLevel=12_1,ddrawrapper=none,csmt=3,gpuName=NVIDIA GeForce GTX 480,videoMemorySize=2048,strict_shader_math=1,OffscreenRenderingMode=fbo,renderer=gl"

    private val MISSING_DLL_PATTERNS: List<Regex> = listOf(
        Regex("""import_dll\s+Library\s+([A-Za-z0-9_.\-]+\.dll)""", RegexOption.IGNORE_CASE),
        Regex("""(?:cannot find|could not load|failed to load|unable to load|missing)\s+['"]?([A-Za-z0-9_.\-]+\.dll)['"]?""", RegexOption.IGNORE_CASE),
        Regex("""Module\s+['"]?([A-Za-z0-9_.\-]+\.dll)['"]?\s+not\s+found""", RegexOption.IGNORE_CASE),
        Regex("""LoadLibrary[AW]?\s*\(\s*['"]?([A-Za-z0-9_.\-]+\.dll)['"]?\s*\)\s*failed""", RegexOption.IGNORE_CASE)
    )

    enum class DiagnosticSeverity { WARN, INFO }

    enum class RescueActionKind {
        UNITY_FIX,
        EMULATOR_SWITCH,
        DXVK_231,
        DISPLAY_SERVER_SWITCH,
        WINED3D,
        DXVK_1103,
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
        val blackScreenNoWindow: Boolean = false
    )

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
            blackScreenNoWindow = prefs.getBoolean(KEY_BLACK_SCREEN, false)
        )
        prefs.edit().clear().commit()
        if (containerId <= 0 || System.currentTimeMillis() - recordedAt > PENDING_TTL_MS) return null
        return crash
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
        hasMappedGameWindow: Boolean = false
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
                blackScreenNoWindow = false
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
                blackScreenNoWindow = true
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
                blackScreenNoWindow = true
            )
        )
    }

    @JvmStatic
    fun clear(context: Context?) {
        context?.applicationContext
            ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.clear()?.commit()
    }

    /**
     * Appends a command-line argument to an execArgs string only if not already present
     * (case-insensitive whitespace-delimited token check).
     */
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
     * Toggles the shortcut's CPU emulator between FEXCore and Box64 with a safe compatibility preset.
     * Fixes 32-bit games (especially CN-patched Galgames) that hit memory/red-text crashes under FEXCore.
     */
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

    /**
     * One-tap Unity rescue:
     * 1. Appends `-force-gfx-direct` to execArgs (deduplicated).
     * 2. Ensures `WINEDEBUG=-all` in shortcut envVars.
     * 3. Applies safe DXVK (`2.3.1` or `1.10.3` on Mali) + disables async/frameGen + caps wrapper VRAM to 4096 MB if uncapped.
     */
    @JvmStatic
    @JvmOverloads
    fun applyUnityFix(shortcut: Shortcut, preferLegacyDxvk: Boolean = false): String {
        val updatedArgs = appendExecArgIfMissing(shortcut.getExtra("execArgs"), UNITY_FORCE_GFX_DIRECT_ARG)
        shortcut.putExtra("execArgs", updatedArgs)

        val env = EnvVars(shortcut.getExtra("envVars", shortcut.container.envVars ?: "").orEmpty())
        env.put("WINEDEBUG", "-all")
        if (!env.has("WINEESYNC")) env.put("WINEESYNC", "1")
        shortcut.putExtra("envVars", env.toString())

        val dxVersion = if (preferLegacyDxvk) "1.10.3" else "2.3.1"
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
            val gfxMap = GraphicsDriverConfigDialog.parseGraphicsDriverConfig(rawGfx)
            val curMem = gfxMap["maxDeviceMemory"]?.toIntOrNull() ?: 0
            if (curMem <= 0) {
                gfxMap["maxDeviceMemory"] = "4096"
                shortcut.putExtra("graphicsDriverConfig", GraphicsDriverConfigDialog.toGraphicsDriverConfig(gfxMap))
            }
        }
        return updatedArgs
    }

    /**
     * Rolls back DXVK to bundled classic 2.3.1 to avoid DXVK 2.6+ regressions.
     */
    @JvmStatic
    fun applyDxvk231RollbackFix(shortcut: Shortcut) {
        shortcut.putExtra("dxwrapper", "dxvk")
        val cfg = loadSafeDxConfig(shortcut)
        cfg.put("version", "2.3.1")
        cfg.put("async", "0")
        cfg.put("asyncCache", "0")
        shortcut.putExtra("dxwrapperConfig", cfg.toString())
    }

    /**
     * Toggles the display server between X++ (`native`) and X11 (`java`).
     * Fixes top-bar cursor offsets (Ludashi #793) and CatSystem2 hover lag.
     */
    @JvmStatic
    fun applyToggleDisplayServerFix(shortcut: Shortcut): String {
        val current = shortcut.getExtra(
            "displayServer",
            shortcut.container.getExtra("displayServer", "native") ?: "native"
        ).orEmpty().ifBlank { "native" }
        val next = if (current.equals("java", ignoreCase = true)) "native" else "java"
        shortcut.putExtra("displayServer", next)
        return next
    }

    internal fun loadSafeDxConfig(shortcut: Shortcut): KeyValueSet {
        val raw = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig ?: "").orEmpty()
        return KeyValueSet(if (raw.contains(",")) raw else SAFE_DXWRAPPER_CONFIG_SEED)
    }

    /**
     * Lightweight plain-Chinese diagnostic analyzer inspecting path, engine files, and recent Wine/DX logs.
     * Returns ordered diagnostic hints with optional recommended rescue action.
     */
    @JvmStatic
    fun analyzeCrashDiagnostics(
        exePath: String?,
        exeDir: File?,
        recentLogText: String?
    ): List<DiagnosticHint> {
        val hints = ArrayList<DiagnosticHint>()
        val log = recentLogText.orEmpty()
        val logLower = log.lowercase(Locale.ROOT)

        // 1. Missing DLL from Wine logs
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

        // 3. Unity engine detection (files or log signatures)
        val isUnity = PrismGameCompatEngine.isUnityGame(exeDir) ||
            logLower.contains("unityplayer.dll") ||
            logLower.contains("d3d11: failed to create") ||
            logLower.contains("gfxdevice")
        if (isUnity) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "检测到 Unity 引擎，推荐优先尝试 Unity 一键修复",
                    recommendedAction = RescueActionKind.UNITY_FIX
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
                    message = "日志存在 Vulkan / DXVK 报错，推荐回退 DXVK 2.3.1 或切换 WineD3D",
                    recommendedAction = RescueActionKind.DXVK_231
                )
            )
        }

        // 5b. Wine ESYNC eventfd FD exhaustion (Ludashi #692)
        val hasFdExhaustion = logLower.contains("eventfd: too many open files") ||
            (logLower.contains("too many open files") && (logLower.contains("esync") || logLower.contains("eventfd")))
        if (hasFdExhaustion) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.WARN,
                    message = "日志提示文件句柄耗尽（eventfd: Too many open files），多见于 Wine ESYNC 句柄泄漏，建议尝试在容器环境变量关闭 WINEESYNC=0 或更换 Proton 版本",
                    recommendedAction = null
                )
            )
        }

        // 6. CatSystem2 hover lag / X11 recommendation
        val profile = PrismGameCompatEngine.detectGameProfile(exeDir)
        if (profile.engineLabel.equals("CatSystem2", ignoreCase = true)) {
            hints.add(
                DiagnosticHint(
                    severity = DiagnosticSeverity.INFO,
                    message = "检测到 CatSystem2 引擎，若悬停卡顿可优先切换 X11 显示服务",
                    recommendedAction = RescueActionKind.DISPLAY_SERVER_SWITCH
                )
            )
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
                if (resolved != null) File(resolved, "logs") else File(SettingsFragment.DEFAULT_WINLATOR_PATH, "logs")
            } else {
                File(SettingsFragment.DEFAULT_WINLATOR_PATH, "logs")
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

    @JvmStatic
    fun showIfPending(activity: Activity) {
        val crash = consumePending(activity) ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val shortcutFile = File(crash.shortcutPath)
        if (!shortcutFile.isFile) return
        val manager = ContainerManager(activity)
        val container = manager.getContainerById(crash.containerId) ?: return
        val shortcut = Shortcut(container, shortcutFile)

        val exeFile = PrismGameCompatEngine.resolveShortcutExeFile(container, shortcut)
        val exeDir = exeFile?.parentFile
        val isUnity = PrismGameCompatEngine.isUnityGame(exeDir)
        val recentLog = readRecentLogSnippet(activity)
        val diagnostics = analyzeCrashDiagnostics(shortcut.path, exeDir, recentLog)
        val isMali = isMaliDeviceSafe(activity)

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setContentView(ComposeView(activity).apply {
            setContent {
                WinZTheme {
                    CrashRecoveryDialogContent(
                        crash = crash,
                        shortcut = shortcut,
                        isUnityGame = isUnity,
                        isMaliDevice = isMali,
                        diagnostics = diagnostics,
                        onApplyAndRelaunch = { toastMsg ->
                            shortcut.saveData()
                            dialog.dismiss()
                            Toast.makeText(activity, toastMsg, Toast.LENGTH_LONG).show()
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
                        onDismiss = { dialog.dismiss() }
                    )
                }
            }
        })
        dialog.show()
    }
}

@Composable
private fun CrashRecoveryDialogContent(
    crash: PrismCrashRecovery.PendingCrash,
    shortcut: Shortcut,
    isUnityGame: Boolean,
    isMaliDevice: Boolean,
    diagnostics: List<PrismCrashRecovery.DiagnosticHint>,
    onApplyAndRelaunch: (String) -> Unit,
    onOpenComponents: () -> Unit,
    onDismiss: () -> Unit
) {
    val currentWrapper = shortcut.getExtra("dxwrapper", shortcut.container.dxWrapper ?: "").orEmpty()
    val isWineD3d = currentWrapper.equals("wined3d", ignoreCase = true)
    val currentLocale = shortcut.getExtra("lc_all", shortcut.container.getLC_ALL() ?: "").orEmpty()
    val isJpLocale = currentLocale.equals("ja_JP.UTF-8", ignoreCase = true)
    val currentEmulator = shortcut.getExtra("emulator", shortcut.container.emulator ?: "FEXCore").orEmpty().ifBlank { "FEXCore" }
    val isBox64 = currentEmulator.equals("Box64", ignoreCase = true)
    val currentDisplay = shortcut.getExtra("displayServer", shortcut.container.getExtra("displayServer", "native") ?: "native").orEmpty()
    val isX11 = currentDisplay.equals("java", ignoreCase = true)
    val secs = (crash.runtimeMs / 1000.0).coerceAtLeast(0.1)

    val topRecommended = remember(isUnityGame, diagnostics) {
        when {
            diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER } ->
                PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER
            isUnityGame || diagnostics.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.UNITY_FIX } ->
                PrismCrashRecovery.RescueActionKind.UNITY_FIX
            else -> diagnostics.firstOrNull { it.recommendedAction != null }?.recommendedAction
        }
    }
    val prioritizeUnity = isUnityGame || topRecommended == PrismCrashRecovery.RescueActionKind.UNITY_FIX

    val unityActionTitle = uiStr(R.string.prism_crash_fix_unity)
    val unityActionSub = uiStr(R.string.prism_crash_fix_unity_sub)
    val unityToast = uiStr(R.string.prism_crash_retrying_unity)
    val emuSwitchTitle = if (isBox64) uiStr(R.string.prism_crash_fix_to_fex) else uiStr(R.string.prism_crash_fix_to_box64)
    val emuSwitchSub = uiStr(R.string.prism_crash_fix_emu_sub)
    val emuNextName = if (isBox64) "FEXCore" else "Box64"
    val emuToast = uiStr(R.string.prism_crash_retrying_emu, emuNextName)
    val dxvk231Title = uiStr(R.string.prism_crash_fix_dxvk231)
    val dxvk231Sub = uiStr(R.string.prism_crash_fix_dxvk231_sub)
    val dxvk231Toast = uiStr(R.string.prism_crash_retrying_dxvk231)
    val displayTitle = if (isX11) uiStr(R.string.prism_crash_fix_to_xpp) else uiStr(R.string.prism_crash_fix_to_x11)
    val displaySub = uiStr(R.string.prism_crash_fix_display_sub)
    val displayNextLabel = if (isX11) "X++" else "X11"
    val displayToast = uiStr(R.string.prism_crash_retrying_display, displayNextLabel)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().padding(12.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                uiStr(R.string.prism_crash_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                if (crash.blackScreenNoWindow)
                    uiStr(R.string.prism_crash_summary_blackscreen, crash.gameName)
                else
                    uiStr(R.string.prism_crash_summary, crash.gameName, String.format(Locale.US, "%.1f", secs), crash.exitCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Lightweight 1-line diagnostic banner
            val primaryHint = diagnostics.firstOrNull()
            if (primaryHint != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)),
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
                        diagnostics.take(2).forEach { hint ->
                            Text(
                                text = hint.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // 1. Unity 1-tap fix (prioritized to top when Unity engine is detected)
            if (prioritizeUnity) {
                RecoveryActionCard(
                    title = unityActionTitle,
                    subtitle = unityActionSub,
                    recommended = true,
                    onClick = {
                        PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = isMaliDevice)
                        onApplyAndRelaunch(unityToast)
                    }
                )
            }

            // 2. FEXCore <-> Box64 emulator switch (32-bit CN-patched Galgames & memory crash rescue)
            RecoveryActionCard(
                title = emuSwitchTitle,
                subtitle = emuSwitchSub,
                recommended = topRecommended == PrismCrashRecovery.RescueActionKind.EMULATOR_SWITCH,
                onClick = {
                    PrismCrashRecovery.applyToggleEmulatorFix(shortcut)
                    onApplyAndRelaunch(emuToast)
                }
            )

            // 3. WineD3D + CNC-DDraw <-> DXVK 1.10.3
            RecoveryActionCard(
                title = if (isWineD3d) uiStr(R.string.prism_crash_fix_dxvk) else uiStr(R.string.prism_crash_fix_wined3d),
                subtitle = if (isWineD3d) uiStr(R.string.prism_crash_fix_dxvk_sub) else uiStr(R.string.prism_crash_fix_wined3d_sub),
                recommended = topRecommended == PrismCrashRecovery.RescueActionKind.WINED3D ||
                    topRecommended == PrismCrashRecovery.RescueActionKind.DXVK_1103,
                onClick = {
                    if (isWineD3d) {
                        shortcut.putExtra("dxwrapper", "dxvk")
                        val cfg = PrismCrashRecovery.loadSafeDxConfig(shortcut)
                        cfg.put("version", "1.10.3")
                        cfg.put("async", "0")
                        cfg.put("asyncCache", "0")
                        shortcut.putExtra("dxwrapperConfig", cfg.toString())
                        onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_dxvk))
                    } else {
                        shortcut.putExtra("dxwrapper", "wined3d")
                        val cfg = PrismCrashRecovery.loadSafeDxConfig(shortcut)
                        cfg.put("ddrawrapper", "cnc-ddraw")
                        shortcut.putExtra("dxwrapperConfig", cfg.toString())
                        onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_wined3d))
                    }
                }
            )

            // 4. DXVK 2.3.1 classic rollback
            RecoveryActionCard(
                title = dxvk231Title,
                subtitle = dxvk231Sub,
                recommended = topRecommended == PrismCrashRecovery.RescueActionKind.DXVK_231,
                onClick = {
                    PrismCrashRecovery.applyDxvk231RollbackFix(shortcut)
                    onApplyAndRelaunch(dxvk231Toast)
                }
            )

            // 5. Unity 1-tap fix (shown here when not auto-prioritized)
            if (!prioritizeUnity) {
                RecoveryActionCard(
                    title = unityActionTitle,
                    subtitle = unityActionSub,
                    recommended = false,
                    onClick = {
                        PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = isMaliDevice)
                        onApplyAndRelaunch(unityToast)
                    }
                )
            }

            // 6. X++ <-> X11 display server switch
            RecoveryActionCard(
                title = displayTitle,
                subtitle = displaySub,
                recommended = topRecommended == PrismCrashRecovery.RescueActionKind.DISPLAY_SERVER_SWITCH,
                onClick = {
                    PrismCrashRecovery.applyToggleDisplayServerFix(shortcut)
                    onApplyAndRelaunch(displayToast)
                }
            )

            // 7. Locale switch (Shift-JIS <-> GBK)
            RecoveryActionCard(
                title = if (isJpLocale) uiStr(R.string.prism_crash_fix_locale_cn) else uiStr(R.string.prism_crash_fix_locale_jp),
                subtitle = uiStr(R.string.prism_crash_fix_locale_sub),
                onClick = {
                    val next = if (isJpLocale) "zh_CN.UTF-8" else "ja_JP.UTF-8"
                    shortcut.putExtra("lc_all", next)
                    onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_locale, next))
                }
            )

            // 8. FFmpeg software video decoding
            RecoveryActionCard(
                title = uiStr(R.string.prism_crash_fix_video),
                subtitle = uiStr(R.string.prism_crash_fix_video_sub),
                onClick = {
                    shortcut.putExtra("builtinDecoder", "ffmpeg")
                    shortcut.putExtra("softwareDecoding", "1")
                    shortcut.putExtra("frameGen", "0")
                    onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_video))
                }
            )

            // 9. Runtime & BGM Fix Center
            RecoveryActionCard(
                title = uiStr(R.string.prism_crash_fix_runtime),
                subtitle = uiStr(R.string.prism_crash_fix_runtime_sub),
                recommended = topRecommended == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER,
                onClick = onOpenComponents
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(uiStr(R.string.prism_crash_dismiss)) }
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
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (recommended)
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else
            MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            if (recommended) 1.dp else 0.5.dp,
            if (recommended) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = if (recommended) 8.dp else 0.dp)
                )
                if (recommended) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Text(
                            text = uiStr(R.string.prism_crash_recommended_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

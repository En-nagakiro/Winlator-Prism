package com.winlator.cmod.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.preference.PreferenceManager
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.R
import com.winlator.cmod.SettingsFragment
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.core.AppUtils
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.ProcessHelper
import com.winlator.cmod.ui.onboarding.OnboardingGpuStatus
import com.winlator.cmod.ui.onboarding.detectOnboardingGpuStatus
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

data class DeviceDiagnosticsSnapshot(
    val versionName: String,
    val versionCode: Long,
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val soc: String,
    val gpuRenderer: String,
    val driverSummary: String,
    val subreaperActive: Boolean,
    val useDri3: Boolean,
    val disableXinputGlobal: Boolean,
    val winlatorLogsEnabled: Boolean,
    val wineDebugEnabled: Boolean,
    val box64LogsEnabled: Boolean,
    val logsPath: String,
    val recentLogFiles: List<String>,
    val installedComponents: List<String>,
    val lastCrashSummary: String = ""
)

data class ContainerDiagnosticsSnapshot(
    val id: Int,
    val name: String,
    val wineVersion: String,
    val graphicsDriver: String,
    val graphicsDriverConfig: String,
    val dxWrapper: String,
    val dxWrapperConfig: String,
    val emulator: String,
    val fexCoreVersion: String,
    val fexCorePreset: String,
    val box64Version: String,
    val box64Preset: String,
    val screenSize: String,
    val displayServer: String,
    val renderer: String,
    val presentMode: String,
    val fullscreenStretched: Boolean,
    val frameGenSummary: String,
    val audioDriver: String,
    val lcAll: String,
    val startupSelection: Int,
    val winComponents: String,
    val envVars: String
)

data class ShortcutDiagnosticsSnapshot(
    val name: String,
    val containerId: Int,
    val containerName: String,
    val exeName: String,
    val steamAppId: String,
    val graphicsDriver: String,
    val graphicsDriverConfig: String,
    val dxWrapper: String,
    val dxWrapperConfig: String,
    val emulator: String,
    val fexCoreVersion: String,
    val fexCorePreset: String,
    val box64Version: String,
    val box64Preset: String,
    val screenSize: String,
    val displayServer: String,
    val renderer: String,
    val presentMode: String,
    val fullscreenStretched: Boolean,
    val frameGenSummary: String,
    val audioDriver: String,
    val lcAll: String,
    val startupSelection: Int,
    val disableXinput: Boolean,
    val execArgs: String,
    val winComponents: String,
    val envVars: String
)

object PrismDiagnosticsBuilder {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val SENSITIVE_ENV_KEY_TOKENS = listOf(
        "TOKEN", "PASS", "SECRET", "KEY", "COOKIE", "AUTH", "SESSION", "CREDENTIAL"
    )

    @JvmStatic
    fun sanitizeEnvVars(rawEnv: String?): String {
        val trimmed = rawEnv.orEmpty().trim()
        if (trimmed.isEmpty()) return ""
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        val sanitized = tokens.map { entry ->
            val eqIdx = entry.indexOf('=')
            if (eqIdx <= 0) {
                entry
            } else {
                val key = entry.substring(0, eqIdx)
                val upperKey = key.uppercase(Locale.ROOT)
                val isSensitive = SENSITIVE_ENV_KEY_TOKENS.any { upperKey.contains(it) }
                if (isSensitive) "$key=<redacted>" else entry
            }
        }
        return sanitized.joinToString(" ")
    }

    @JvmStatic
    fun extractExeName(rawPath: String?): String {
        val clean = rawPath.orEmpty().trim().trim('"')
        if (clean.isEmpty()) return "Unknown"
        val slash = maxOf(clean.lastIndexOf('\\'), clean.lastIndexOf('/'))
        return if (slash >= 0 && slash + 1 < clean.length) clean.substring(slash + 1) else clean
    }

    @JvmStatic
    fun formatFrameGenSummary(
        enabled: Boolean,
        engine: String?,
        multiplier: String?,
        targetRate: String?
    ): String {
        if (!enabled) return "off"
        val eng = if (engine.equals("lsfg", ignoreCase = true)) "LSFG" else "WFG"
        val rate = targetRate?.toIntOrNull() ?: -1
        val mult = multiplier?.toIntOrNull()?.coerceIn(2, 4) ?: 2
        return if (rate > 0) "$eng(${rate}fps)" else "$eng(${mult}x)"
    }

    @JvmStatic
    fun formatReport(
        device: DeviceDiagnosticsSnapshot,
        containers: List<ContainerDiagnosticsSnapshot> = emptyList(),
        shortcut: ShortcutDiagnosticsSnapshot? = null,
        shortcutOverview: List<ShortcutDiagnosticsSnapshot> = emptyList()
    ): String {
        val cleanManufacturer = device.manufacturer.trim()
        val cleanModel = device.model.trim()
        val deviceName = when {
            cleanManufacturer.isEmpty() -> cleanModel.ifEmpty { "Unknown" }
            cleanModel.startsWith(cleanManufacturer, ignoreCase = true) -> cleanModel
            else -> "$cleanManufacturer $cleanModel".trim()
        }

        return buildString {
            appendLine("=== Winlator Prism Diagnostics ===")
            appendLine("[Device & App]")
            appendLine("App: Winlator Prism v${device.versionName} (code ${device.versionCode})")
            appendLine("Device: $deviceName")
            appendLine("Android: ${device.androidRelease.trim().ifEmpty { "Unknown" }} (API ${device.sdkInt})")
            appendLine("SoC: ${device.soc.trim().ifEmpty { "Unknown" }}")
            appendLine("GPU: ${device.gpuRenderer.trim().ifEmpty { "Unknown" }}")
            appendLine("DefaultDriver: ${device.driverSummary.trim().ifEmpty { "Unknown" }}")
            appendLine("Subreaper: ${if (device.subreaperActive) "Active" else "Inactive"}")
            appendLine(
                "GlobalFlags: DRI3=${onOff(device.useDri3)}, " +
                    "DisableXInput=${onOff(device.disableXinputGlobal)}, " +
                    "WinlatorLogs=${onOff(device.winlatorLogsEnabled)}, " +
                    "WineDebug=${onOff(device.wineDebugEnabled)}, " +
                    "Box64Logs=${onOff(device.box64LogsEnabled)}"
            )
            appendLine("LogsDir: ${device.logsPath.trim().ifEmpty { "Winlator/logs" }}")
            val logsSummary = if (device.recentLogFiles.isEmpty()) "none" else device.recentLogFiles.joinToString(", ")
            appendLine("RecentLogs: $logsSummary")

            if (device.lastCrashSummary.isNotBlank()) {
                appendLine()
                appendLine("[Last Crash Fingerprint]")
                appendLine(device.lastCrashSummary.trim())
            }

            if (device.installedComponents.isNotEmpty()) {
                appendLine()
                appendLine("[Installed Components]")
                device.installedComponents.forEach { appendLine(it) }
            }

            if (containers.isNotEmpty()) {
                containers.forEach { c ->
                    appendLine()
                    appendContainerBlock(c)
                }
            }

            if (shortcut != null) {
                appendLine()
                appendShortcutBlock(shortcut)
            } else if (shortcutOverview.isNotEmpty()) {
                appendLine()
                appendLine("[Shortcuts (${shortcutOverview.size})]")
                shortcutOverview.forEach { s ->
                    val argsPart = if (s.execArgs.isNotBlank()) " | args=${s.execArgs}" else ""
                    val steamPart = if (s.steamAppId.isNotBlank()) " | steam=${s.steamAppId}" else ""
                    appendLine(
                        "- ${s.name} (Container #${s.containerId} ${s.containerName}) | " +
                            "${s.graphicsDriver}/${s.dxWrapper} | ${s.emulator} | ${s.screenSize}$steamPart$argsPart"
                    )
                }
            }
        }.trimEnd()
    }

    private fun StringBuilder.appendContainerBlock(c: ContainerDiagnosticsSnapshot) {
        appendLine("[Container #${c.id} · ${c.name}]")
        appendLine("Wine: ${c.wineVersion.ifBlank { "Unknown" }}")
        appendLine("Graphics: ${c.graphicsDriver.ifBlank { "wrapper" }} (${c.graphicsDriverConfig.ifBlank { "default" }})")
        appendLine("DXWrapper: ${c.dxWrapper.ifBlank { "dxvk" }} (${c.dxWrapperConfig.ifBlank { "default" }})")
        appendLine(
            "Translator: ${c.emulator.ifBlank { "FEXCore" }} " +
                "(FEX=${c.fexCoreVersion.ifBlank { DefaultVersion.FEXCORE }}/${c.fexCorePreset.ifBlank { "default" }}, " +
                "Box64=${c.box64Version.ifBlank { DefaultVersion.BOX64 }}/${c.box64Preset.ifBlank { "default" }})"
        )
        appendLine(
            "Display: ${c.screenSize.ifBlank { "1280x720" }} · ${c.displayServer} · ${c.renderer} · " +
                "Present=${c.presentMode.ifBlank { "fifo" }} · Stretch=${onOff(c.fullscreenStretched)} · FrameGen=${c.frameGenSummary}"
        )
        appendLine("Audio: ${c.audioDriver.ifBlank { "alsa" }} · Locale: ${c.lcAll.ifBlank { "default" }} · Startup: ${c.startupSelection}")
        if (c.winComponents.isNotBlank()) {
            appendLine("WinComponents: ${c.winComponents}")
        }
        val cleanEnv = sanitizeEnvVars(c.envVars)
        if (cleanEnv.isNotBlank()) {
            appendLine("EnvVars: $cleanEnv")
        }
    }

    private fun StringBuilder.appendShortcutBlock(s: ShortcutDiagnosticsSnapshot) {
        appendLine("[Game · ${s.name}]")
        appendLine("Container: #${s.containerId} ${s.containerName}")
        val sourceSuffix = if (s.steamAppId.isNotBlank()) " (Steam AppID ${s.steamAppId})" else ""
        appendLine("TargetExe: ${s.exeName}$sourceSuffix")
        appendLine("Graphics: ${s.graphicsDriver.ifBlank { "wrapper" }} (${s.graphicsDriverConfig.ifBlank { "default" }})")
        appendLine("DXWrapper: ${s.dxWrapper.ifBlank { "dxvk" }} (${s.dxWrapperConfig.ifBlank { "default" }})")
        appendLine(
            "Translator: ${s.emulator.ifBlank { "FEXCore" }} " +
                "(FEX=${s.fexCoreVersion.ifBlank { DefaultVersion.FEXCORE }}/${s.fexCorePreset.ifBlank { "default" }}, " +
                "Box64=${s.box64Version.ifBlank { DefaultVersion.BOX64 }}/${s.box64Preset.ifBlank { "default" }})"
        )
        appendLine(
            "Display: ${s.screenSize.ifBlank { "1280x720" }} · ${s.displayServer} · ${s.renderer} · " +
                "Present=${s.presentMode.ifBlank { "fifo" }} · Stretch=${onOff(s.fullscreenStretched)} · FrameGen=${s.frameGenSummary}"
        )
        appendLine(
            "Audio: ${s.audioDriver.ifBlank { "alsa" }} · Locale: ${s.lcAll.ifBlank { "default" }} · " +
                "Startup: ${s.startupSelection} · DisableXInput: ${onOff(s.disableXinput)}"
        )
        appendLine("ExecArgs: ${s.execArgs.ifBlank { "<none>" }}")
        if (s.winComponents.isNotBlank()) {
            appendLine("WinComponents: ${s.winComponents}")
        }
        val cleanEnv = sanitizeEnvVars(s.envVars)
        if (cleanEnv.isNotBlank()) {
            appendLine("EnvVars: $cleanEnv")
        }
    }

    private fun onOff(v: Boolean): String = if (v) "on" else "off"

    internal fun collectDeviceSnapshot(context: Context, cachedGpu: OnboardingGpuStatus? = null): DeviceDiagnosticsSnapshot {
        val (versionName, versionCode) = readPackageVersion(context)
        val gpuStatus = cachedGpu ?: runCatching { detectOnboardingGpuStatus(context) }.getOrNull()
        val subreaperActive = runCatching { ProcessHelper.isSubreaperAvailable() }.getOrDefault(false)
        val sp = PreferenceManager.getDefaultSharedPreferences(context)

        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty().trim().takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        } else {
            null
        } ?: Build.HARDWARE.orEmpty().trim()

        val driverLabel = gpuStatus?.let { status ->
            when {
                status.turnipSupported && status.driverVersion.isNotBlank() -> "Turnip (${status.driverVersion})"
                status.driverVersion.isNotBlank() -> status.driverVersion
                else -> "System"
            }
        }.orEmpty()

        val logsDir = resolveLogsDir(context)
        val recentLogs = collectRecentLogFiles(logsDir)
        val installedComponents = collectInstalledComponents(context)

        return DeviceDiagnosticsSnapshot(
            versionName = versionName,
            versionCode = versionCode,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            soc = soc,
            gpuRenderer = gpuStatus?.renderer.orEmpty(),
            driverSummary = driverLabel,
            subreaperActive = subreaperActive,
            useDri3 = sp.getBoolean("use_dri3", true),
            disableXinputGlobal = sp.getBoolean("xinput_toggle", false),
            winlatorLogsEnabled = sp.getBoolean("enable_winlator_logs", false),
            wineDebugEnabled = sp.getBoolean("enable_wine_debug", false),
            box64LogsEnabled = sp.getBoolean("enable_box64_logs", false),
            logsPath = logsDir.absolutePath,
            recentLogFiles = recentLogs,
            installedComponents = installedComponents,
            lastCrashSummary = com.winlator.cmod.core.PrismCrashRecovery.readLastCrashSummary(context)
        )
    }

    @JvmStatic
    fun snapshotContainer(container: Container): ContainerDiagnosticsSnapshot {
        val displayServer = if (container.getExtra("displayServer", "native") == "java") "X11" else "X++"
        val renderer = when {
            container.getUseDisplayX() -> "DisplayX"
            container.isRendererNative() -> "EGL"
            else -> "Vulkan"
        }
        val frameGen = formatFrameGenSummary(
            enabled = container.getExtra("frameGen", "0") == "1",
            engine = container.getExtra("frameGenEngine", "wfg"),
            multiplier = container.getExtra("frameGenMultiplier", "2"),
            targetRate = container.getExtra("frameGenTargetRate", "-1")
        )
        return ContainerDiagnosticsSnapshot(
            id = container.id,
            name = container.name.orEmpty().ifBlank { "Container-${container.id}" },
            wineVersion = container.wineVersion.orEmpty(),
            graphicsDriver = container.graphicsDriver.orEmpty(),
            graphicsDriverConfig = container.graphicsDriverConfig.orEmpty(),
            dxWrapper = container.dxWrapper.orEmpty(),
            dxWrapperConfig = container.dxWrapperConfig.orEmpty(),
            emulator = container.emulator.orEmpty(),
            fexCoreVersion = container.fexCoreVersion.orEmpty(),
            fexCorePreset = container.fexCorePreset.orEmpty(),
            box64Version = container.box64Version.orEmpty(),
            box64Preset = container.box64Preset.orEmpty(),
            screenSize = container.screenSize.orEmpty(),
            displayServer = displayServer,
            renderer = renderer,
            presentMode = container.rendererPresentMode.orEmpty(),
            fullscreenStretched = container.isFullscreenStretched,
            frameGenSummary = frameGen,
            audioDriver = container.audioDriver.orEmpty(),
            lcAll = container.lC_ALL.orEmpty(),
            startupSelection = container.startupSelection.toInt(),
            winComponents = container.winComponents.orEmpty(),
            envVars = container.envVars.orEmpty()
        )
    }

    @JvmStatic
    fun snapshotShortcut(shortcut: Shortcut): ShortcutDiagnosticsSnapshot {
        val c = shortcut.container
        val displayServer = if (shortcut.getExtra("displayServer", c.getExtra("displayServer", "native")) == "java") "X11" else "X++"
        val renderer = when {
            shortcut.getUseDisplayX() -> "DisplayX"
            shortcut.getRendererNative() -> "EGL"
            else -> "Vulkan"
        }
        val frameGen = formatFrameGenSummary(
            enabled = shortcut.getExtra("frameGen", c.getExtra("frameGen", "0")) == "1",
            engine = shortcut.getExtra("frameGenEngine", c.getExtra("frameGenEngine", "wfg")),
            multiplier = shortcut.getExtra("frameGenMultiplier", c.getExtra("frameGenMultiplier", "2")),
            targetRate = shortcut.getExtra("frameGenTargetRate", c.getExtra("frameGenTargetRate", "-1"))
        )
        val startup = shortcut.getExtra("startupSelection", c.startupSelection.toString())
            .toIntOrNull() ?: c.startupSelection.toInt()

        return ShortcutDiagnosticsSnapshot(
            name = shortcut.name.orEmpty().ifBlank { extractExeName(shortcut.path) },
            containerId = c.id,
            containerName = c.name.orEmpty().ifBlank { "Container-${c.id}" },
            exeName = extractExeName(shortcut.path),
            steamAppId = shortcut.getExtra("steamAppId", "").orEmpty().trim(),
            graphicsDriver = shortcut.getExtra("graphicsDriver", c.graphicsDriver).orEmpty(),
            graphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", c.graphicsDriverConfig).orEmpty(),
            dxWrapper = shortcut.getExtra("dxwrapper", c.dxWrapper).orEmpty(),
            dxWrapperConfig = shortcut.getExtra("dxwrapperConfig", c.dxWrapperConfig).orEmpty(),
            emulator = shortcut.getExtra("emulator", c.emulator).orEmpty(),
            fexCoreVersion = shortcut.getExtra("fexcoreVersion", c.fexCoreVersion).orEmpty(),
            fexCorePreset = shortcut.getExtra("fexcorePreset", c.fexCorePreset).orEmpty(),
            box64Version = shortcut.getExtra("box64Version", c.box64Version).orEmpty(),
            box64Preset = shortcut.getExtra("box64Preset", c.box64Preset).orEmpty(),
            screenSize = shortcut.getExtra("screenSize", c.screenSize).orEmpty(),
            displayServer = displayServer,
            renderer = renderer,
            presentMode = shortcut.getRendererPresentMode().orEmpty(),
            fullscreenStretched = shortcut.getExtra("fullscreenStretched", if (c.isFullscreenStretched) "1" else "0") == "1",
            frameGenSummary = frameGen,
            audioDriver = shortcut.getAudioDriver().orEmpty(),
            lcAll = shortcut.getExtra("lc_all", c.lC_ALL).orEmpty(),
            startupSelection = startup,
            disableXinput = shortcut.getExtra("disableXinput", "0") == "1",
            execArgs = shortcut.getExtra("execArgs", "").orEmpty().trim(),
            winComponents = shortcut.getExtra("wincomponents", c.winComponents).orEmpty(),
            envVars = shortcut.getExtra("envVars", c.envVars).orEmpty()
        )
    }

    internal fun buildOverviewReport(context: Context, cachedGpu: OnboardingGpuStatus? = null): String {
        val device = collectDeviceSnapshot(context, cachedGpu)
        val cm = ContainerManager(context)
        val containers = cm.containers.map { snapshotContainer(it) }
        val shortcuts = cm.loadShortcuts().map { snapshotShortcut(it) }
        return formatReport(device = device, containers = containers, shortcutOverview = shortcuts)
    }

    internal fun buildContainerReport(
        context: Context,
        container: Container,
        cachedGpu: OnboardingGpuStatus? = null
    ): String {
        val device = collectDeviceSnapshot(context, cachedGpu)
        val containerSnap = snapshotContainer(container)
        val shortcuts = ContainerManager(context).loadShortcuts()
            .filter { it.container.id == container.id }
            .map { snapshotShortcut(it) }
        return formatReport(
            device = device,
            containers = listOf(containerSnap),
            shortcutOverview = shortcuts
        )
    }

    internal fun buildShortcutReport(
        context: Context,
        shortcut: Shortcut,
        cachedGpu: OnboardingGpuStatus? = null
    ): String {
        val device = collectDeviceSnapshot(context, cachedGpu)
        val containerSnap = snapshotContainer(shortcut.container)
        val shortcutSnap = snapshotShortcut(shortcut)
        return formatReport(
            device = device,
            containers = listOf(containerSnap),
            shortcut = shortcutSnap
        )
    }

    @JvmStatic
    fun copyToClipboard(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Winlator Prism Diagnostics", text))
    }

    @JvmStatic
    fun copyShortcutDiagnosticsAsync(context: Context, shortcut: Shortcut) {
        val appCtx = context.applicationContext
        ioExecutor.execute {
            val report = runCatching { buildShortcutReport(appCtx, shortcut) }.getOrNull() ?: return@execute
            copyToClipboard(appCtx, report)
            AppUtils.showToast(context, UiStrings.get(R.string.prism_diag_copied_target, shortcut.name.orEmpty()))
        }
    }

    @JvmStatic
    fun copyContainerDiagnosticsAsync(context: Context, container: Container) {
        val appCtx = context.applicationContext
        ioExecutor.execute {
            val report = runCatching { buildContainerReport(appCtx, container) }.getOrNull() ?: return@execute
            copyToClipboard(appCtx, report)
            AppUtils.showToast(context, UiStrings.get(R.string.prism_diag_copied_target, container.name.orEmpty()))
        }
    }

    private fun readPackageVersion(context: Context): Pair<String, Long> = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val name = info.versionName ?: BuildConfig.VERSION_NAME
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        name to code
    } catch (_: PackageManager.NameNotFoundException) {
        BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong()
    }

    private fun resolveLogsDir(context: Context): File {
        val sp = PreferenceManager.getDefaultSharedPreferences(context)
        val winlatorPathUri = sp.getString("winlator_path_uri", null)
        if (!winlatorPathUri.isNullOrBlank()) {
            val resolved = runCatching { FileUtils.getFilePathFromUri(context, Uri.parse(winlatorPathUri)) }.getOrNull()
            if (!resolved.isNullOrBlank()) return File(resolved, "logs")
        }
        return File(SettingsFragment.DEFAULT_WINLATOR_PATH, "logs")
    }

    private fun collectRecentLogFiles(logsDir: File): List<String> {
        if (!logsDir.isDirectory) return emptyList()
        return runCatching {
            logsDir.listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".txt", true) || it.name.endsWith(".log", true)) }
                ?.sortedByDescending { it.lastModified() }
                ?.take(3)
                ?.map { file ->
                    val kb = maxOf(1L, (file.length() + 1023L) / 1024L)
                    "${file.name} (${kb}KB)"
                }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun collectInstalledComponents(context: Context): List<String> = runCatching {
        val mgr = ContentsManager(context)
        mgr.syncContents()
        val lines = mutableListOf<String>()
        ContentProfile.ContentType.values().forEach { type ->
            val installed = mgr.getProfiles(type)
                ?.filter { it.remoteUrl == null && !it.verName.isNullOrBlank() }
                ?.map { it.verName.trim() }
                ?.distinct()
                .orEmpty()
            if (type == ContentProfile.ContentType.CONTENT_TYPE_FEXCORE) {
                val merged = linkedSetOf("${DefaultVersion.FEXCORE} (built-in)")
                merged.addAll(installed)
                lines.add("${type}: ${merged.joinToString(", ")}")
            } else if (installed.isNotEmpty()) {
                lines.add("${type}: ${installed.joinToString(", ")}")
            }
        }
        lines
    }.getOrDefault(emptyList())
}

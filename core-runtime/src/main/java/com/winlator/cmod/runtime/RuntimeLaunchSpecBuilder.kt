package com.winlator.cmod.runtime

import com.winlator.cmod.core.AudioOutputSettings
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.GpuFamilyClassifier
import com.winlator.cmod.core.VideoDecoderSettings
import com.winlator.cmod.core.WineRegistryEditor
import com.winlator.cmod.core.model.AudioConfig
import com.winlator.cmod.core.model.ContainerConfig
import com.winlator.cmod.core.model.DisplayServer
import com.winlator.cmod.core.model.EmulatorConfig
import com.winlator.cmod.xconnector.UnixSocketConfig
import com.winlator.cmod.xenvironment.ImageFs
import java.io.File
import java.util.Locale

/**
 * Pure, deterministic builder translating an effective [ContainerConfig] and
 * [LaunchEnvironmentSnapshot] into a complete [RuntimeLaunchSpec].
 *
 * Performs zero filesystem I/O, zero Android Context lookups, and zero global state mutations.
 */
object RuntimeLaunchSpecBuilder {

    const val DISPLAYX_VK_LAYER = "VK_LAYER_DISPLAYX_display_x"
    const val WINE_DRIVERS_KEY = "Software\\Wine\\Drivers"
    const val WINE_X11_DRIVER_KEY = "Software\\Wine\\X11 Driver"

    @JvmStatic
    fun build(config: ContainerConfig, snap: LaunchEnvironmentSnapshot): RuntimeLaunchSpec {
        val rootUnix = toUnixPath(snap.imageFsRoot)
        val libDirUnix = "$rootUnix/usr/lib"
        val binDirUnix = "$rootUnix/usr/bin"
        val wineBinUnix = "${toUnixPath(snap.winePath)}/bin"
        val winePrefixUnix = toUnixPath(snap.winePrefix)
        val nativeLibUnix = toUnixPath(snap.nativeLibDir)
        val existingNormalized = snap.existingHostLibs.mapTo(HashSet()) { normalizePath(it) }

        val execEnv = EnvVars()

        // 1. Box64 & FEXCore preset environment (BOX64_NOBANNER gated by runtime debug flag, never hardcoded true).
        execEnv.put("BOX64_NOBANNER", if (snap.prefs.enableBox64BannerDebug && snap.prefs.enableBox64Logs) "0" else "1")
        execEnv.put("BOX64_DYNAREC", "1")
        if (snap.prefs.enableBox64Logs) {
            execEnv.put("BOX64_LOG", "1")
            execEnv.put("BOX64_DYNAREC_MISSING", "1")
        }
        execEnv.putAll(snap.box64PresetEnv)
        execEnv.put("BOX64_X11GLX", "1")
        execEnv.put("BOX64_NORCFILES", "1")
        execEnv.putAll(snap.fexcorePresetEnv)

        // Arm Mali / Immortalis GPU forces BOX64_MMAP32=0; non-ARM64EC + BOX64_MMAP32=1 disables placed memory mapping.
        if (GpuFamilyClassifier.isArmMaliFamily(snap.gpuRendererString)) {
            execEnv.put("BOX64_MMAP32", "0")
        }
        if ("1" == execEnv.get("BOX64_MMAP32") && !snap.isArm64EC) {
            execEnv.put("WRAPPER_DISABLE_PLACED", "1")
        }

        // 2. Core imagefs & Wine runtime environment.
        execEnv.put("HOME", rootUnix + ImageFs.HOME_PATH)
        execEnv.put("USER", ImageFs.USER)
        execEnv.put("TMPDIR", "$rootUnix/usr/tmp")
        execEnv.put("XDG_DATA_DIRS", "$rootUnix/usr/share")
        execEnv.put("LD_LIBRARY_PATH", "$libDirUnix:/system/lib64")
        execEnv.put("XDG_CONFIG_DIRS", "$rootUnix/usr/etc/xdg")
        val gstPluginDir = "$libDirUnix/gstreamer-1.0"
        execEnv.put("GST_PLUGIN_PATH", gstPluginDir)
        execEnv.put("GST_PLUGIN_SYSTEM_PATH", gstPluginDir)
        snap.gstPluginScannerPath?.takeIf { it.isNotBlank() }?.let {
            execEnv.put("GST_PLUGIN_SCANNER", normalizePath(it))
        }
        snap.gstRegistryPath?.takeIf { it.isNotBlank() }?.let {
            execEnv.put("GST_REGISTRY", normalizePath(it))
        }
        execEnv.put("FONTCONFIG_PATH", "$rootUnix/usr/etc/fonts")
        execEnv.put(
            "VK_LAYER_PATH",
            "$rootUnix/usr/share/vulkan/implicit_layer.d:$rootUnix/usr/share/vulkan/explicit_layer.d",
        )
        execEnv.put("WRAPPER_LAYER_PATH", libDirUnix)
        execEnv.put("WRAPPER_CACHE_PATH", "$rootUnix/usr/var/cache")
        execEnv.put("WINE_NO_DUPLICATE_EXPLORER", "1")
        execEnv.put("PREFIX", "$rootUnix/usr")
        execEnv.put("DISPLAY", ":0")
        execEnv.put("WINE_DISABLE_FULLSCREEN_HACK", "1")
        execEnv.put("GST_PLUGIN_FEATURE_RANK", "ximagesink:3000")
        execEnv.put(
            "ALSA_CONFIG_PATH",
            "$rootUnix/usr/share/alsa/alsa.conf:$rootUnix/usr/etc/alsa/conf.d/android_alsa.conf",
        )
        execEnv.put("ALSA_PLUGIN_DIR", "$libDirUnix/alsa-lib")
        execEnv.put("OPENSSL_CONF", "$rootUnix/usr/etc/tls/openssl.cnf")
        execEnv.put("SSL_CERT_FILE", "$rootUnix/usr/etc/tls/cert.pem")
        execEnv.put("SSL_CERT_DIR", "$rootUnix/usr/etc/tls/certs")
        execEnv.put("WINE_X11FORCEGLX", "1")
        execEnv.put("WINE_GST_NO_GL", "1")
        execEnv.put("SteamGameId", "0")
        execEnv.put("PROTON_AUDIO_CONVERT", "0")
        execEnv.put("PROTON_VIDEO_CONVERT", "0")
        execEnv.put("PROTON_DEMUX", "0")
        execEnv.put("PATH", "$wineBinUnix:$binDirUnix")
        execEnv.put("ANDROID_SYSVSHM_SERVER", rootUnix + UnixSocketConfig.SYSVSHM_SERVER_PATH)
        execEnv.put("ANDROID_RESOLV_DNS", snap.primaryDns)
        execEnv.put("WINE_NEW_NDIS", "1")
        execEnv.put("FAKE_EVDEV_DIR", "$rootUnix/dev/input")
        execEnv.put("FAKE_EVDEV_VIBRATION", "1")

        // 3. Locale, WINEPREFIX, WINEDEBUG, CPU topology, clipboard, browser, sync defaults.
        val effectiveLocale = resolveLocale(config.wine.lcAll, snap.appLocale)
        execEnv.put("LC_ALL", effectiveLocale)
        if (effectiveLocale.isNotEmpty()) {
            execEnv.put("LANG", effectiveLocale)
        }
        execEnv.put("WINEPREFIX", winePrefixUnix)
        val wineDebug = if (snap.prefs.enableWineDebug && snap.prefs.wineDebugChannels.isNotEmpty()) {
            "+" + snap.prefs.wineDebugChannels.replace(",", ",+")
        } else {
            "-all"
        }
        execEnv.put("WINEDEBUG", wineDebug)
        if (snap.wineCpuTopology.isNotEmpty()) {
            execEnv.put("WINE_CPU_TOPOLOGY", snap.wineCpuTopology)
            // Proton honors PROTON_CPU_TOPOLOGY as well; expose the same affinity-derived topology
            // to both Wine/Proton so CPU count/topology queries stay consistent.
            execEnv.put("PROTON_CPU_TOPOLOGY", snap.wineCpuTopology)
        }
        if (snap.prefs.openWithAndroidBrowser) {
            execEnv.put("WINE_OPEN_WITH_ANDROID_BROWSER", "1")
        }
        if (snap.prefs.shareAndroidClipboard) {
            execEnv.put("WINE_FROM_ANDROID_CLIPBOARD", "1")
            execEnv.put("WINE_TO_ANDROID_CLIPBOARD", "1")
        }

        // 4. Merge container/shortcut env + compat overrides (stripping MANGOHUD* and extracting user LD_PRELOAD),
        // preserving composite keys (DXVK_CONFIG, WINEDLLOVERRIDES, MESA_VK_WSI_DEBUG, VKD3D_CONFIG, TU_DEBUG).
        val baseUserEnv = LinkedHashMap<String, String>(config.env)
        val compatEnv = LinkedHashMap<String, String>(snap.compatEnvOverrides)
        baseUserEnv.remove("MANGOHUD")
        baseUserEnv.remove("MANGOHUD_CONFIG")
        compatEnv.remove("MANGOHUD")
        compatEnv.remove("MANGOHUD_CONFIG")
        val userPreload = compatEnv.remove("LD_PRELOAD") ?: baseUserEnv.remove("LD_PRELOAD")
        baseUserEnv.remove("LD_PRELOAD")

        execEnv.putAllMergingCompositeKeys(baseUserEnv)
        execEnv.putAllMergingCompositeKeys(compatEnv)
        execEnv.remove("MANGOHUD")
        execEnv.remove("MANGOHUD_CONFIG")
        normalizeFexSmcChecks(execEnv, baseUserEnv, compatEnv)

        applyAdaptiveTurnipDebug(
            execEnv,
            snap.gpuRendererString,
            snap.activeGraphicsDriverVersion,
            snap.needsTurnipSysmemOverride,
        )
        stripUnsafeFdDevFeatures(execEnv, snap.deviceManufacturer)

        if (!execEnv.has("WINEESYNC")) execEnv.put("WINEESYNC", "1")
        if (!execEnv.has("WINE_FAST_YIELD")) execEnv.put("WINE_FAST_YIELD", "1")
        if (snap.isProton && !execEnv.has("WINE_OFFSCREEN_CHECK_MS")) {
            execEnv.put("WINE_OFFSCREEN_CHECK_MS", "100")
        }
        if (config.display.displayServer == DisplayServer.NATIVE_X11) {
            execEnv.put("WINLATOR_NATIVE_X11", "1")
        }

        // 5. Audio output settings & Pulse server socket.
        val normalizedAudio = AudioConfig.normalizeDriver(config.audio.driver)
        AudioOutputSettings.apply(
            execEnv,
            normalizedAudio,
            config.audio.alsaAudioApi,
            config.audio.alsaBufferSize,
            config.audio.pulseLatencyMs,
        )
        if (normalizedAudio == AudioConfig.PULSE_DRIVER) {
            execEnv.put("PULSE_SERVER", rootUnix + UnixSocketConfig.PULSE_SERVER_PATH)
        }

        // 6. Ordered LD_PRELOAD assembly & staging plan.
        // Invariant: libandroid-sysvshm -> libfusedircache (STRICTLY BEFORE libfakeinput) -> libjpeg -> libcrypto -> user.
        val preloadTokens = LinkedHashSet<String>()
        val preloadStaging = ArrayList<PreloadCopyTask>()

        val sysvShmPath = "$libDirUnix/libandroid-sysvshm.so"
        if (sysvShmPath in existingNormalized) {
            preloadTokens.add(sysvShmPath)
        }

        val fuseDisabled = "0" == execEnv.get("PRISM_FUSE_DIRCACHE")
        val fuseSrcPath = "$nativeLibUnix/libfusedircache.so"
        val fuseDestPath = "$libDirUnix/libfusedircache.so"
        if (!fuseDisabled) {
            if (fuseSrcPath in existingNormalized) {
                preloadStaging.add(
                    PreloadCopyTask(
                        source = File(snap.nativeLibDir, "libfusedircache.so"),
                        destination = File(snap.imageFsRoot, "usr/lib/libfusedircache.so"),
                        atomic = true,
                    ),
                )
                preloadTokens.add(fuseDestPath)
            } else if (fuseDestPath in existingNormalized) {
                preloadTokens.add(fuseDestPath)
            }
        }

        val fakeInputSrcPath = "$nativeLibUnix/libfakeinput.so"
        val fakeInputDestPath = "$libDirUnix/libfakeinput.so"
        if (fakeInputSrcPath in existingNormalized) {
            preloadStaging.add(
                PreloadCopyTask(
                    source = File(snap.nativeLibDir, "libfakeinput.so"),
                    destination = File(snap.imageFsRoot, "usr/lib/libfakeinput.so"),
                    atomic = true,
                ),
            )
            preloadTokens.add(fakeInputDestPath)
        } else if (fakeInputDestPath in existingNormalized) {
            preloadTokens.add(fakeInputDestPath)
        }

        firstExisting(
            existingNormalized,
            listOf("/system/lib64/libjpeg.so", "/system_ext/lib64/libjpeg.so"),
        )?.let { preloadTokens.add(it) }

        firstExisting(
            existingNormalized,
            listOf("/system/lib64/libcrypto.so", "/system_ext/lib64/libcrypto.so", "$libDirUnix/libcrypto.so.3"),
        )?.let { preloadTokens.add(it) }

        if (!userPreload.isNullOrEmpty()) {
            for (token in userPreload.split(':')) {
                if (token.isNotEmpty()) preloadTokens.add(token)
            }
        }
        execEnv.put("LD_PRELOAD", preloadTokens.joinToString(":"))

        // 7. Video decoder settings (evaluated every launch).
        VideoDecoderSettings.apply(execEnv, config.video.builtinDecoder, config.video.softwareDecoding)
        if (execEnv.has("WINE_USE_DMO") && !snap.winedmoCompatible) {
            execEnv.remove("WINE_USE_DMO")
        }

        // 8. ARM64EC SSBS + HODLL emulator selection (applied after custom env so saved compat setting wins).
        val emulatorName = config.emulator.emulator.ifBlank { EmulatorConfig.DEFAULT_EMULATOR }
        if (snap.isArm64EC) {
            execEnv.put("WINE_FORCE_SSBS", if (config.emulator.forceSsbs) "1" else "0")
            val hoDll = if (emulatorName.lowercase(Locale.ROOT) == "fexcore") {
                "libwow64fex.dll"
            } else {
                "wowbox64.dll"
            }
            execEnv.put("HODLL", hoDll)
        }

        // 9. DisplayX environment contract.
        configureDisplayXEnvironment(execEnv, config)

        // 10. Structured argv (zero string-splitting, zero dead ldd/checkDependencies).
        val rawArgv = buildGuestArgv(execEnv, snap, wineBinUnix, binDirUnix)
        val subreaper = snap.subreaperExecutablePath?.takeIf { it.isNotBlank() }?.let { normalizePath(it) }
        val finalArgv = if (subreaper != null && rawArgv.isNotEmpty()
            && rawArgv[0].startsWith("/") && rawArgv[0] != subreaper
        ) {
            listOf(subreaper) + rawArgv
        } else {
            rawArgv
        }

        // 11. Declarative batched user.reg mutations.
        val registryOps = buildRegistryOps(config, normalizedAudio, snap.isXrandrCapable)

        // 12. Declarative emulator runtime archive plan.
        val runtimeArchives = buildRuntimeArchives(config, snap)

        return RuntimeLaunchSpec(
            workingDir = snap.imageFsRoot,
            argv = finalArgv,
            subreaperPath = subreaper,
            env = execEnv.toMap(),
            registryOps = registryOps,
            preloadStaging = preloadStaging,
            runtimeArchives = runtimeArchives,
            staleLockDir = File(snap.imageFsRoot, "usr/tmp"),
            neutralEventFile = File(snap.imageFsRoot, "dev/input/event0"),
            userRegFile = File(snap.winePrefix, "user.reg"),
            bindingPaths = config.drives.map { it.path },
        )
    }

    /**
     * Thin sink abstraction over [WineRegistryEditor] so batched registry execution is
     * deterministic and cross-platform testable without Windows NTFS `File.renameTo` hazards.
     */
    interface RegistryEditorSink : AutoCloseable {
        fun setStringValue(key: String, name: String, value: String)
        fun removeValue(key: String, name: String)
    }

    /**
     * Applies all [RegistryMutation] operations in a single batched [WineRegistryEditor] session.
     */
    @JvmStatic
    fun applyRegistryMutations(userRegFile: File, ops: List<RegistryMutation>) {
        if (ops.isEmpty()) return
        val editor = WineRegistryEditor(userRegFile)
        val sink = object : RegistryEditorSink {
            override fun setStringValue(key: String, name: String, value: String) =
                editor.setStringValue(key, name, value)

            override fun removeValue(key: String, name: String) =
                editor.removeValue(key, name)

            override fun close() = editor.close()
        }
        applyRegistryMutations(sink, ops)
    }

    @JvmStatic
    fun applyRegistryMutations(sink: RegistryEditorSink, ops: List<RegistryMutation>) {
        if (ops.isEmpty()) return
        sink.use { editor ->
            for (op in ops) {
                when (op) {
                    is RegistryMutation.SetString -> editor.setStringValue(op.key, op.valueName, op.value)
                    is RegistryMutation.RemoveValue -> editor.removeValue(op.key, op.valueName)
                }
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun applyAdaptiveTurnipDebug(
        execEnvVars: EnvVars?,
        gpuRenderer: String?,
        graphicsDriverVersion: String? = "",
        needsTurnipSysmemOverride: Boolean? = null,
    ) {
        if (execEnvVars == null) return
        val current = execEnvVars.get("TU_DEBUG")
        if (current != null && current.trim().isNotEmpty()) {
            val cleaned = EnvVars.stripTokens(current, ",", "noconform")
            if (cleaned.isNotEmpty()) {
                execEnvVars.put("TU_DEBUG", cleaned)
                return
            }
            execEnvVars.remove("TU_DEBUG")
        }
        val driverVer = graphicsDriverVersion?.trim().orEmpty()
        if (driverVer.isEmpty() || GpuFamilyClassifier.isProprietaryDriverVersion(driverVer)) {
            return
        }
        val needsSysmem = needsTurnipSysmemOverride ?: GpuFamilyClassifier.defaultNeedsTurnipSysmem(gpuRenderer)
        if (!execEnvVars.has("TU_AUTOTUNE_ALGO") && needsSysmem) {
            execEnvVars.put("TU_DEBUG", "sysmem")
        }
    }

    /**
     * Strips Samsung-OneUI-specific FD_DEV_FEATURES=enable_tp_ubwc_flag_hint=1 on non-Samsung devices
     * (prevents tile corruption on Odin 2 / OnePlus / Xiaomi Adreno 740 hardware).
     */
    @JvmStatic
    fun stripUnsafeFdDevFeatures(envVars: EnvVars?, manufacturer: String?) {
        if (envVars == null || !envVars.has("FD_DEV_FEATURES")) return
        if (manufacturer != null && manufacturer.lowercase(Locale.ROOT).contains("samsung")) return
        val raw = envVars.get("FD_DEV_FEATURES")
        if (raw == null || raw.trim().isEmpty()) return
        if (!raw.lowercase(Locale.ROOT).contains("enable_tp_ubwc_flag_hint")) return

        val delimiter = if (raw.contains(":")) ":" else ","
        val parts = raw.split(delimiter)
        val kept = StringBuilder()
        for (part in parts) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.equals("enable_tp_ubwc_flag_hint=1", ignoreCase = true)) continue
            if (kept.isNotEmpty()) kept.append(delimiter)
            kept.append(trimmed)
        }
        if (kept.isEmpty()) {
            envVars.remove("FD_DEV_FEATURES")
        } else {
            envVars.put("FD_DEV_FEATURES", kept.toString())
        }
    }

    @JvmStatic
    fun configureDisplayXEnvironment(execEnv: EnvVars, config: ContainerConfig) {
        val display = config.display
        val surfaceFormat = display.surfaceFormat.wireValue
        execEnv.put("WRAPPER_SURFACE_FORMAT", surfaceFormat)
        if (display.useDisplayX) {
            execEnv.put("DISPLAYX_SURFACE_FORMAT", surfaceFormat)
            execEnv.put("DISPLAYX_PRESENT_MODE", display.displayXPresentMode)
        } else {
            execEnv.remove("DISPLAYX_SURFACE_FORMAT")
            execEnv.remove("DISPLAYX_PRESENT_MODE")
        }

        if (display.useDisplayX && display.trueDisplayX) {
            execEnv.put("VK_INSTANCE_LAYERS", DISPLAYX_VK_LAYER)
            if (display.displayXDynamicRange == "hdr") {
                execEnv.put("DXVK_HDR", "1")
            }
        } else {
            val existing = execEnv.get("VK_INSTANCE_LAYERS")
            val filtered = existing.split(':')
                .filter { it.isNotEmpty() && it != DISPLAYX_VK_LAYER }
            if (filtered.isNotEmpty()) {
                execEnv.put("VK_INSTANCE_LAYERS", filtered.joinToString(":"))
            } else {
                execEnv.remove("VK_INSTANCE_LAYERS")
            }
        }
    }

    private fun buildGuestArgv(
        execEnv: EnvVars,
        snap: LaunchEnvironmentSnapshot,
        wineBinUnix: String,
        binDirUnix: String,
    ): List<String> {
        val overridden = execEnv.get("GUEST_PROGRAM_LAUNCHER_COMMAND")
        if (overridden.isNotEmpty()) {
            return overridden.split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        val args = snap.guestCommandArgs
        if (args.isEmpty()) return emptyList()
        return if (snap.isArm64EC) {
            val head = args.first()
            val resolvedHead = if (head.startsWith("/")) head else "$wineBinUnix/$head"
            listOf(resolvedHead) + args.drop(1)
        } else {
            listOf("$binDirUnix/box64") + args
        }
    }

    private fun buildRegistryOps(
        config: ContainerConfig,
        normalizedAudio: String,
        isXrandrCapable: Boolean,
    ): List<RegistryMutation> {
        val ops = ArrayList<RegistryMutation>(4)
        val wineAudio = if (normalizedAudio == AudioConfig.PULSE_DRIVER) "pulse" else "alsa"
        ops.add(RegistryMutation.SetString(WINE_DRIVERS_KEY, "Audio", wineAudio))

        if (isXrandrCapable) {
            ops.add(RegistryMutation.SetString(WINE_X11_DRIVER_KEY, "EmulateModelist", "Y"))
            ops.add(RegistryMutation.SetString(WINE_X11_DRIVER_KEY, "EmulateModeset", "Y"))
        } else {
            ops.add(RegistryMutation.RemoveValue(WINE_X11_DRIVER_KEY, "EmulateModelist"))
            ops.add(RegistryMutation.RemoveValue(WINE_X11_DRIVER_KEY, "EmulateModeset"))
        }

        if (config.display.displayServer == DisplayServer.NATIVE_X11) {
            ops.add(RegistryMutation.SetString(WINE_X11_DRIVER_KEY, "ClientSideWithRender", "N"))
        }
        return ops
    }

    private fun buildRuntimeArchives(
        config: ContainerConfig,
        snap: LaunchEnvironmentSnapshot,
    ): List<RuntimeAssetOp> {
        val ops = ArrayList<RuntimeAssetOp>(2)
        if (snap.isArm64EC) {
            val system32 = File(snap.winePrefix, "drive_c/windows/system32")
            val wowboxVer = config.emulator.box64Version.ifBlank { DefaultVersion.WOWBOX64 }
            val fexVer = config.emulator.fexcoreVersion.ifBlank { DefaultVersion.FEXCORE }
            ops.add(
                RuntimeAssetOp(
                    kind = RuntimeAssetOp.Kind.WOWBOX64,
                    version = wowboxVer,
                    bundledAsset = "wowbox64/wowbox64-$wowboxVer.tzst",
                    destination = system32,
                ),
            )
            val fexDest = if (fexVer == DefaultVersion.FEXCORE) snap.imageFsRoot else system32
            ops.add(
                RuntimeAssetOp(
                    kind = RuntimeAssetOp.Kind.FEXCORE,
                    version = fexVer,
                    bundledAsset = "fexcore/fexcore-$fexVer.tzst",
                    destination = fexDest,
                ),
            )
        } else {
            val rawBoxVer = config.emulator.box64Version.ifBlank { DefaultVersion.BOX64 }
            val boxVer = if (rawBoxVer == "0.4.2") DefaultVersion.BOX64 else rawBoxVer
            ops.add(
                RuntimeAssetOp(
                    kind = RuntimeAssetOp.Kind.BOX64,
                    version = boxVer,
                    bundledAsset = "box64/box64-$boxVer.tzst",
                    destination = snap.imageFsRoot,
                ),
            )
        }
        return ops
    }

    private fun resolveLocale(configuredLcAll: String, appLocale: String): String {
        val trimmed = configuredLcAll.trim()
        if (trimmed.isNotEmpty()) return trimmed
        val parts = appLocale.replace('-', '_').split('_')
        val lang = parts.getOrNull(0)?.lowercase(Locale.ROOT) ?: ""
        val country = parts.getOrNull(1)?.uppercase(Locale.ROOT) ?: ""
        return if (lang == "zh") {
            if (country == "TW" || country == "HK" || country == "MO") "zh_TW.UTF-8" else "zh_CN.UTF-8"
        } else {
            ""
        }
    }

    private fun normalizeFexSmcChecks(
        execEnv: EnvVars,
        baseUserEnv: Map<String, String>,
        compatEnv: Map<String, String>,
    ) {
        val preferred = pickSmcValue(compatEnv)
            ?: pickSmcValue(baseUserEnv)
            ?: pickSmcValue(execEnv)
            ?: return
        execEnv.put("FEX_SMCCHECKS", preferred)
        execEnv.put("FEX_SMC_CHECKS", preferred)
    }

    private fun pickSmcValue(env: Map<String, String>): String? =
        env["FEX_SMCCHECKS"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: env["FEX_SMC_CHECKS"]?.trim()?.takeIf { it.isNotEmpty() }

    private fun pickSmcValue(env: EnvVars): String? =
        env.get("FEX_SMCCHECKS").trim().takeIf { it.isNotEmpty() }
            ?: env.get("FEX_SMC_CHECKS").trim().takeIf { it.isNotEmpty() }

    private fun firstExisting(existing: Set<String>, candidates: List<String>): String? =
        candidates.firstOrNull { normalizePath(it) in existing }

    private fun toUnixPath(file: File): String = normalizePath(file.path)

    private fun normalizePath(path: String): String =
        path.replace('\\', '/').trimEnd('/')
}

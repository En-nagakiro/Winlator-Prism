package com.winlator.cmod.core

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.session.RuntimeAssetExtractor
import java.io.File
import java.util.Locale

/**
 * Prism automated game compatibility engine for light/medium PC titles, Visual Novels (Galgames),
 * and classic strategy/2D games:
 * 1. Scans game folders for local translation/hook proxy DLLs and merges native,builtin into WINEDLLOVERRIDES
 *    while strictly excluding graphics translation wrappers (d3d8/9/10/11/dxgi/ddraw/opengl32/vulkan-1).
 * 2. Performs fast static engine detection (Kirikiri, BGI, Siglus, Artemis, YU-RIS, QLIE, CatSystem2,
 *    RealLive, Ren'Py, NScripter, LiveMaker, Majiro, RPG Maker, Classic SLG/DDraw) to auto-configure
 *    direct touch, rendering, video decoding, and locale hints.
 * 3. Provides 1-tap scene templates usable from both Full and Lite editors.
 */
object PrismGameCompatEngine {
    private const val TAG = "PrismCompat"

    enum class SceneProfile(val id: String) {
        GALGAME("galgame"),
        STRATEGY_RETRO("strategy"),
        ACTION_3D("action3d");

        companion object {
            @JvmStatic
            fun fromId(id: String?): SceneProfile? =
                entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
        }
    }

    data class GameDetectionResult(
        val profile: SceneProfile?,
        val engineLabel: String?,
        val proxyDlls: List<String>,
        val suggestJapaneseLocale: Boolean
    )

    data class PathWarningAnalysis(
        val hasNonAscii: Boolean,
        val nonAsciiSegments: List<String>,
        val isOnExternalDDrive: Boolean,
        val isSmallFileGalgameHint: Boolean,
        val normalizedPath: String
    ) {
        val shouldWarnBeforeLaunch: Boolean get() = hasNonAscii
    }

    /**
     * Common hook / localization / audio / runtime proxy DLLs that Wine defaults to builtin
     * and would ignore unless overridden to native,builtin.
     * Graphics API DLLs (d3d8/9/10/11/dxgi/ddraw/opengl32/vulkan-1) are intentionally EXCLUDED
     * by default so DXVK / VKD3D / CNC-DDraw are never disrupted. Advanced users can opt-in per
     * shortcut via extra `prismAllowGpuProxyDll=1` for local d3d9/ddraw Chinese hook wrappers.
     */
    const val EXTRA_ALLOW_GPU_PROXY_DLL = "prismAllowGpuProxyDll"
    const val EXTRA_IGNORE_PATH_WARN = "prismIgnorePathWarn"
    /**
     * Set whenever the user explicitly picks a shortcut locale (including "Follow Container"
     * or the empty "Default" choice), so automatic Japanese-locale detection never overrides it.
     */
    const val EXTRA_LOCALE_EXPLICIT = "prismLocaleExplicit"
    /** Marker for a locale that was filled in automatically by engine detection. */
    const val EXTRA_LOCALE_AUTO = "prismLocaleAuto"
    /** Set when the user explicitly picks a DDraw wrapper, preventing automatic TVP2 migration. */
    const val EXTRA_DDRAW_COMPAT_EXPLICIT = "prismDdrawCompatExplicit"
    /** Marker for a DDraw wrapper filled in automatically by engine detection/migration. */
    const val EXTRA_DDRAW_COMPAT_AUTO = "prismDdrawCompatAuto"
    private const val EXTRA_PRESENT_MODE_FIFO_MIGRATED = "prismPresentModeFifoMigrated"
    private const val JAPANESE_LOCALE = "ja_JP.UTF-8"
    private const val TVP2_CORE_MARKER = "TVP(KIRIKIRI) 2 core"

    private val SAFE_PROXY_DLLS: Set<String> = setOf(
        // Popular Chinese/English localization hook targets for Visual Novels & retro games
        "version", "winmm", "dinput8", "dinput", "dsound", "msimg32",
        "winhttp", "dbghelp", "usp10", "uxtheme", "comctl32", "shlwapi",
        "ole32", "oleaut32", "imm32", "wtsapi32", "iphlpapi", "wsock32",
        // Classic middleware & audio/video DLLs shipped beside game exes
        "binkw32", "bink2w32", "bink2w64", "ijl15", "fmod", "fmodex", "fmod64",
        "bass", "openal32", "xinput1_3", "xinput1_4", "d3dcompiler_43", "d3dcompiler_47",
        // Bundled MSVC runtimes inside game folders
        "msvcr100", "msvcp100", "msvcr120", "msvcp120", "vcruntime140", "msvcp140"
    )

    private val OPT_IN_GPU_PROXY_DLLS: Set<String> = setOf(
        "d3d9", "ddraw"
    )

    private val EXCLUDED_GRAPHICS_DLLS: Set<String> = setOf(
        "d3d8", "d3d9", "d3d10", "d3d10_1", "d3d10core", "d3d11", "dxgi", "ddraw", "opengl32", "vulkan-1"
    )

    private val GALGAME_PATH_EXACT_TOKENS: Set<String> = setOf(
        "galgame", "galgames", "gal", "visualnovel", "krkr", "kirikiri", "siglus", "siglusengine",
        "catsystem", "catsystem2", "ethornell", "bgi", "renpy", "rpgmaker", "yuzusoft", "yuris"
    )

    private val GALGAME_PATH_PHRASES: List<String> = listOf(
        "visual novel", "rpg maker", "yu-ris",
        "视觉小说", "柚子社", "千恋万花", "千恋＊万花", "魔女的夜宴", "白色相簿", "夏日口袋"
    )

    private val PATH_TOKEN_SPLIT_REGEX = Regex("""[^a-z0-9]+""")
    private val CN_PATCH_CUE_REGEX = Regex("""(?:^|[^a-z0-9])(?:chs|cht|cn)(?:[^a-z0-9]|$)""")
    private val BGI_NUMBERED_ARC_REGEX = Regex("""^data0\d{4}\.arc$""")
    private val KOEI_SAN_EXE_REGEX = Regex("""^san(?:9|10|11|12)(?:pk(?:tc)?|tc|cn|jp|w)?(?:[_-].*)?\.exe$""")
    private val TAIKO5_EXE_REGEX = Regex("""^taiko5(?:dx)?(?:[_-].*)?\.exe$""")

    @JvmStatic
    fun hasNonAsciiPath(path: String?): Boolean {
        val cleaned = cleanRawPath(path)
        if (cleaned.isEmpty()) return false
        for (ch in cleaned) {
            if (ch.code > 0x7F) return true
        }
        return false
    }

    @JvmStatic
    @JvmOverloads
    fun analyzePathWarning(exePath: String?, exeDir: File? = null): PathWarningAnalysis {
        val cleaned = cleanRawPath(exePath)
        val normalized = cleaned.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotBlank() }
        val nonAsciiSegments = segments.filter { seg -> seg.any { it.code > 0x7F } }
        val lower = normalized.lowercase(Locale.ROOT)
        val isExternalD = (normalized.length >= 2 && normalized[0].equals('d', ignoreCase = true) && normalized[1] == ':') ||
            lower.contains("/storage/emulated/0/download") ||
            lower.contains("/sdcard/download")

        val pathSuggestsGal = pathSuggestsGalgame(normalized)
        val dirSuggestsGal = if (exeDir != null && exeDir.exists()) {
            val dir = if (exeDir.isDirectory) exeDir else exeDir.parentFile
            val detected = detectGameProfile(exeDir)
            detected.profile == SceneProfile.GALGAME || hasManySmallLooseFiles(dir)
        } else {
            false
        }
        return PathWarningAnalysis(
            hasNonAscii = nonAsciiSegments.isNotEmpty(),
            nonAsciiSegments = nonAsciiSegments,
            isOnExternalDDrive = isExternalD,
            isSmallFileGalgameHint = isExternalD && (pathSuggestsGal || dirSuggestsGal),
            normalizedPath = normalized
        )
    }

    @JvmStatic
    fun isUnityGame(exeDir: File?): Boolean {
        if (exeDir == null) return false
        val dir = if (exeDir.isDirectory) exeDir else exeDir.parentFile
        if (dir == null || !dir.isDirectory) return false
        val entries = dir.listFiles() ?: return false
        for (entry in entries) {
            val lower = entry.name.lowercase(Locale.ROOT)
            if (entry.isFile && (
                    lower == "unityplayer.dll" ||
                    lower == "unitycrashhandler64.exe" ||
                    lower == "unitycrashhandler32.exe" ||
                    lower == "gameassembly.dll"
                )
            ) {
                return true
            }
            if (entry.isDirectory && lower.endsWith("_data")) {
                if (File(entry, "globalgamemanagers").isFile ||
                    File(entry, "resources.assets").isFile ||
                    File(entry, "Managed").isDirectory ||
                    File(entry, "il2cpp_data").isDirectory
                ) {
                    return true
                }
            }
        }
        return false
    }

    private fun pathSuggestsGalgame(normalizedPath: String): Boolean {
        val lower = normalizedPath.lowercase(Locale.ROOT)
        if (GALGAME_PATH_PHRASES.any { lower.contains(it) }) return true
        for (segment in lower.split('/')) {
            if (segment.isBlank()) continue
            val tokens = PATH_TOKEN_SPLIT_REGEX.split(segment).filter { it.isNotEmpty() }
            if (tokens.any { it in GALGAME_PATH_EXACT_TOKENS }) return true
        }
        return false
    }

    private fun isUnrealGame(dir: File?, exeLower: String): Boolean {
        if (dir == null || !dir.isDirectory) return false
        if (File(dir, "Engine/Binaries").isDirectory) return true
        if (exeLower.endsWith("-win64-shipping.exe") || exeLower.endsWith("-win32-shipping.exe")) {
            return true
        }
        val dirName = dir.name.lowercase(Locale.ROOT)
        val parent = dir.parentFile
        if ((dirName == "win64" || dirName == "win32") && parent?.name.equals("binaries", ignoreCase = true)) {
            val gameRoot = parent?.parentFile
            if (gameRoot != null && (
                    File(gameRoot, "Engine/Binaries").isDirectory ||
                    gameRoot.parentFile?.let { File(it, "Engine/Binaries").isDirectory } == true
                )
            ) {
                return true
            }
        }
        return false
    }

    private fun isSource2Game(fileNamesLower: Set<String>, exeLower: String): Boolean {
        return "engine2.dll" in fileNamesLower ||
            ("tier0.dll" in fileNamesLower && (exeLower == "cs2.exe" || "vstdlib.dll" in fileNamesLower))
    }

    private fun cleanRawPath(path: String?): String =
        path?.trim()?.trim('"')?.trim('\'').orEmpty()

    private fun hasManySmallLooseFiles(dir: File?): Boolean {
        if (dir == null || !dir.isDirectory) return false
        val entries = dir.listFiles() ?: return false
        var smallCount = 0
        for (f in entries) {
            if (f.isFile && f.length() in 1L..524_288L) {
                smallCount++
                if (smallCount >= 40) return true
            }
        }
        return false
    }

    @JvmStatic
    @JvmOverloads
    fun detectLocalProxyDlls(gameDir: File?, allowGpuProxyDll: Boolean = false): List<String> {
        if (gameDir == null || !gameDir.isDirectory) return emptyList()
        val files = gameDir.listFiles() ?: return emptyList()
        val found = LinkedHashSet<String>()
        for (f in files) {
            if (!f.isFile) continue
            val lower = f.name.lowercase(Locale.ROOT)
            if (!lower.endsWith(".dll")) continue
            val stem = lower.removeSuffix(".dll")
            if (allowGpuProxyDll && stem in OPT_IN_GPU_PROXY_DLLS) {
                found.add(stem)
                continue
            }
            if (stem in EXCLUDED_GRAPHICS_DLLS) continue
            if (stem in SAFE_PROXY_DLLS) found.add(stem)
        }
        return found.sorted()
    }

    @JvmStatic
    @JvmOverloads
    fun mergeDllOverrides(existing: String?, dllStems: List<String>, allowGpuProxyDll: Boolean = false): String {
        val base = existing?.trim().orEmpty()
        if (dllStems.isEmpty()) return base

        val alreadyConfigured = HashSet<String>()
        if (base.isNotEmpty()) {
            for (segment in base.split(';')) {
                val eq = segment.indexOf('=')
                val namesPart = if (eq >= 0) segment.substring(0, eq) else segment
                for (name in namesPart.split(',')) {
                    val clean = name.trim().lowercase(Locale.ROOT).removeSuffix(".dll")
                    if (clean.isNotEmpty()) alreadyConfigured.add(clean)
                }
            }
        }

        val toAdd = dllStems
            .map { it.trim().lowercase(Locale.ROOT).removeSuffix(".dll") }
            .filter { stem ->
                stem.isNotEmpty() &&
                    stem !in alreadyConfigured &&
                    (stem !in EXCLUDED_GRAPHICS_DLLS || (allowGpuProxyDll && stem in OPT_IN_GPU_PROXY_DLLS))
            }
            .distinct()

        if (toAdd.isEmpty()) return base
        val addition = "${toAdd.joinToString(",")}=n,b"
        return if (base.isEmpty()) addition else "$base;$addition"
    }

    @JvmStatic
    fun detectGameProfile(exeFile: File?): GameDetectionResult {
        if (exeFile == null) return GameDetectionResult(null, null, emptyList(), false)
        val dir = if (exeFile.isDirectory) exeFile else exeFile.parentFile
        val exeLower = if (exeFile.isDirectory) "" else exeFile.name.lowercase(Locale.ROOT)
        val entries = dir?.listFiles()?.toList().orEmpty()
        val fileNamesLower = entries.asSequence()
            .filter { it.isFile }
            .map { it.name.lowercase(Locale.ROOT) }
            .toSet()
        val dirNamesLower = entries.asSequence()
            .filter { it.isDirectory }
            .map { it.name.lowercase(Locale.ROOT) }
            .toSet()
        val namesLower = entries.map { it.name.lowercase(Locale.ROOT) }

        val proxyDlls = detectLocalProxyDlls(dir)
        val hasKana = entries.any { containsJapaneseKana(it.name) } ||
            (!exeFile.isDirectory && containsJapaneseKana(exeFile.name))
        val hasCnPatchCue = namesLower.any {
            CN_PATCH_CUE_REGEX.containsMatchIn(it) || it.contains("汉化") || it.contains("中文")
        } || proxyDlls.any { it in setOf("version", "winmm", "dinput8", "usp10", "msimg32") }
        val suggestJp = hasKana && !hasCnPatchCue

        val unity = isUnityGame(dir)
        val unreal = isUnrealGame(dir, exeLower)
        val source2 = isSource2Game(fileNamesLower, exeLower)
        val isModern3d = unity || unreal || source2
        val gameDataDir = entries.firstOrNull { it.isDirectory && it.name.equals("gamedata", ignoreCase = true) }
        val dataDir = entries.firstOrNull { it.isDirectory && it.name.equals("data", ignoreCase = true) }

        // 1. Visual Novel / Galgame & RPG Maker detection
        val vnEngine: String? = when {
            fileNamesLower.any { it.endsWith(".xp3") } ||
                exeLower == "krkr.exe" ||
                exeLower.startsWith("krkr") ||
                "krkr.exe" in fileNamesLower ->
                "Kirikiri"
            exeLower == "bgi.exe" ||
                "bgi.exe" in fileNamesLower ||
                "bgi.gdb" in fileNamesLower ||
                "sysgrp.arc" in fileNamesLower ||
                (!isModern3d && (
                    fileNamesLower.any { BGI_NUMBERED_ARC_REGEX.matches(it) } ||
                    ("data01.arc" in fileNamesLower && ("data02.arc" in fileNamesLower || "bgi.ini" in fileNamesLower || "sys.arc" in fileNamesLower))
                )) ->
                "BGI / Ethornell"
            exeLower.contains("siglusengine") ||
                ("game.pck" in fileNamesLower && "scene.pck" in fileNamesLower) ||
                (!isModern3d && "gameexe.dat" in fileNamesLower) ->
                "SiglusEngine"
            !isModern3d && fileNamesLower.any { it.endsWith(".pfs") } ->
                "Artemis"
            !isModern3d && fileNamesLower.any { it.endsWith(".ypf") } ->
                "YU-RIS"
            !isModern3d && gameDataDir != null && (
                fileNamesLower.any {
                    it.endsWith(".pack") && (
                        it.startsWith("data") || it.startsWith("bgm") || it.startsWith("voice") || it.startsWith("se")
                    )
                } ||
                gameDataDir.listFiles().orEmpty().any {
                    it.isFile && it.name.lowercase(Locale.ROOT).endsWith(".pack")
                }
            ) ->
                "QLIE"
            !isModern3d && fileNamesLower.any { it.endsWith(".int") } && (
                "scene.int" in fileNamesLower ||
                "config.int" in fileNamesLower ||
                "update.int" in fileNamesLower ||
                "image.int" in fileNamesLower ||
                ((exeLower == "cs2.exe" || exeLower.startsWith("cs2_")) &&
                    fileNamesLower.any { it.endsWith(".hg3") || it.endsWith(".fes") || it.endsWith(".cst") })
            ) ->
                "CatSystem2"
            !isModern3d && ("seen.txt" in fileNamesLower || "gameexe.ini" in fileNamesLower || fileNamesLower.any { it.endsWith(".g00") }) ->
                "RealLive"
            "nscript.dat" in fileNamesLower || "arc.nsa" in fileNamesLower || "arc.sar" in fileNamesLower ->
                "NScripter"
            !isModern3d && (
                fileNamesLower.any { it.endsWith(".lsb") } ||
                ("live.dll" in fileNamesLower && (fileNamesLower.any { it.endsWith(".ext") } || "live.exe" in fileNamesLower))
            ) ->
                "LiveMaker"
            "renpy" in dirNamesLower ->
                "Ren'Py"
            "rpg_rt.exe" in fileNamesLower || fileNamesLower.any { it.startsWith("game.rgss") } ||
                File(dir, "www/js/rpg_core.js").isFile || File(dir, "js/rmmz_core.js").isFile ->
                "RPG Maker"
            !isModern3d && fileNamesLower.any { it.endsWith(".pna") || it.endsWith(".rio") } ->
                "AdvHD / Visual Novel"
            else -> null
        }
        if (vnEngine != null) {
            return GameDetectionResult(SceneProfile.GALGAME, vnEngine, proxyDlls, suggestJp)
        }

        // 2. Classic Strategy / SLG / 2D Retro detection
        val hasH3Lod = dataDir?.listFiles().orEmpty().any {
            it.isFile && it.name.equals("h3bitmap.lod", ignoreCase = true)
        }
        val strategyEngine: String? = if (!isModern3d) {
            when {
                KOEI_SAN_EXE_REGEX.matches(exeLower) ->
                    "KOEI Strategy"
                exeLower.startsWith("heroes3") ||
                    exeLower.contains("h3hota") ||
                    (exeLower.contains("hd_launcher") && (
                        fileNamesLower.any {
                            it.startsWith("heroes3") || it.startsWith("h3hota") || it == "h3blade.exe" || it == "h3sod.exe"
                        } || hasH3Lod
                    )) ->
                    "Heroes / Classic SLG"
                TAIKO5_EXE_REGEX.matches(exeLower) || "ddraw.ini" in fileNamesLower || "cnc-ddraw.ini" in fileNamesLower ->
                    "Classic 2D / DDraw"
                fileNamesLower.any { it.endsWith(".mid") || it.endsWith(".wma") } && "binkw32.dll" in fileNamesLower ->
                    "Classic PC Strategy"
                else -> null
            }
        } else {
            null
        }
        if (strategyEngine != null) {
            return GameDetectionResult(SceneProfile.STRATEGY_RETRO, strategyEngine, proxyDlls, suggestJp)
        }

        // 3. Modern 3D engines
        if (unity || unreal) {
            return GameDetectionResult(SceneProfile.ACTION_3D, if (unity) "Unity" else "Unreal", proxyDlls, false)
        }

        return GameDetectionResult(null, null, proxyDlls, suggestJp)
    }

    private fun containsJapaneseKana(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u3040'..'\u309F' || ch in '\u30A0'..'\u30FF') return true
        }
        return false
    }

    @JvmStatic
    fun resolveShortcutExeFile(container: Container?, shortcut: Shortcut?): File? {
        if (shortcut == null) return null
        val steamAppId = shortcut.getExtra("steamAppId").trim().toIntOrNull()
        val rawPath = shortcut.path?.trim()?.trim('"')?.trim('\'') ?: return null
        if (steamAppId != null && steamAppId > 0 &&
            rawPath.lowercase(Locale.ROOT).endsWith("steam.exe") &&
            container?.rootDir != null
        ) {
            val specFile = File(container.rootDir, ".wine/drive_c/Program Files (x86)/Steam/ludashi-game-$steamAppId.txt")
            val realWinPath = runCatching {
                specFile.takeIf { it.isFile }?.readLines()?.firstOrNull()?.trim()
            }.getOrNull()
            if (!realWinPath.isNullOrBlank()) {
                resolvePathInContainer(container, realWinPath)?.let { return it }
            }
        }
        return resolvePathInContainer(container, rawPath)
    }

    private fun resolvePathInContainer(container: Container?, raw: String): File? {
        if (raw.isEmpty()) return null

        // Direct filesystem path (from FileManager createShortcutDirectly / runFileDirectly)
        if (raw.startsWith("/")) {
            val f = File(raw)
            if (f.exists()) return f
        }

        // Wine DOS path like C:\... or D:\...
        if (raw.length >= 3 && raw[1] == ':' && (raw[2] == '\\' || raw[2] == '/')) {
            val driveLetter = raw[0].uppercaseChar().toString()
            val relPath = raw.substring(3).replace('\\', '/')
            if (driveLetter == "C" && container?.rootDir != null) {
                val f = File(container.rootDir, ".wine/drive_c/$relPath")
                if (f.exists()) return f
            } else if (container != null) {
                for (drive in container.drivesIterator()) {
                    if (drive.size >= 2 && drive[0].equals(driveLetter, ignoreCase = true)) {
                        val f = File(drive[1], relPath)
                        if (f.exists()) return f
                    }
                }
            }
            val direct = File(raw)
            if (direct.exists()) return direct
        }
        return null
    }

    private val DOTNET_CORE_MARKERS: Set<String> = setOf("hostfxr.dll", "coreclr.dll")

    private fun isDotNetCoreMarkerFile(file: File): Boolean {
        if (!file.isFile) return false
        val lower = file.name.lowercase(Locale.ROOT)
        return lower.endsWith(".runtimeconfig.json") || lower in DOTNET_CORE_MARKERS
    }

    /**
     * Detects .NET Core / .NET 5+ (CoreCLR) games by checking [gameDir] and its direct
     * subdirectories for `*.runtimeconfig.json`, `hostfxr.dll`, or `coreclr.dll`.
     */
    @JvmStatic
    fun isDotNetCoreGame(gameDir: File?): Boolean {
        if (gameDir == null || !gameDir.isDirectory) return false
        val top = gameDir.listFiles() ?: return false
        if (top.any { isDotNetCoreMarkerFile(it) }) return true
        return top.any { entry ->
            entry.isDirectory && (entry.listFiles()?.any { isDotNetCoreMarkerFile(it) } == true)
        }
    }

    /**
     * Applies non-invasive CoreCLR runtime defaults for Wine + FEX when [gameDir] is a
     * .NET Core / .NET 5+ game. Never overrides values explicitly configured by the user.
     *
     * - `DOTNET_SYSTEM_GLOBALIZATION_USENLS=true`: avoids Wine's incomplete ICU symbols while
     *   preserving full CJK/locale collation (unlike invariant mode).
     * - `DOTNET_EnableWriteXorExecute=0`: prevents CoreCLR W^X double-mapping spin hangs under FEX.
     */
    @JvmStatic
    fun applyDotNetCoreCompat(gameDir: File?, envVars: EnvVars): Boolean {
        if (!isDotNetCoreGame(gameDir)) return false
        var changed = false
        if (!envVars.has("DOTNET_SYSTEM_GLOBALIZATION_USENLS")) {
            envVars.put("DOTNET_SYSTEM_GLOBALIZATION_USENLS", "true")
            changed = true
        }
        if (!envVars.has("DOTNET_EnableWriteXorExecute")) {
            envVars.put("DOTNET_EnableWriteXorExecute", "0")
            changed = true
        }
        if (changed) {
            runCatching {
                Log.i(TAG, "Applied .NET Core compatibility defaults for ${gameDir?.name ?: "game"}")
            }
        }
        return changed
    }

    /**
     * Called right before launching GuestProgramLauncherComponent in XServerDisplayActivity.
     * Applies non-invasive .NET Core guards and local proxy DLL overrides (native,builtin)
     * for Chinese patches & classic middleware.
     */
    @JvmStatic
    fun applyLaunchCompat(context: Context?, container: Container?, shortcut: Shortcut?, envVars: EnvVars) {
        if (shortcut == null) return

        val exeFile = resolveShortcutExeFile(container, shortcut)
        val gameDir = exeFile?.parentFile ?: return
        applyDotNetCoreCompat(gameDir, envVars)
        applyCncDdrawGdiConfigEnv(shortcut, exeFile, envVars)

        if (shortcut.getExtra("autoProxyDlls", "1") == "0") return

        val allowGpuProxy = shortcut.getExtra(EXTRA_ALLOW_GPU_PROXY_DLL, "0") == "1"
        val proxyDlls = detectLocalProxyDlls(gameDir, allowGpuProxy)
        if (proxyDlls.isEmpty()) return

        val current = envVars.get("WINEDLLOVERRIDES")
        val merged = mergeDllOverrides(current, proxyDlls, allowGpuProxy)
        if (merged != current) {
            envVars.put("WINEDLLOVERRIDES", merged)
            runCatching {
                Log.i(TAG, "Auto-enabled local proxy DLLs for ${exeFile.name} (allowGpuProxy=$allowGpuProxy): ${proxyDlls.joinToString(",")}")
            }
        }
    }

    /**
     * Applies one of Prism's 3 ready-to-play scene templates to a Shortcut and saves it.
     */
    @JvmStatic
    fun applyScenePresetToShortcut(shortcut: Shortcut, profile: SceneProfile) {
        shortcut.putExtra("prismSceneProfile", profile.id)
        shortcut.putExtra("autoProxyDlls", "1")
        when (profile) {
            SceneProfile.GALGAME -> {
                shortcut.putExtra("simTouchScreen", "1")
                shortcut.putExtra("enableRelativeMouse", "0")
                shortcut.putExtra("frameGen", "0")
                shortcut.putExtra("screenSize", "1280x720")
                shortcut.putExtra("fullscreenStretched", "0")
                shortcut.putExtra("builtinDecoder", "ffmpeg")
                shortcut.putExtra("softwareDecoding", "1")
                shortcut.putExtra("startupSelection", Container.STARTUP_SELECTION_NORMAL.toString())
            }
            SceneProfile.STRATEGY_RETRO -> {
                shortcut.putExtra("simTouchScreen", "1")
                shortcut.putExtra("enableRelativeMouse", "0")
                shortcut.putExtra("frameGen", "0")
                shortcut.putExtra("screenSize", "1024x768")
                shortcut.putExtra("fullscreenStretched", "0")
                setDdrawWrapper(shortcut, "cnc-ddraw")
                shortcut.putExtra("wincomponents", "direct3d=1,directsound=0,directmusic=1,directshow=0,directplay=0,xaudio=0,vcrun2010=1")
                shortcut.putExtra("builtinDecoder", "ffmpeg")
                shortcut.putExtra("softwareDecoding", "1")
                shortcut.putExtra("startupSelection", Container.STARTUP_SELECTION_NORMAL.toString())
            }
            SceneProfile.ACTION_3D -> {
                shortcut.putExtra("simTouchScreen", "0")
                shortcut.putExtra("frameGen", "1")
                shortcut.putExtra("frameGenEngine", "wfg")
                shortcut.putExtra("frameGenMultiplier", "2")
                shortcut.putExtra("fullscreenStretched", "1")
            }
        }
        shortcut.saveData()
    }

    /**
     * Auto-configures a newly created shortcut using folder & PE engine detection to prevent
     * common first-launch black screens (Godot Vulkan/DX12, Unity multi-threaded D3D11, NW.js /
     * RPG Maker sandbox, DX12 missing VKD3D, classic DirectDraw, Visual Novels, and pure OpenGL).
     * Never overwrites an existing bound preset or explicit user launch arguments.
     */
    @JvmStatic
    fun applyAutoDetectionToNewShortcut(shortcut: Shortcut, exeFile: File): GameDetectionResult {
        val result = detectGameProfile(exeFile)
        if (shortcut.getExtra("prismPresetId").isNotBlank() ||
            shortcut.getExtra("prismSceneProfile").isNotBlank()
        ) {
            return result
        }

        val probe = PrismPeInspector.probeGame(exeFile, exeFile.parentFile, null)
        val existingArgs = shortcut.getExtra("execArgs").trim()
        when (probe.engine) {
            PrismPeInspector.DetectedEngine.GODOT -> {
                // Do NOT force --rendering-driver opengl3 on first import: Godot 4 games that rely on
                // Forward+/Vulkan shaders can fail to launch under OpenGL3. Leave native renderer intact
                // and let users switch Vulkan <-> OpenGL3 via Compat Rescue or Godot engine presets.
                shortcut.putExtra("prismSceneProfile", "engine_godot")
                shortcut.putExtra("autoProxyDlls", "1")
                shortcut.saveData()
            }
            PrismPeInspector.DetectedEngine.CHROMIUM_NWJS -> {
                shortcut.putExtra("prismSceneProfile", "engine_nwjs")
                shortcut.putExtra("autoProxyDlls", "1")
                shortcut.putExtra("simTouchScreen", "1")
                shortcut.putExtra("enableRelativeMouse", "0")
                shortcut.putExtra("builtinDecoder", "ffmpeg")
                shortcut.putExtra("softwareDecoding", "1")
                shortcut.putExtra("startupSelection", Container.STARTUP_SELECTION_NORMAL.toString())
                if (existingArgs.isEmpty()) {
                    shortcut.putExtra("execArgs", "--in-process-gpu --disable-gpu-sandbox --no-sandbox")
                }
                shortcut.saveData()
            }
            PrismPeInspector.DetectedEngine.UNITY -> {
                // -force-gfx-direct keeps D3D11/DXVK unchanged and only disables Unity's cross-thread
                // GfxDeviceWorker queue, preventing ARM64/Wine deadlocks & launch black screens
                // (used by 49/49 Unity presets including Silksong) without breaking bootability.
                shortcut.putExtra("prismSceneProfile", "engine_unity")
                shortcut.putExtra("autoProxyDlls", "1")
                if (existingArgs.isEmpty()) {
                    shortcut.putExtra("execArgs", "-force-gfx-direct")
                }
                shortcut.saveData()
            }
            PrismPeInspector.DetectedEngine.MODERN_DX12 -> {
                shortcut.putExtra("prismSceneProfile", "engine_dx12")
                shortcut.putExtra("autoProxyDlls", "1")
                shortcut.putExtra("dxwrapper", "dxvk+vkd3d")
                val rawDxConfig = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig)
                val cfg = KeyValueSet(Container.DEFAULT_DXWRAPPERCONFIG)
                if (!rawDxConfig.isNullOrBlank()) {
                    for (entry in KeyValueSet(rawDxConfig)) {
                        if (entry[0].isNotEmpty()) cfg.put(entry[0], entry[1])
                    }
                }
                if (cfg.get("vkd3dVersion").isBlank() || cfg.get("vkd3dVersion").equals("None", ignoreCase = true)) {
                    cfg.put("vkd3dVersion", "3.2")
                }
                shortcut.putExtra("dxwrapperConfig", cfg.toString())
                shortcut.saveData()
            }
            PrismPeInspector.DetectedEngine.GALGAME_VN -> {
                applyScenePresetToShortcut(shortcut, SceneProfile.GALGAME)
                applyJapaneseLocaleIfInherited(shortcut, result)
                applyLegacyTvp2DdrawCompatIfNeeded(shortcut, exeFile)
            }
            PrismPeInspector.DetectedEngine.CLASSIC_DDRAW -> {
                applyScenePresetToShortcut(shortcut, SceneProfile.STRATEGY_RETRO)
                applyJapaneseLocaleIfInherited(shortcut, result)
            }
            PrismPeInspector.DetectedEngine.LEGACY_OPENGL -> {
                shortcut.putExtra("prismSceneProfile", "engine_opengl")
                shortcut.putExtra("autoProxyDlls", "1")
                shortcut.saveData()
            }
            else -> {
                if (result.profile == SceneProfile.GALGAME || result.profile == SceneProfile.STRATEGY_RETRO) {
                    applyScenePresetToShortcut(shortcut, result.profile)
                    applyJapaneseLocaleIfInherited(shortcut, result)
                    if (result.profile == SceneProfile.GALGAME) {
                        applyLegacyTvp2DdrawCompatIfNeeded(shortcut, exeFile)
                    }
                }
            }
        }
        return result
    }

    /**
     * Repairs shortcuts created before locale auto-detection learned to ignore the container
     * default snapshot written by [Shortcut.preserveGameSettings]. Only auto-configured shortcuts
     * whose effective locale is still inherited from the container are touched; explicit user
     * locale choices and Chinese-patched releases are preserved.
     */
    @JvmStatic
    fun applyLaunchLocaleAutoDetection(shortcut: Shortcut?): Boolean {
        if (shortcut == null) return false
        if (shortcut.getExtra("prismSceneProfile").isBlank()) return false
        val exeFile = resolveShortcutExeFile(shortcut.container, shortcut) ?: return false
        val result = detectGameProfile(exeFile)
        return applyJapaneseLocaleIfInherited(shortcut, result)
    }

    /**
     * Migrates auto-configured legacy TVP2/KiriKiri 2 shortcuts that predate CNC-DDraw auto-detection.
     * Existing explicit DDraw choices and non-TVP2 titles are left untouched.
     */
    @JvmStatic
    fun applyLaunchCncDdrawAutoDetection(shortcut: Shortcut?): Boolean {
        if (shortcut == null) return false
        if (shortcut.getExtra("prismSceneProfile") != SceneProfile.GALGAME.id) return false
        if (shortcut.getExtra("prismPresetId").isNotBlank()) return false
        if (shortcut.getExtra(EXTRA_DDRAW_COMPAT_EXPLICIT, "0") == "1") return false
        val exeFile = resolveShortcutExeFile(shortcut.container, shortcut) ?: return false
        if (!isLegacyTvp2Core(exeFile)) return false
        val current = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
            .get("ddrawrapper").trim()
        if (current.equals("cnc-ddraw", ignoreCase = true)) return false
        if (current.isNotEmpty() && !current.equals("none", ignoreCase = true) &&
            !current.equals("wined3d", ignoreCase = true)) return false
        setDdrawWrapper(shortcut, "cnc-ddraw")
        shortcut.putExtra(EXTRA_DDRAW_COMPAT_AUTO, "1")
        shortcut.saveData()
        runCatching {
            Log.i(TAG, "Auto-migrated legacy TVP2/KiriKiri 2 shortcut to CNC-DDraw: ${shortcut.name}")
        }
        return true
    }

    private fun applyLegacyTvp2DdrawCompatIfNeeded(shortcut: Shortcut, exeFile: File) {
        if (!isLegacyTvp2Core(exeFile)) return
        val current = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
            .get("ddrawrapper").trim()
        if (current.equals("cnc-ddraw", ignoreCase = true)) return
        setDdrawWrapper(shortcut, "cnc-ddraw")
        shortcut.putExtra(EXTRA_DDRAW_COMPAT_AUTO, "1")
        shortcut.saveData()
        runCatching {
            Log.i(TAG, "Detected legacy TVP2/KiriKiri 2; enabling CNC-DDraw for ${shortcut.name}")
        }
    }

    private fun setDdrawWrapper(shortcut: Shortcut, wrapper: String) {
        val rawDxConfig = shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig)
        val cfg = KeyValueSet(Container.DEFAULT_DXWRAPPERCONFIG)
        if (!rawDxConfig.isNullOrBlank()) {
            for (entry in KeyValueSet(rawDxConfig)) {
                if (entry[0].isNotEmpty()) cfg.put(entry[0], entry[1])
            }
        }
        cfg.put("ddrawrapper", wrapper)
        shortcut.putExtra("dxwrapperConfig", cfg.toString())
    }

    /**
     * One-time migration for the legacy default mailbox host-renderer present mode.
     * On Android Vulkan, VK_PRESENT_MODE_MAILBOX maps to swapInterval=0/async
     * BufferQueue on the SurfaceView output and can trigger severe SurfaceFlinger/HWC
     * presentation stalls; FIFO is the safe default. The marker prevents re-running
     * after a user deliberately opts back into mailbox. Driver/guest WSI present mode
     * (graphicsDriverConfig presentMode) is intentionally left untouched.
     */
    @JvmStatic
    fun applyLaunchPresentModeMigration(shortcut: Shortcut?): Boolean {
        if (shortcut == null) return false
        if (shortcut.getExtra(EXTRA_PRESENT_MODE_FIFO_MIGRATED, "0") == "1") return false
        var changed = false
        if ("mailbox".equals(shortcut.getRendererPresentMode(), ignoreCase = true)) {
            shortcut.setRendererPresentMode("fifo")
            changed = true
        }
        shortcut.putExtra(EXTRA_PRESENT_MODE_FIFO_MIGRATED, "1")
        if (changed) shortcut.saveData()
        return changed
    }

    /**
     * TVP2/KiriKiri 2 titles (e.g. old DirectDraw visual novels) need CNC-DDraw's GDI renderer on
     * Proton/Wine ARM64EC where the automatic Direct3D9/OpenGL presenters can leave a black window.
     * Respects any explicit CNC_DDRAW_CONFIG_FILE override supplied by the user.
     */
    @JvmStatic
    fun applyCncDdrawGdiConfigEnv(shortcut: Shortcut?, exeFile: File?, envVars: EnvVars?) {
        if (shortcut == null || exeFile == null || envVars == null) return
        if (!isLegacyTvp2Core(exeFile)) return
        val wrapper = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
            .get("ddrawrapper").trim()
        if (!wrapper.equals("cnc-ddraw", ignoreCase = true)) return
        val current = envVars.get("CNC_DDRAW_CONFIG_FILE").trim()
        if (current.isEmpty() || current.equals(RuntimeAssetExtractor.CNC_DDRAW_DEFAULT_CONFIG_FILE, ignoreCase = true)) {
            envVars.put("CNC_DDRAW_CONFIG_FILE", RuntimeAssetExtractor.CNC_DDRAW_GDI_CONFIG_FILE)
        }
    }

    /**
     * Detects the legacy TVP(KIRIKIRI) 2 core PE resource only by its engine signature, never by title.
     */
    @JvmStatic
    fun isLegacyTvp2Core(exeFile: File?): Boolean {
        if (exeFile == null || !exeFile.isFile || exeFile.length() < 32L ||
            exeFile.length() > 64L * 1024L * 1024L) return false
        return runCatching {
            val bytes = exeFile.readBytes()
            val needle = TVP2_CORE_MARKER.toByteArray(Charsets.UTF_16LE)
            outer@ for (i in 0..bytes.size - needle.size) {
                for (j in needle.indices) {
                    if (bytes[i + j] != needle[j]) continue@outer
                }
                return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    private fun isJapaneseLocale(locale: String?): Boolean {
        val normalized = locale?.trim()?.lowercase(Locale.ROOT)?.replace('-', '_').orEmpty()
        return normalized == "ja" || normalized.startsWith("ja_") || normalized.startsWith("ja.")
    }

    private fun isInheritedContainerLocale(shortcut: Shortcut): Boolean {
        if (shortcut.getExtra(EXTRA_LOCALE_EXPLICIT, "0") == "1") return false
        val rawLocale = shortcut.getExtra("lc_all", null)
        if (rawLocale == null) return true
        val current = rawLocale.trim()
        if (current.isEmpty()) return true
        val containerLocale = shortcut.container.getLC_ALL()?.trim().orEmpty()
        return current.equals(containerLocale, ignoreCase = true)
    }

    private fun applyJapaneseLocaleIfInherited(shortcut: Shortcut, result: GameDetectionResult): Boolean {
        if (!result.suggestJapaneseLocale) return false
        if (!isInheritedContainerLocale(shortcut)) return false
        val rawLocale = shortcut.getExtra("lc_all", null)?.trim().orEmpty()
        val containerLocale = shortcut.container.getLC_ALL()?.trim().orEmpty()
        val effectiveLocale = rawLocale.ifEmpty { containerLocale }
        if (isJapaneseLocale(effectiveLocale)) return false
        shortcut.putExtra("lc_all", JAPANESE_LOCALE)
        shortcut.putExtra(EXTRA_LOCALE_AUTO, "1")
        shortcut.saveData()
        runCatching {
            Log.i(TAG, "Auto-detected Japanese visual novel; applying $JAPANESE_LOCALE for ${shortcut.name}")
        }
        return true
    }
}

package com.winlator.cmod.core

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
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

    /**
     * Common hook / localization / audio / runtime proxy DLLs that Wine defaults to builtin
     * and would ignore unless overridden to native,builtin.
     * Graphics API DLLs (d3d8/9/10/11/dxgi/ddraw/opengl32/vulkan-1) are intentionally EXCLUDED
     * so DXVK / VKD3D / CNC-DDraw are never disrupted.
     */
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

    private val EXCLUDED_GRAPHICS_DLLS: Set<String> = setOf(
        "d3d8", "d3d9", "d3d10", "d3d10core", "d3d11", "dxgi", "ddraw", "opengl32", "vulkan-1"
    )

    @JvmStatic
    fun detectLocalProxyDlls(gameDir: File?): List<String> {
        if (gameDir == null || !gameDir.isDirectory) return emptyList()
        val files = gameDir.listFiles() ?: return emptyList()
        val found = LinkedHashSet<String>()
        for (f in files) {
            if (!f.isFile) continue
            val lower = f.name.lowercase(Locale.ROOT)
            if (!lower.endsWith(".dll")) continue
            val stem = lower.removeSuffix(".dll")
            if (stem in EXCLUDED_GRAPHICS_DLLS) continue
            if (stem in SAFE_PROXY_DLLS) found.add(stem)
        }
        return found.sorted()
    }

    @JvmStatic
    fun mergeDllOverrides(existing: String?, dllStems: List<String>): String {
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
            .filter { it.isNotEmpty() && it !in alreadyConfigured && it !in EXCLUDED_GRAPHICS_DLLS }
            .distinct()

        if (toAdd.isEmpty()) return base
        val addition = "${toAdd.joinToString(",")}=n,b"
        return if (base.isEmpty()) addition else "$base;$addition"
    }

    @JvmStatic
    fun detectGameProfile(exeFile: File?): GameDetectionResult {
        if (exeFile == null) return GameDetectionResult(null, null, emptyList(), false)
        val dir = if (exeFile.isDirectory) exeFile else exeFile.parentFile
        val exeLower = exeFile.name.lowercase(Locale.ROOT)
        val entries = dir?.listFiles()?.toList().orEmpty()
        val namesLower = entries.map { it.name.lowercase(Locale.ROOT) }
        val nameSet = namesLower.toSet()

        val proxyDlls = detectLocalProxyDlls(dir)
        val hasKana = entries.any { containsJapaneseKana(it.name) } || containsJapaneseKana(exeFile.name)
        val hasCnPatchCue = namesLower.any {
            it.contains("chs") || it.contains("_cn") || it.contains("汉化") || it.contains("中文")
        } || proxyDlls.any { it in setOf("version", "winmm", "dinput8", "usp10", "msimg32") }
        val suggestJp = hasKana && !hasCnPatchCue

        // 1. Visual Novel / Galgame & RPG Maker detection
        val vnEngine: String? = when {
            namesLower.any { it.endsWith(".xp3") } || exeLower.contains("krkr") || "krkr.eXe".lowercase(Locale.ROOT) in nameSet ->
                "Kirikiri"
            exeLower == "bgi.exe" || "data01.arc" in nameSet || "sysgrp.arc" in nameSet || namesLower.any { it.endsWith(".arc") && it.startsWith("data0") } ->
                "BGI / Ethornell"
            exeLower.contains("siglusengine") || ("game.pck" in nameSet && "scene.pck" in nameSet) || "gameexe.dat" in nameSet ->
                "SiglusEngine"
            namesLower.any { it.endsWith(".pfs") } ->
                "Artemis"
            namesLower.any { it.endsWith(".ypf") } ->
                "YU-RIS"
            "gamedata" in nameSet && namesLower.any { it.endsWith(".pack") } ->
                "QLIE"
            namesLower.any { it.endsWith(".int") } && (exeLower.contains("cs2") || "scene.int" in nameSet) ->
                "CatSystem2"
            "seen.txt" in nameSet || "gameexe.ini" in nameSet || namesLower.any { it.endsWith(".g00") } ->
                "RealLive"
            "nscript.dat" in nameSet || "arc.nsa" in nameSet || "arc.sar" in nameSet ->
                "NScripter"
            namesLower.any { it.endsWith(".lsb") } || "live.dll" in nameSet ->
                "LiveMaker"
            "renpy" in nameSet ->
                "Ren'Py"
            "rpg_rt.exe" in nameSet || namesLower.any { it.startsWith("game.rgss") } ||
                File(dir, "www/js/rpg_core.js").isFile || File(dir, "js/rmmz_core.js").isFile ->
                "RPG Maker"
            namesLower.any { it.endsWith(".pna") || it.endsWith(".rio") } ->
                "AdvHD / Visual Novel"
            else -> null
        }
        if (vnEngine != null) {
            return GameDetectionResult(SceneProfile.GALGAME, vnEngine, proxyDlls, suggestJp)
        }

        // 2. Classic Strategy / SLG / 2D Retro detection
        val strategyEngine: String? = when {
            exeLower.startsWith("san10") || exeLower.startsWith("san11") || exeLower.startsWith("san9") || exeLower.startsWith("san12") ->
                "KOEI Strategy"
            exeLower.startsWith("heroes3") || exeLower.contains("h3hota") || exeLower.contains("hd_launcher") ->
                "Heroes / Classic SLG"
            exeLower.startsWith("taiko") || "ddraw.ini" in nameSet || "cnc-ddraw.ini" in nameSet ->
                "Classic 2D / DDraw"
            namesLower.any { it.endsWith(".mid") || it.endsWith(".wma") } && "binkw32.dll" in nameSet ->
                "Classic PC Strategy"
            else -> null
        }
        if (strategyEngine != null) {
            return GameDetectionResult(SceneProfile.STRATEGY_RETRO, strategyEngine, proxyDlls, suggestJp)
        }

        // 3. Modern 3D engines
        val is3d = File(dir, "Engine/Binaries").isDirectory || "unityplayer.dll" in nameSet
        if (is3d) {
            return GameDetectionResult(SceneProfile.ACTION_3D, if ("unityplayer.dll" in nameSet) "Unity" else "Unreal", proxyDlls, false)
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
        val raw = shortcut.path?.trim()?.trim('"')?.trim('\'') ?: return null
        if (raw.isEmpty()) return null

        // Direct Unix path (from FileManager createShortcutDirectly / runFileDirectly)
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
        }
        return null
    }

    /**
     * Called right before launching GuestProgramLauncherComponent in XServerDisplayActivity.
     * Injects local proxy DLL overrides (native,builtin) for Chinese patches & classic middleware.
     */
    @JvmStatic
    fun applyLaunchCompat(context: Context?, container: Container?, shortcut: Shortcut?, envVars: EnvVars) {
        if (shortcut == null) return
        if (shortcut.getExtra("autoProxyDlls", "1") == "0") return

        val exeFile = resolveShortcutExeFile(container, shortcut)
        val gameDir = exeFile?.parentFile ?: return
        val proxyDlls = detectLocalProxyDlls(gameDir)
        if (proxyDlls.isEmpty()) return

        val current = envVars.get("WINEDLLOVERRIDES")
        val merged = mergeDllOverrides(current, proxyDlls)
        if (merged != current) {
            envVars.put("WINEDLLOVERRIDES", merged)
            Log.i(TAG, "Auto-enabled local proxy DLLs for ${exeFile.name}: ${proxyDlls.joinToString(",")}")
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
                shortcut.putExtra("builtinDecoder", "gstreamer")
                shortcut.putExtra("softwareDecoding", "1")
                shortcut.putExtra("startupSelection", Container.STARTUP_SELECTION_NORMAL.toString())
            }
            SceneProfile.STRATEGY_RETRO -> {
                shortcut.putExtra("simTouchScreen", "1")
                shortcut.putExtra("enableRelativeMouse", "0")
                shortcut.putExtra("frameGen", "0")
                shortcut.putExtra("screenSize", "1280x720")
                shortcut.putExtra("fullscreenStretched", "0")
                val cfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
                cfg.put("ddrawrapper", "cnc-ddraw")
                shortcut.putExtra("dxwrapperConfig", cfg.toString())
                shortcut.putExtra("wincomponents", "direct3d=1,directsound=0,directmusic=1,directshow=1,directplay=0,xaudio=0,vcrun2010=1")
                shortcut.putExtra("builtinDecoder", "gstreamer")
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
     * Auto-configures a newly created shortcut when a known Visual Novel or Classic Strategy
     * engine is detected in the executable's directory.
     */
    @JvmStatic
    fun applyAutoDetectionToNewShortcut(shortcut: Shortcut, exeFile: File): GameDetectionResult {
        val result = detectGameProfile(exeFile)
        if (result.profile == SceneProfile.GALGAME || result.profile == SceneProfile.STRATEGY_RETRO) {
            applyScenePresetToShortcut(shortcut, result.profile)
            if (result.suggestJapaneseLocale && shortcut.getExtra("lc_all").isEmpty()) {
                shortcut.putExtra("lc_all", "ja_JP.UTF-8")
                shortcut.saveData()
            }
        }
        return result
    }
}

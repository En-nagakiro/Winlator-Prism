package com.winlator.cmod.steam

import android.content.Context
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.EnvVars
import com.winlator.cmod.core.TarCompressorUtils
import com.winlator.cmod.core.WineRegistryEditor
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Adapts Ludashi's resident Steam launcher to Ludashi's existing Wine launch path. */
object SteamLaunch {
    private const val ROOT = "C:\\Program Files (x86)\\Steam"
    data class ModeProgress(val stage: String = "prepare", val done: Long = 0, val total: Long = 0, val busy: Boolean = true, val error: String = "")
    private val modeProgress = mutableStateMapOf<Int, ModeProgress>()
    private val modeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    private fun specArgument(appId: Int): String = "\"$ROOT\\ludashi-game-$appId.txt\""

    internal fun gameArguments(appId: Int?, stored: String): String =
        if (appId == null) stored else stored.removePrefix(specArgument(appId)).trimStart()

    @JvmStatic fun gameArguments(shortcut: Shortcut): String =
        gameArguments(shortcut.getExtra("steamAppId").toIntOrNull(), shortcut.getExtra("execArgs"))

    @JvmStatic fun launcherArguments(shortcut: Shortcut): String {
        val appId = shortcut.getExtra("steamAppId").toIntOrNull()
        return if (appId != null && shortcut.getExtra("steamLaunchMode", "RealSteam") == "RealSteam")
            specArgument(appId) else gameArguments(shortcut)
    }

    fun modeStatus(id: Int): ModeProgress? = modeProgress[id]
    fun switchMode(context: Context, shortcut: Shortcut, mode: String, onFailure: (String) -> Unit = {}) {
        val id = shortcut.getExtra("steamAppId").toInt()
        if (modeStatus(id)?.busy == true) return
        modeProgress[id] = ModeProgress()
        modeScope.launch {
            val changed = runCatching {
                prepareConfigured(context.applicationContext, shortcut, mode) { stage, done, total ->
                    main.post { if (modeProgress[id]?.busy == true) modeProgress[id] = ModeProgress(stage, done, total) }
                }
            }
            main.post {
                val failure = changed.exceptionOrNull()?.message
                modeProgress[id] = ModeProgress(busy = false, error = failure.orEmpty())
                SteamGames.changed()
                if (failure != null) onFailure(failure)
            }
        }
    }
    @JvmOverloads fun createShortcut(context: Context, container: Container, id: Int, info: JSONObject, exe: String,
                       progress: ((String, Long, Long) -> Unit)? = null): File {
        check(com.winlator.cmod.core.ContainerSessionGate.edit(container.id)) { "Exit the container before preparing Steam" }
        try { return stageShortcut(context, container, id, info, exe, progress) }
        finally { com.winlator.cmod.core.ContainerSessionGate.edited(container.id) }
    }
    private fun stageShortcut(context: Context, container: Container, id: Int, info: JSONObject, exe: String,
                              progress: ((String, Long, Long) -> Unit)?): File {
        check(SteamSettings.enabled(context)) { "Steam is disabled" }
        require(id > 0)
        val installName = SteamCatalog.installName(info)
        val game = SteamStorage.directory(context, info)
        require(File(game, exe).canonicalFile.toPath().startsWith(game.toPath()))
        require(File(game, exe).isFile)
        val mode = SteamSettings.mode(context, id)
        check(!SteamSession.gameActive) { "Exit the running Steam game before changing launch mode" }
        SteamGoldberg.restore(game)
        val launchLanguage = SteamInstallOptions.effectiveLaunchLanguage(context, id, info)
        if (mode != "RealSteam") {
            if (mode == "Goldberg") SteamGoldberg.prepare(context, game, id, progress, language = launchLanguage)
            val link = File(container.rootDir, ".wine/drive_c/LudashiGames/$id")
            link.parentFile?.mkdirs()
            if (!Files.exists(link.toPath())) Files.createSymbolicLink(link.toPath(), game.toPath())
            check(link.toPath().toRealPath() == game.toPath().toRealPath()) { "Game path differs from the configured installation" }
            return writeShortcut(container, id, "C:\\LudashiGames\\$id\\${exe.replace('/', '\\')}", mode, File(game, exe))
        }
        val prefix = File(container.rootDir, ".wine")
        val steam = File(prefix, "drive_c/Program Files (x86)/Steam")
        require(!Files.isSymbolicLink(steam.toPath())) { "Use a container without an existing Steam installation" }
        val stamp = File(steam, ".ludashi-steam")
        require(!File(steam, "steam.exe").exists() || stamp.exists()) { "Use a container without an existing Steam installation" }
        steam.mkdirs()
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (!stamp.isFile || stamp.readText() != version) {
            progress?.invoke("client", 0L, 0L)
            check(TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                "ludashisteam/bionic/valve-steam-x86_64.tzst", steam)) { "Steam client extraction failed" }
            for (name in listOf("steam.exe", "steamservice.exe", "steamservice.dll", "service_current_versions.vdf", "service_minimum_versions.vdf")) {
                val dest = if (name == "steam.exe") File(steam, name) else File(steam, "bin/$name")
                dest.parentFile?.mkdirs()
                context.assets.open("ludashisteam/bionic/$name").use { input -> dest.outputStream().use { input.copyTo(it) } }
            }
            val service = File(prefix, "drive_c/Program Files (x86)/Common Files/Steam/steamservice.exe")
            service.parentFile?.mkdirs(); File(steam, "bin/steamservice.exe").copyTo(service, true)
            for ((folder, deps) in listOf("system32" to listOf("tier0_s64.dll", "vstdlib_s64.dll"), "syswow64" to listOf("tier0_s.dll", "vstdlib_s.dll"))) {
                for (dep in deps) File(steam, dep).takeIf { it.isFile }?.copyTo(File(prefix, "drive_c/windows/$folder/$dep").apply { parentFile?.mkdirs() }, true)
            }
            stamp.writeText(version)
        }
        val link = File(steam, "steamapps/common/$installName")
        link.parentFile?.mkdirs()
        if (!Files.exists(link.toPath())) Files.createSymbolicLink(link.toPath(), game.toPath())
        check(link.toPath().toRealPath() == game.toPath().toRealPath()) { "A different installation already occupies $installName" }
        fun vdf(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")
        File(steam, "steamapps/appmanifest_$id.acf").writeText("\"AppState\"\n{\n\"appid\" \"$id\"\n\"Universe\" \"1\"\n\"name\" \"${vdf(info.optJSONObject("common")?.optString("name") ?: installName)}\"\n\"StateFlags\" \"4\"\n\"installdir\" \"${vdf(installName)}\"\n\"UserConfig\"\n{\n\"language\" \"${vdf(launchLanguage)}\"\n}\n}\n")
        val spec = File(steam, "ludashi-game-$id.txt")
        spec.writeText("$ROOT\\steamapps\\common\\$installName\\${exe.replace('/', '\\')}\n$id\n")
        WineRegistryEditor(File(prefix, "user.reg")).use { registry ->
            registry.setCreateKeyIfNotExist(true)
            registry.setStringValue("Software\\Valve\\Steam", "SteamPath", ROOT)
            registry.setStringValue("Software\\Valve\\Steam", "SteamExe", "$ROOT\\steam.exe")
        }
        return writeShortcut(container, id, "$ROOT\\steam.exe", mode, File(game, exe))
    }
    private fun writeShortcut(container: Container, id: Int, target: String, mode: String, gameExeFile: File? = null): File {
        container.desktopDir.mkdirs()
        val file = container.desktopDir.listFiles()?.firstOrNull {
            it.extension == "desktop" && Shortcut(container, it).getExtra("steamAppId") == id.toString()
        } ?: File(container.desktopDir, "Steam-$id.desktop")
        val previous = if (file.isFile) Shortcut(container, file) else null
        val args = previous?.let(::gameArguments)?.takeUnless { it.isBlank() }
        val exec = "Exec=wine ${SteamCatalog.desktopExecPath(target)}"
        if (file.isFile) file.writeText(file.readLines().joinToString("\n") { if (it.startsWith("Exec=")) exec else it } + "\n")
        else file.writeText("[Desktop Entry]\nName=Steam $id\n$exec\nType=Application\n\n[Extra Data]\n")
        val created = Shortcut(container, file).apply {
            putExtra("steamAppId", id.toString()); putExtra("steamLaunchMode", mode); putExtra("execArgs", args); saveData()
        }
        if (previous == null) {
            runCatching {
                val exeFile = gameExeFile?.takeIf { it.isFile }
                    ?: com.winlator.cmod.core.PrismGameCompatEngine.resolveShortcutExeFile(container, created)
                if (exeFile != null && exeFile.isFile) {
                    com.winlator.cmod.core.PrismGameCompatEngine.applyAutoDetectionToNewShortcut(created, exeFile)
                }
            }
        }
        return file
    }
    /** Rebuild the launch target when the Play selector changes the saved mode. */
    @JvmOverloads fun prepareConfigured(context: Context, shortcut: Shortcut, mode: String,
                          progress: ((String, Long, Long) -> Unit)? = null): Shortcut {
        val id = shortcut.getExtra("steamAppId").toInt()
        val exe = shortcut.getExtra("steamExecutable")
        check(exe.isNotBlank() && shortcut.getExtra("steamConfigured") == "1") { "Configure the game executable first" }
        val previousMode = SteamSettings.mode(context, id)
        val shortcutMode = shortcut.getExtra("steamLaunchMode", "RealSteam")
        if (shortcutMode == mode) {
            SteamSettings.setMode(context, id, mode)
            return shortcut
        }
        SteamSettings.setMode(context, id, mode)
        return try {
            val file = createShortcut(context, shortcut.container, id, SteamGames.info(context, id), exe, progress)
            Shortcut(shortcut.container, file).apply {
                putExtra("steamExecutable", exe); putExtra("steamConfigured", "1"); saveData()
                SteamGames.changed()
            }
        } catch (error: Exception) {
            SteamSettings.setMode(context, id, previousMode)
            runCatching {
                val game = SteamGames.directory(context, id)
                SteamGoldberg.restore(game)
                if (shortcutMode == "Goldberg") SteamGoldberg.prepare(context, game, id, language = SteamInstallOptions.effectiveLaunchLanguage(context, id))
            }.onFailure { error.addSuppressed(it) }
            throw error
        }
    }
    data class PlayPreparation(
        val shortcut: Shortcut,
        val decision: PrismSteamOffline.LaunchDecision,
        val notice: String? = decision.statusMessage,
    )

    /**
     * Resolves online vs offline launch for an already-configured Steam game.
     * When offline or Steam servers are unreachable, falls back cleanly to cached
     * Steam Offline Mode or local Goldberg offline launch without clobbering the
     * user's saved launch-mode preference.
     */
    fun prepareForPlay(context: Context, shortcut: Shortcut): PlayPreparation {
        val id = shortcut.getExtra("steamAppId").toInt()
        val configuredMode = SteamSettings.mode(context, id)
        val decision = PrismSteamOffline.decideLaunch(context, shortcut, configuredMode)
        return when (decision.strategy) {
            PrismSteamOffline.Strategy.REAL_STEAM_ONLINE,
            PrismSteamOffline.Strategy.REAL_STEAM_OFFLINE_CACHED -> {
                val prepared = prepareConfigured(context, shortcut, "RealSteam")
                PlayPreparation(prepared, decision)
            }
            PrismSteamOffline.Strategy.GOLDBERG_OFFLINE -> {
                val prepared = if (configuredMode == "Goldberg") {
                    prepareConfigured(context, shortcut, "Goldberg")
                } else {
                    stageTransientOfflineShortcut(context, shortcut)
                }
                PlayPreparation(prepared, decision)
            }
            PrismSteamOffline.Strategy.RAW_DIRECT -> {
                val prepared = prepareConfigured(context, shortcut, "Raw")
                PlayPreparation(prepared, decision)
            }
            PrismSteamOffline.Strategy.NEEDS_FIRST_TIME_ONLINE -> {
                throw IllegalStateException(
                    decision.statusMessage ?: PrismSteamOffline.safeString(
                        context,
                        com.winlator.cmod.R.string.prism_steam_offline_first_time_activation_needed,
                        "无法离线启动：该游戏需要首次联网完成 Steam 授权/DRM 票据激活，或在联网状态下下载 Goldberg 离线组件。",
                    )
                )
            }
        }
    }

    internal fun stageTransientOfflineShortcut(context: Context, shortcut: Shortcut): Shortcut {
        val id = shortcut.getExtra("steamAppId").toInt()
        val exe = shortcut.getExtra("steamExecutable")
        check(exe.isNotBlank() && shortcut.getExtra("steamConfigured") == "1") { "Configure the game executable first" }
        check(SteamSettings.enabled(context)) { "Steam is disabled" }
        check(!SteamSession.gameActive) { "Exit the running Steam game before changing launch mode" }
        val container = shortcut.container
        check(com.winlator.cmod.core.ContainerSessionGate.edit(container.id)) { "Exit the container before preparing Steam" }
        try {
            val info = SteamGames.info(context, id)
            val game = SteamStorage.directory(context, info)
            require(File(game, exe).canonicalFile.toPath().startsWith(game.toPath()))
            require(File(game, exe).isFile)
            SteamGoldberg.restore(game)
            SteamGoldberg.prepare(context, game, id, language = SteamInstallOptions.effectiveLaunchLanguage(context, id, info))
            val link = File(container.rootDir, ".wine/drive_c/LudashiGames/$id")
            link.parentFile?.mkdirs()
            if (!Files.exists(link.toPath())) Files.createSymbolicLink(link.toPath(), game.toPath())
            check(link.toPath().toRealPath() == game.toPath().toRealPath()) { "Game path differs from the configured installation" }

            val target = "C:\\LudashiGames\\$id\\${exe.replace('/', '\\')}"
            val exec = "Exec=wine ${SteamCatalog.desktopExecPath(target)}"
            val cacheDir = File(context.cacheDir, "prism-steam-offline").apply { mkdirs() }
            val offlineFile = File(cacheDir, "Steam-${container.id}-$id.desktop")
            if (shortcut.file.isFile) {
                val lines = shortcut.file.readLines()
                val replaced = if (lines.any { it.startsWith("Exec=") }) {
                    lines.map { if (it.startsWith("Exec=")) exec else it }
                } else {
                    lines + exec
                }
                offlineFile.writeText(replaced.joinToString("\n") + "\n")
            } else {
                offlineFile.writeText("[Desktop Entry]\nName=Steam $id\n$exec\nType=Application\n\n[Extra Data]\n")
            }
            val userArgs = gameArguments(shortcut).takeUnless { it.isBlank() }
            return Shortcut(container, offlineFile).apply {
                putExtra("steamAppId", id.toString())
                putExtra("steamLaunchMode", "Goldberg")
                putExtra("steamExecutable", exe)
                putExtra("steamConfigured", "1")
                putExtra("execArgs", userArgs)
                putExtra("prismOfflineFallback", "1")
                saveData()
            }
        } finally {
            com.winlator.cmod.core.ContainerSessionGate.edited(container.id)
        }
    }

    @JvmStatic fun canLaunch(context: Context, shortcut: Shortcut?): Boolean {
        val id = shortcut?.getExtra("steamAppId")?.toIntOrNull() ?: return true
        if (shortcut.getExtra("steamConfigured") != "1" || SteamNativeCloud.busy || !SteamSettings.enabled(context)) return false
        val shortcutMode = shortcut.getExtra("steamLaunchMode", "RealSteam")
        val savedMode = SteamSettings.mode(context, id)
        if (shortcutMode != savedMode) {
            return shortcut.getExtra("prismOfflineFallback") == "1" &&
                shortcutMode == "Goldberg" &&
                PrismSteamOffline.canUseTransientOfflineFallback(context, shortcut, id)
        }
        if (shortcutMode != "RealSteam") return true
        return SteamCredentials.load(context) != null ||
            PrismSteamOffline.canLaunchInstalledOffline(context, shortcut, id)
    }

    private fun showNoticeOnUi(context: Context, message: String) {
        if (message.isBlank()) return
        val activity = context as? android.app.Activity ?: return
        activity.runOnUiThread {
            runCatching { android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    @JvmStatic fun apply(context: Context, shortcut: Shortcut?, env: EnvVars) {
        val owner = context as? com.winlator.cmod.XServerDisplayActivity
        val id = shortcut?.getExtra("steamAppId")?.toIntOrNull() ?: run {
            if (owner != null && SteamSession.pauseForCustomGame(context)) owner.markSteamSessionPaused()
            return
        }
        check(shortcut.getExtra("steamConfigured") == "1") { "Configure the Steam launch method and executable before playing" }
        val launchMode = shortcut.getExtra("steamLaunchMode", "RealSteam")
        val offlineLaunch = PrismSteamOffline.shouldUseOfflineLaunch(context, launchMode)
        SteamSession.beginGame(context, offlinePreferred = offlineLaunch)
        owner?.markSteamSessionPaused()
        SteamAchievements.begin(context, shortcut)
        val game = SteamGames.directory(context, id)
        val infoFile = File(context.filesDir, "steam-library/$id.json")
        val info = PrismSteamOffline.readInstalledInfo(context, id)
            ?: runCatching { JSONObject(infoFile.readText()) }.getOrNull()
        val language = SteamInstallOptions.effectiveLaunchLanguage(context, id, info)
        // Also covers pinned/home shortcuts and a different container sharing this install.
        SteamGoldberg.restore(game)
        if (launchMode == "Goldberg") SteamGoldberg.prepare(context, game, id, language = language)
        if (launchMode != "RealSteam") {
            return
        }

        val saved = SteamCredentials.load(context)
        val resolvedInfo = info ?: JSONObject(infoFile.readText())
        val cachedUser = PrismSteamOffline.readCachedUserMetadata(context, id)
        gameArguments(shortcut).takeUnless { it.isBlank() }?.let { env.put("LUDASHI_STEAM_USER_ARGS", it) }

        if (!offlineLaunch) {
            val onlineCreds = saved ?: error("Sign in to Steam before launching this game")
            env.put("LUDASHI_STEAM_TOKEN", onlineCreds.getString("token"))
            env.put("LUDASHI_STEAM_USERNAME", onlineCreds.getString("account"))
            env.put("LUDASHI_STEAM_STEAMID", onlineCreds.getLong("id"))
            env.put("LUDASHI_STEAM_APPID", id)
            if (SteamAchievements.enabled(context)) SteamSocial.beginGuest(context, env, id)
            val cloudEnabled = SteamCloud.supportsCloud(resolvedInfo) != false
            SteamCloud.begin(context, shortcut, cloudEnabled)
            env.put("LUDASHI_STEAM_AGENT_CLOUD", if (cloudEnabled) "1" else "0")
        } else {
            env.put("LUDASHI_STEAM_OFFLINE", "1")
            env.put("LUDASHI_STEAM_NET_DOWN", "1")
            env.put("LUDASHI_STEAM_SKIP_APPINFO", "1")
            env.put("LUDASHI_STEAM_AGENT_CLOUD", "0")
            env.put("LUDASHI_STEAM_APPID", id)

            if (saved != null) {
                env.put("LUDASHI_STEAM_TOKEN", saved.getString("token"))
                env.put("LUDASHI_STEAM_USERNAME", saved.getString("account"))
                env.put("LUDASHI_STEAM_STEAMID", saved.getLong("id"))
            } else {
                if (cachedUser.accountName.isNotBlank()) env.put("LUDASHI_STEAM_USERNAME", cachedUser.accountName)
                if (cachedUser.steamId64 > 0L) env.put("LUDASHI_STEAM_STEAMID", cachedUser.steamId64)
            }

            val hasPrefixTicket = saved != null && PrismSteamOffline.hasPrefixOfflineTicket(shortcut.container, cachedUser.steamId64)
            if (hasPrefixTicket) {
                env.put("LUDASHI_STEAM_OFFLINE_LOGON_WAIT_MS", "5000")
                env.put("LUDASHI_STEAM_NETDOWN_LOGON_WAIT_MS", "3000")
            } else if (!SteamGoldberg.hasSteamApiDll(game) || SteamGoldberg.isInstalled(context)) {
                SteamGoldberg.prepare(context, game, id, language = language)
                env.put("LUDASHI_STEAM_DIRECT_EXE", "1")
                env.put("LUDASHI_STEAM_OFFLINE_LOGON_WAIT_MS", "1500")
                env.put("LUDASHI_STEAM_NETDOWN_LOGON_WAIT_MS", "1500")
                showNoticeOnUi(
                    context,
                    PrismSteamOffline.safeString(
                        context,
                        com.winlator.cmod.R.string.prism_steam_offline_goldberg_fallback,
                        "当前无网络且容器未缓存 Steam 离线票据，已自动通过本地 Goldberg 离线模式启动。",
                    )
                )
            } else {
                env.put("LUDASHI_STEAM_OFFLINE_LOGON_WAIT_MS", "3000")
                env.put("LUDASHI_STEAM_NETDOWN_LOGON_WAIT_MS", "3000")
                showNoticeOnUi(
                    context,
                    PrismSteamOffline.safeString(
                        context,
                        com.winlator.cmod.R.string.prism_steam_offline_first_time_activation_needed,
                        "无法离线启动：该游戏需要首次联网完成 Steam 授权/DRM 票据激活，或在联网状态下下载 Goldberg 离线组件。",
                    )
                )
            }
            SteamCloud.begin(context, shortcut, false)
        }

        val branch = resolvedInfo.optString("ludashiInstallBranch", "public")
        env.put("LUDASHI_STEAM_LANGUAGE", language)
        env.put("LUDASHI_STEAM_APP_NAME", resolvedInfo.optJSONObject("common")?.optString("name").orEmpty())
        env.put("LUDASHI_STEAM_BUILD_ID", resolvedInfo.optJSONObject("depots")?.optJSONObject("branches")?.optJSONObject(branch)?.optString("buildid", "0") ?: "0")
        val manifests = resolvedInfo.optString("ludashiInstalledDepots").ifEmpty {
            runCatching { SteamCatalog.manifestList(SteamCatalog.depots(resolvedInfo, branch, language)) }.getOrDefault("")
        }
        env.put("LUDASHI_STEAM_DEPOTS", manifests)
        env.put("SteamAppId", id)
        env.put("SteamGameId", id)
        env.put("PROTON_DISABLE_LSTEAMCLIENT", "1")
        val overrides = env.get("WINEDLLOVERRIDES")
        env.put("WINEDLLOVERRIDES", overrides + if (overrides.isEmpty()) "lsteamclient=" else ";lsteamclient=")
    }
}

package com.winlator.cmod.steam

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.ui.uiStr
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Offline launch eligibility, prefix ticket readiness, cached user metadata, and
 * fallback decision logic for locally installed Steam games (Ludashi #796 fix).
 */
object PrismSteamOffline {
    private const val PREFS_NAME = "steam-settings"
    private const val KEY_CACHED_ACCOUNT = "cached-steam-account"
    private const val KEY_CACHED_STEAM_ID = "cached-steam-id"
    private const val DEFAULT_GOLDBERG_STEAM_ID = 76561197960287930L

    /** Optional test hook to deterministically simulate offline/online network state in JUnit. */
    @Volatile
    internal var networkOverrideForTest: Boolean? = null

    enum class Strategy {
        REAL_STEAM_ONLINE,
        REAL_STEAM_OFFLINE_CACHED,
        GOLDBERG_OFFLINE,
        RAW_DIRECT,
        NEEDS_FIRST_TIME_ONLINE,
    }

    data class CachedUserMetadata(
        val personaName: String,
        val accountName: String,
        val steamId64: Long,
        val language: String,
        val hasCredentials: Boolean,
        val credentials: JSONObject?,
    )

    data class LaunchDecision(
        val strategy: Strategy,
        val offlineFallbackApplied: Boolean = false,
        val statusMessage: String? = null,
        val drmWarning: String? = null,
    )

    @JvmStatic
    fun isNetworkAvailable(context: Context): Boolean {
        networkOverrideForTest?.let { return it }
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching true
            val active = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
            // Check NET_CAPABILITY_INTERNET (not VALIDATED) to avoid false negatives on CN ROMs
            // where Google captive-portal probes are blocked despite active internet access.
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    @JvmStatic
    fun isOfflineOrSessionUnavailable(context: Context): Boolean {
        if (!isNetworkAvailable(context)) return true
        return !SteamSession.signedIn && SteamSession.offlineUnreachable
    }

    @JvmStatic
    fun shouldUseOfflineLaunch(context: Context, configuredMode: String): Boolean {
        if (configuredMode != "RealSteam") return true
        return isOfflineOrSessionUnavailable(context)
    }

    fun cacheAccountMetadata(context: Context, account: String, steamId64: Long) {
        if (account.isBlank() && steamId64 <= 0L) return
        context.getSharedPreferences(PREFS_NAME, 0).edit().apply {
            if (account.isNotBlank()) putString(KEY_CACHED_ACCOUNT, account)
            if (steamId64 > 0L) putLong(KEY_CACHED_STEAM_ID, steamId64)
        }.apply()
    }

    fun hasAnyInstalledGame(context: Context): Boolean {
        val dir = File(context.filesDir, "steam-library")
        return dir.listFiles().orEmpty().any {
            it.isFile && it.extension == "json" && it.nameWithoutExtension.toIntOrNull() != null
        }
    }

    fun readInstalledInfo(context: Context, appId: Int): JSONObject? {
        if (appId <= 0) return null
        val record = File(context.filesDir, "steam-library/$appId.json")
        if (!record.isFile) return null
        return runCatching { JSONObject(record.readText()) }.getOrNull()
    }

    fun localGameDir(context: Context, appId: Int): File? {
        val info = readInstalledInfo(context, appId) ?: return null
        val dir = runCatching { SteamStorage.directory(context, info) }.getOrNull() ?: return null
        return dir.takeIf { it.isDirectory }
    }

    fun hasLocalInstall(context: Context, appId: Int): Boolean = localGameDir(context, appId) != null

    fun canFallbackToGoldbergLocally(context: Context, appId: Int): Boolean {
        val dir = localGameDir(context, appId) ?: return false
        return !SteamGoldberg.hasSteamApiDll(dir) || SteamGoldberg.isInstalled(context)
    }

    /**
     * Checks whether the container's Wine Steam prefix already holds the Valve-signed offline
     * artifacts required by bundled steam.exe's LogOnOffline(true) path:
     *   - userdata/<steam3Id>/config/licensecache
     *   - userdata/<steam3Id>/config/localconfig.vdf containing ParentalSettings
     *   - config/config.vdf without NoSavePersonalInfo
     */
    fun hasPrefixOfflineTicket(container: Container, steamId64: Long): Boolean {
        if (steamId64 <= 0L) return false
        val account32 = steamId64 and 0xffffffffL
        if (account32 <= 0L) return false
        val steamRoot = File(container.rootDir, ".wine/drive_c/Program Files (x86)/Steam")
        val licenseCache = File(steamRoot, "userdata/$account32/config/licensecache")
        if (!licenseCache.isFile || licenseCache.length() <= 0L) return false
        val localConfig = File(steamRoot, "userdata/$account32/config/localconfig.vdf")
        val hasParental = localConfig.isFile && runCatching {
            localConfig.readText().contains("ParentalSettings", ignoreCase = true)
        }.getOrDefault(false)
        if (!hasParental) return false
        val configVdf = File(steamRoot, "config/config.vdf")
        if (!configVdf.isFile) return false
        val disallowsCache = runCatching {
            configVdf.readText().contains("NoSavePersonalInfo", ignoreCase = true)
        }.getOrDefault(true)
        return !disallowsCache
    }

    fun readCachedUserMetadata(context: Context, appId: Int): CachedUserMetadata {
        val creds = runCatching { SteamCredentials.load(context) }.getOrNull()
        val prefs = context.getSharedPreferences(PREFS_NAME, 0)
        val profile = runCatching { SteamUserData.profile(context) }.getOrDefault(JSONObject())
        val info = readInstalledInfo(context, appId)

        val accountName = creds?.optString("account").orEmpty()
            .ifBlank { prefs.getString(KEY_CACHED_ACCOUNT, "").orEmpty() }
        val personaName = profile.optString("playerName")
            .ifBlank { accountName }
            .ifBlank { "PrismPlayer" }
        val steamId64 = creds?.optLong("id")?.takeIf { it > 0L }
            ?: prefs.getLong(KEY_CACHED_STEAM_ID, 0L).takeIf { it > 0L }
            ?: DEFAULT_GOLDBERG_STEAM_ID
        val defaultLang = if (Locale.getDefault().language.equals("zh", ignoreCase = true)) "schinese" else "english"
        val language = info?.optString("ludashiInstallLanguage").orEmpty().ifBlank { defaultLang }

        return CachedUserMetadata(
            personaName = personaName,
            accountName = accountName.ifBlank { personaName },
            steamId64 = steamId64,
            language = language,
            hasCredentials = creds != null,
            credentials = creds,
        )
    }

    /**
     * Detects explicit third-party online DRM or mandatory online activation markers in
     * Steam PICS metadata. Returns a human-readable DRM label or null if none is declared.
     */
    fun detectOnlineDrmRequirement(info: JSONObject?): String? {
        if (info == null) return null
        val common = info.optJSONObject("common")
        val extended = info.optJSONObject("extended")
        val candidates = listOfNotNull(
            common?.optString("drm_notice"),
            extended?.optString("drm_notice"),
            extended?.optString("drm"),
            common?.optString("thirdpartyaccount"),
            extended?.optString("thirdpartyaccount"),
        ).filter { it.isNotBlank() }

        val combined = candidates.joinToString(" | ").lowercase(Locale.ROOT)
        if (combined.isNotBlank()) {
            return when {
                "denuvo" in combined -> "Denuvo"
                "ubisoft" in combined || "uplay" in combined -> "Ubisoft Connect"
                "ea app" in combined || "origin" in combined -> "EA App"
                "rockstar" in combined -> "Rockstar Launcher"
                "battle.net" in combined -> "Battle.net"
                "easy anti-cheat" in combined || "eac" in combined -> "Easy Anti-Cheat"
                "battleye" in combined -> "BattlEye"
                "always online" in combined || "requires internet" in combined -> "Always Online"
                else -> candidates.first().take(48)
            }
        }
        val thirdPartyKey = extended?.optString("thirdpartycdkey").orEmpty()
        if (thirdPartyKey == "1" || thirdPartyKey.equals("true", ignoreCase = true)) {
            return "Third-Party Activation"
        }
        return null
    }

    fun canLaunchInstalledOffline(context: Context, shortcut: Shortcut, appId: Int): Boolean {
        if (!hasLocalInstall(context, appId)) return false
        if (!isOfflineOrSessionUnavailable(context)) return false
        val cached = readCachedUserMetadata(context, appId)
        val hasPrefixTicket = cached.hasCredentials && hasPrefixOfflineTicket(shortcut.container, cached.steamId64)
        return hasPrefixTicket || canFallbackToGoldbergLocally(context, appId)
    }

    fun canUseTransientOfflineFallback(context: Context, shortcut: Shortcut, appId: Int): Boolean {
        if (!hasLocalInstall(context, appId)) return false
        if (!isOfflineOrSessionUnavailable(context)) return false
        return canFallbackToGoldbergLocally(context, appId)
    }

    fun decideLaunch(
        context: Context,
        shortcut: Shortcut,
        configuredMode: String = SteamSettings.mode(context, shortcut.getExtra("steamAppId").toInt()),
    ): LaunchDecision {
        val appId = shortcut.getExtra("steamAppId").toInt()
        val info = readInstalledInfo(context, appId)
        val gameDir = localGameDir(context, appId)
        val title = info?.optJSONObject("common")?.optString("name").orEmpty().ifBlank { "Steam $appId" }
        val drmLabel = detectOnlineDrmRequirement(info)
        val drmWarning = drmLabel?.let {
            safeString(
                context,
                R.string.prism_steam_offline_drm_warning,
                "提示：《$title》包含第三方或在线 DRM（$it），若离线启动失败，请先联网通过 Steam 客户端完成首次激活。",
                title,
                it,
            )
        }
        val offline = isOfflineOrSessionUnavailable(context)

        if (configuredMode == "Raw") {
            return LaunchDecision(Strategy.RAW_DIRECT, drmWarning = if (offline) drmWarning else null)
        }

        val hasSteamApiDll = gameDir != null && SteamGoldberg.hasSteamApiDll(gameDir)
        val goldbergReady = !hasSteamApiDll || SteamGoldberg.isInstalled(context)

        if (configuredMode == "Goldberg") {
            if (goldbergReady || !offline) {
                return LaunchDecision(
                    strategy = Strategy.GOLDBERG_OFFLINE,
                    offlineFallbackApplied = false,
                    statusMessage = drmWarning,
                    drmWarning = drmWarning,
                )
            }
            return LaunchDecision(
                strategy = Strategy.NEEDS_FIRST_TIME_ONLINE,
                statusMessage = safeString(
                    context,
                    R.string.prism_steam_offline_goldberg_missing,
                    "离线组件（Goldberg）尚未下载，请先联网下载离线组件或使用 Steam 客户端完成首次联网激活。",
                ),
                drmWarning = drmWarning,
            )
        }

        // RealSteam mode
        val cached = readCachedUserMetadata(context, appId)
        if (!offline) {
            if (cached.hasCredentials) {
                return LaunchDecision(Strategy.REAL_STEAM_ONLINE)
            }
            return LaunchDecision(
                strategy = Strategy.NEEDS_FIRST_TIME_ONLINE,
                statusMessage = safeString(
                    context,
                    R.string.steam_ui_enable_signin,
                    "游玩前请先开启 Steam 集成并登录",
                ),
            )
        }

        // RealSteam while offline / Steam servers unreachable
        if (gameDir == null) {
            return LaunchDecision(
                strategy = Strategy.NEEDS_FIRST_TIME_ONLINE,
                statusMessage = safeString(
                    context,
                    R.string.prism_steam_offline_first_time_activation_needed,
                    "无法离线启动：该游戏需要首次联网完成 Steam 授权/DRM 票据激活，或在联网状态下下载 Goldberg 离线组件。",
                ),
            )
        }

        val hasPrefixTicket = cached.hasCredentials && hasPrefixOfflineTicket(shortcut.container, cached.steamId64)
        if (hasPrefixTicket) {
            val baseNotice = safeString(
                context,
                R.string.prism_steam_offline_cached_launch,
                "当前无网络，已使用容器内缓存的 Steam 离线凭据启动（已跳过云存档同步）。",
            )
            return LaunchDecision(
                strategy = Strategy.REAL_STEAM_OFFLINE_CACHED,
                offlineFallbackApplied = true,
                statusMessage = drmWarning?.let { "$baseNotice\n$it" } ?: baseNotice,
                drmWarning = drmWarning,
            )
        }

        if (goldbergReady) {
            val baseNotice = safeString(
                context,
                R.string.prism_steam_offline_goldberg_fallback,
                "当前无网络且容器未缓存 Steam 离线票据，已自动通过本地 Goldberg 离线模式启动。",
            )
            return LaunchDecision(
                strategy = Strategy.GOLDBERG_OFFLINE,
                offlineFallbackApplied = true,
                statusMessage = drmWarning?.let { "$baseNotice\n$it" } ?: baseNotice,
                drmWarning = drmWarning,
            )
        }

        val activationMsg = safeString(
            context,
            R.string.prism_steam_offline_first_time_activation_needed,
            "无法离线启动：该游戏需要首次联网完成 Steam 授权/DRM 票据激活，或在联网状态下下载 Goldberg 离线组件。",
        )
        return LaunchDecision(
            strategy = Strategy.NEEDS_FIRST_TIME_ONLINE,
            statusMessage = drmWarning?.let { "$activationMsg\n$it" } ?: activationMsg,
            drmWarning = drmWarning,
        )
    }

    internal fun safeString(
        context: Context,
        @StringRes resId: Int,
        fallback: String,
        vararg args: Any,
    ): String {
        try {
            return uiStr(resId, *args)
        } catch (_: Throwable) {
        }
        try {
            return if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
        } catch (_: Throwable) {
        }
        return fallback
    }
}

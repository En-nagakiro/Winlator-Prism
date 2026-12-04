package com.winlator.cmod.steam

import android.content.res.Configuration
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.EnvVars
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    sdk = [28],
    shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class],
)
class PrismSteamOfflineSnapshotTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @After
    fun tearDown() {
        PrismSteamOffline.networkOverrideForTest = null
        SteamSession.offlineUnreachable = false
        val context = RuntimeEnvironment.getApplication()
        SteamSession.endGame(context)
        SteamSettings.setEnabled(context, true)
    }

    private fun sha1Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun installFakeGoldberg(filesDir: File) {
        File(filesDir, "steam-components/goldberg/regular/x64/steam_api64.dll").apply {
            parentFile!!.mkdirs()
            writeText("goldberg-x64")
        }
        File(filesDir, "steam-components/goldberg/regular/x86/steam_api.dll").apply {
            parentFile!!.mkdirs()
            writeText("goldberg-x86")
        }
    }

    private fun createConfiguredRealSteamShortcut(
        container: Container,
        appId: Int,
        exe: String,
    ): Shortcut {
        container.desktopDir.mkdirs()
        val file = File(container.desktopDir, "Steam-$appId.desktop").apply {
            writeText(
                "[Desktop Entry]\n" +
                    "Name=Steam $appId\n" +
                    "Exec=wine C:\\\\Program\\ Files\\ (x86)\\\\Steam\\\\steam.exe\n" +
                    "Type=Application\n\n" +
                    "[Extra Data]\n"
            )
        }
        return Shortcut(container, file).apply {
            putExtra("steamAppId", appId.toString())
            putExtra("steamLaunchMode", "RealSteam")
            putExtra("steamExecutable", exe)
            putExtra("steamConfigured", "1")
            putExtra("envVars", "USER_CUSTOM=42")
            saveData()
        }
    }

    @Test
    fun offlineLaunchAllowedForLocallyInstalledRealSteamGameWithGoldbergFallback() {
        val context = RuntimeEnvironment.getApplication()
        val appId = 500101
        SteamCredentials.clear(context)
        SteamSettings.setEnabled(context, true)
        SteamSettings.setMode(context, appId, "RealSteam")
        PrismSteamOffline.cacheAccountMetadata(context, "OfflineHero", 76561198012345678L)

        val gameDir = File(context.filesDir, "steam-library/common/Offline Fallback Game").apply { mkdirs() }
        File(gameDir, "game.exe").writeText("game binary")
        File(gameDir, "steam_api64.dll").writeText("original-valve-api")
        val info = JSONObject(
            """{"common":{"name":"Offline Fallback Game"},"config":{"installdir":"Offline Fallback Game"},"ludashiInstallLanguage":"schinese"}"""
        )
        File(context.filesDir, "steam-library/$appId.json").apply {
            parentFile!!.mkdirs()
            writeText(info.toString())
        }
        installFakeGoldberg(context.filesDir)

        val container = Container(appId).apply { rootDir = temporary.newFolder("container-$appId") }
        val shortcut = createConfiguredRealSteamShortcut(container, appId, "game.exe")

        // While online with no saved Steam credentials, RealSteam still requires sign-in.
        PrismSteamOffline.networkOverrideForTest = true
        assertFalse(SteamLaunch.canLaunch(context, shortcut))

        // When device goes offline, local install + local Goldberg fallback permits clean offline launch.
        PrismSteamOffline.networkOverrideForTest = false
        assertTrue(SteamLaunch.canLaunch(context, shortcut))

        val prepared = SteamLaunch.prepareForPlay(context, shortcut)
        assertEquals(PrismSteamOffline.Strategy.GOLDBERG_OFFLINE, prepared.decision.strategy)
        assertTrue(prepared.decision.offlineFallbackApplied)
        assertTrue(prepared.notice.orEmpty().isNotBlank())

        // Transient offline shortcut preserves user's RealSteam preference and custom env vars.
        assertEquals("RealSteam", SteamSettings.mode(context, appId))
        assertEquals("Goldberg", prepared.shortcut.getExtra("steamLaunchMode"))
        assertEquals("1", prepared.shortcut.getExtra("prismOfflineFallback"))
        assertEquals("USER_CUSTOM=42", prepared.shortcut.getExtra("envVars"))
        assertTrue(prepared.shortcut.path.endsWith("game.exe"))
        assertTrue(SteamLaunch.canLaunch(context, prepared.shortcut))

        // Goldberg DLL + cached user metadata config were populated safely with backup preserved.
        assertEquals("goldberg-x64", File(gameDir, "steam_api64.dll").readText())
        assertEquals("original-valve-api", File(gameDir, "steam_api64.dll.ludashi-original").readText())
        assertEquals(appId.toString(), File(gameDir, "steam_appid.txt").readText())
        val userIni = File(gameDir, "steam_settings/configs.user.ini").readText()
        assertTrue(userIni.contains("account_name=OfflineHero"))
        assertTrue(userIni.contains("account_steamid=76561198012345678"))
        assertTrue(userIni.contains("language=schinese"))
        assertTrue(File(gameDir, "steam_settings/offline.txt").isFile)
    }

    @Test
    fun offlineApplySetsBundledSteamOfflineEnvVarsWithoutCrashingOnMissingSession() {
        val context = RuntimeEnvironment.getApplication()
        val appId = 500102
        SteamCredentials.clear(context)
        SteamSettings.setEnabled(context, true)
        SteamSettings.setMode(context, appId, "RealSteam")
        PrismSteamOffline.cacheAccountMetadata(context, "CachedUser", 76561198087654321L)

        val gameDir = File(context.filesDir, "steam-library/common/Pinned Offline Game").apply { mkdirs() }
        File(gameDir, "game.exe").writeText("game binary")
        File(gameDir, "steam_api64.dll").writeText("valve-api")
        File(context.filesDir, "steam-library/$appId.json").apply {
            parentFile!!.mkdirs()
            writeText("""{"common":{"name":"Pinned Offline Game"},"config":{"installdir":"Pinned Offline Game"}}""")
        }
        installFakeGoldberg(context.filesDir)

        val container = Container(appId).apply { rootDir = temporary.newFolder("container-$appId") }
        val shortcut = createConfiguredRealSteamShortcut(container, appId, "game.exe")

        // Simulate reachable network but unreachable Steam CM session.
        PrismSteamOffline.networkOverrideForTest = true
        SteamSession.offlineUnreachable = true

        val env = EnvVars()
        SteamLaunch.apply(context, shortcut, env)
        try {
            assertTrue(SteamSession.gameActive)
            assertEquals("1", env.get("LUDASHI_STEAM_OFFLINE"))
            assertEquals("1", env.get("LUDASHI_STEAM_NET_DOWN"))
            assertEquals("1", env.get("LUDASHI_STEAM_SKIP_APPINFO"))
            assertEquals("0", env.get("LUDASHI_STEAM_AGENT_CLOUD"))
            assertEquals("1", env.get("LUDASHI_STEAM_DIRECT_EXE"))
            assertEquals(appId.toString(), env.get("LUDASHI_STEAM_APPID"))
            assertEquals("CachedUser", env.get("LUDASHI_STEAM_USERNAME"))
            assertEquals("76561198087654321", env.get("LUDASHI_STEAM_STEAMID"))
            assertEquals("goldberg-x64", File(gameDir, "steam_api64.dll").readText())
        } finally {
            SteamSession.endGame(context)
        }
    }

    @Test
    fun offlineLaunchBlockedWithClearLocalizedNoticeWhenOnlineActivationAndGoldbergMissing() {
        val context = RuntimeEnvironment.getApplication()
        val appId = 500103
        SteamCredentials.clear(context)
        SteamSettings.setEnabled(context, true)
        SteamSettings.setMode(context, appId, "RealSteam")

        // Ensure no local Goldberg binaries exist.
        File(context.filesDir, "steam-components/goldberg").deleteRecursively()

        val gameDir = File(context.filesDir, "steam-library/common/Drm Online Game").apply { mkdirs() }
        File(gameDir, "game.exe").writeText("game binary")
        File(gameDir, "steam_api64.dll").writeText("valve-api")
        val info = JSONObject(
            """{"common":{"name":"Drm Online Game","drm_notice":"Denuvo Anti-tamper"},"config":{"installdir":"Drm Online Game"}}"""
        )
        File(context.filesDir, "steam-library/$appId.json").apply {
            parentFile!!.mkdirs()
            writeText(info.toString())
        }

        val container = Container(appId).apply { rootDir = temporary.newFolder("container-$appId") }
        val shortcut = createConfiguredRealSteamShortcut(container, appId, "game.exe")

        PrismSteamOffline.networkOverrideForTest = false
        val decision = PrismSteamOffline.decideLaunch(context, shortcut)
        assertEquals(PrismSteamOffline.Strategy.NEEDS_FIRST_TIME_ONLINE, decision.strategy)
        assertTrue(decision.statusMessage.orEmpty().contains("Denuvo"))
        assertThrows(IllegalStateException::class.java) {
            SteamLaunch.prepareForPlay(context, shortcut)
        }

        // Verify zh-rCN Chinese activation message resource resolves cleanly.
        val zhConfig = Configuration(context.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        val zhContext = context.createConfigurationContext(zhConfig)
        val zhMessage = zhContext.getString(R.string.prism_steam_offline_first_time_activation_needed)
        assertTrue(zhMessage.contains("离线"))
        assertTrue(zhMessage.contains("激活"))
    }

    @Test
    fun preSyncSnapshotPreservesOverwrittenLocalSaveFilesAndRestoresCleanly() {
        val filesDir = temporary.newFolder("app-files")
        val saveDir = temporary.newFolder("local-saves")
        val stageDir = temporary.newFolder("cloud-stage")
        val appId = 500201

        val save1 = File(saveDir, "slot1.sav").apply { writeText("offline-progress-chapter-9") }
        val save2 = File(saveDir, "nested/profile.dat").apply {
            parentFile!!.mkdirs()
            writeText("offline-profile-gold-9999")
        }
        val origTime1 = 1_700_000_000_000L
        save1.setLastModified(origTime1)

        val cloud1 = File(stageDir, "0.download").apply { writeText("stale-cloud-chapter-1") }
        val cloud2 = File(stageDir, "1.download").apply { writeText("stale-cloud-profile-0") }

        val entry1 = SteamNativeCloud.Entry(
            name = "remote/slot1.sav",
            local = save1,
            remoteSha = sha1Hex(cloud1.readBytes()),
            localSha = sha1Hex(save1.readBytes()),
            size = cloud1.length(),
            time = 1_700_000_010L,
        )
        val entry2 = SteamNativeCloud.Entry(
            name = "remote/nested/profile.dat",
            local = save2,
            remoteSha = sha1Hex(cloud2.readBytes()),
            localSha = sha1Hex(save2.readBytes()),
            size = cloud2.length(),
            time = 1_700_000_010L,
        )

        val snapshot = SteamNativeCloud.applyStagedDownloads(
            filesDir = filesDir,
            appId = appId,
            downloads = listOf(entry1, entry2),
            staged = linkedMapOf(entry1 to cloud1, entry2 to cloud2),
            nowMs = 1_700_000_020_000L,
        )

        // Cloud pull overwrote local files.
        assertEquals("stale-cloud-chapter-1", save1.readText())
        assertEquals("stale-cloud-profile-0", save2.readText())

        // Pre-sync snapshot was recorded under <filesDir>/prism_cloud_snapshots/<appId>/<timestamp>/
        assertNotNull(snapshot)
        assertEquals(2, snapshot!!.fileCount)
        assertTrue(snapshot.directory.toPath().startsWith(PrismSteamSaveSnapshot.appSnapshotRoot(filesDir, appId).toPath()))

        val listed = PrismSteamSaveSnapshot.listSnapshots(filesDir, appId)
        assertEquals(1, listed.size)
        assertEquals(snapshot.id, listed.single().id)

        // Restoring the snapshot brings back the exact pre-sync offline progress.
        val restored = PrismSteamSaveSnapshot.restoreSnapshot(filesDir, appId, snapshot.id)
        assertEquals(2, restored.restoredFiles)
        assertEquals("offline-progress-chapter-9", save1.readText())
        assertEquals("offline-profile-gold-9999", save2.readText())
        assertEquals(origTime1, save1.lastModified())
    }

    @Test
    fun rollingSnapshotsKeepMostRecentFiveAndAutoPruneOlderOnes() {
        val filesDir = temporary.newFolder("rolling-files")
        val saveDir = temporary.newFolder("rolling-saves")
        val appId = 500202
        val saveFile = File(saveDir, "campaign.sav")

        val createdIds = mutableListOf<String>()
        for (version in 1..7) {
            saveFile.writeText("save-version-$version")
            val snap = PrismSteamSaveSnapshot.createSnapshotFromFiles(
                filesDir = filesDir,
                appId = appId,
                files = listOf(saveFile),
                reason = "pull-$version",
                nowMs = 1_700_000_000_000L + version * 1000L,
            )
            assertNotNull(snap)
            createdIds.add(snap!!.id)
        }

        val snapshots = PrismSteamSaveSnapshot.listSnapshots(filesDir, appId)
        assertEquals(PrismSteamSaveSnapshot.MAX_SNAPSHOTS_PER_GAME, snapshots.size)
        assertEquals(5, PrismSteamSaveSnapshot.appSnapshotRoot(filesDir, appId).listFiles()?.size)

        // Most recent 5 (versions 7 down to 3) kept; versions 1 and 2 pruned.
        val keptIds = snapshots.map { it.id }
        assertEquals(createdIds.takeLast(5).reversed(), keptIds)
        assertFalse(File(PrismSteamSaveSnapshot.appSnapshotRoot(filesDir, appId), createdIds[0]).exists())
        assertFalse(File(PrismSteamSaveSnapshot.appSnapshotRoot(filesDir, appId), createdIds[1]).exists())

        // Overwrite local file and verify restoring oldest retained snapshot (v3) and newest (v7).
        saveFile.writeText("corrupted-by-cloud")
        PrismSteamSaveSnapshot.restoreSnapshot(filesDir, appId, snapshots.last().id)
        assertEquals("save-version-3", saveFile.readText())

        PrismSteamSaveSnapshot.restoreLatestSnapshot(filesDir, appId)
        assertEquals("save-version-7", saveFile.readText())
    }

    @Test
    fun steamCloudBeginCapturesContainerLocalSavesBeforeClientLaunchSync() {
        val context = RuntimeEnvironment.getApplication()
        val appId = 500203
        SteamCredentials.clear(context)
        PrismSteamSaveSnapshot.appSnapshotRoot(context.filesDir, appId).deleteRecursively()
        val steamId64 = 76561198000012345L
        val account32 = steamId64 and 0xffffffffL
        PrismSteamOffline.cacheAccountMetadata(context, "CloudTester", steamId64)

        val container = Container(appId).apply { rootDir = temporary.newFolder("cloud-container") }
        val shortcut = createConfiguredRealSteamShortcut(container, appId, "game.exe")
        val saveFile = File(
            container.rootDir,
            ".wine/drive_c/Program Files (x86)/Steam/userdata/$account32/$appId/remote/autosave.sav",
        ).apply {
            parentFile!!.mkdirs()
            writeText("precious-offline-autosave")
        }

        // SteamCloud.begin with enabled=true captures local container saves before Wine Steam sync runs.
        SteamCloud.begin(context, shortcut, enabled = true)

        // Simulate bad cloud overwrite.
        saveFile.writeText("wiped-by-cloud")

        val restored = PrismSteamSaveSnapshot.restoreLatestSnapshot(context.filesDir, appId)
        assertNotNull(restored)
        assertEquals(1, restored!!.restoredFiles)
        assertEquals("precious-offline-autosave", saveFile.readText())
    }

    @Test
    fun discoverLocalSaveTargetsCatchesExtensionlessStarDotStarAndSiblingFiles() {
        val context = RuntimeEnvironment.getApplication()
        val appId = 500204
        val steamId64 = 76561198000012346L
        val container = Container(appId).apply { rootDir = temporary.newFolder("ufs-siblings-container") }

        val docsDir = File(container.rootDir, ".wine/drive_c/users/xuser/Documents/LoopGame").apply { mkdirs() }
        val extensionless = File(docsDir, "save_slot0").apply { writeText("loop-hero-save") }
        val portalDir = File(container.rootDir, ".wine/drive_c/users/xuser/Documents/PortalSaves").apply { mkdirs() }
        val primarySav = File(portalDir, "save01.sav").apply { writeText("portal-state") }
        val siblingTga = File(portalDir, "save01.tga").apply { writeText("portal-thumb") }
        val orphanTga = File(portalDir, "orphan.tga").apply { writeText("unpaired-thumb") }
        val ignoredTxt = File(portalDir, "readme.txt").apply { writeText("ignore-me") }

        val info = JSONObject(
            """{
                "ufs": {
                    "savefiles": {
                        "0": {"root":"WinMyDocuments","path":"LoopGame","pattern":"*.*","recursive":"1"},
                        "1": {"root":"WinMyDocuments","path":"PortalSaves","pattern":"*.sav","siblings":{"0":"tga"},"recursive":"0"}
                    }
                }
            }"""
        )
        File(context.filesDir, "steam-library/$appId.json").apply {
            parentFile!!.mkdirs()
            writeText(info.toString())
        }

        val discovered = PrismSteamSaveSnapshot.discoverLocalSaveTargets(context, appId, container, steamId64)
        val files = discovered.map { it.file.canonicalFile }.toSet()
        assertTrue(extensionless.canonicalFile in files)
        assertTrue(primarySav.canonicalFile in files)
        assertTrue(siblingTga.canonicalFile in files)
        assertFalse(orphanTga.canonicalFile in files)
        assertFalse(ignoredTxt.canonicalFile in files)
    }
}

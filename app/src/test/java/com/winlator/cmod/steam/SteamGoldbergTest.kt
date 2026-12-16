package com.winlator.cmod.steam

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SteamGoldbergTest {
    @Test fun gamesWithoutSteamApiCanPrepareOfflineWithoutDownloadingAnEmulator() {
        val context = RuntimeEnvironment.getApplication()
        val game = File(context.cacheDir, "offline-no-api").apply { mkdirs() }
        val exe = File(game, "game.exe").apply { writeText("original executable") }
        val stages = mutableListOf<String>()
        SteamGoldberg.prepare(context, game, 42, progress = { stage, _, _ -> stages.add(stage) })
        assertEquals(listOf("prepare"), stages)
        assertEquals("original executable", exe.readText())
        assertEquals(listOf("game.exe"), game.list()!!.toList())
    }
    @Test fun refreshedDllIndexFindsFilesAddedAfterAnEarlierScan() {
        val context = RuntimeEnvironment.getApplication()
        val game = File(context.cacheDir, "offline-new-api").apply { mkdirs() }
        assertTrue(SteamGoldberg.settingsDirectories(game).isEmpty())
        val bin = File(game, "bin").apply { mkdirs() }
        File(bin, "Steam_API.dll").writeText("original API")
        SteamGoldberg.invalidate(game)
        assertEquals(listOf(File(bin, "steam_settings")), SteamGoldberg.settingsDirectories(game))
    }

    @Test fun languageOverridePriorityAndGoldbergForceLanguageFile() {
        val context = RuntimeEnvironment.getApplication()
        val appId = 90909
        try {
            SteamSettings.setDefaultLanguage(context, "english")
            SteamInstallOptions.setLanguage(context, appId, "")

            val info = org.json.JSONObject("""{"ludashiInstallLanguage":"schinese"}""")
            assertEquals("schinese", SteamInstallOptions.effectiveLaunchLanguage(context, appId, info))

            SteamSettings.setDefaultLanguage(context, "japanese")
            assertEquals("japanese", SteamInstallOptions.effectiveLaunchLanguage(context, appId, info))
            assertFalse(SteamInstallOptions.hasGameLanguage(context, appId))

            SteamInstallOptions.setLanguage(context, appId, "french")
            assertTrue(SteamInstallOptions.hasGameLanguage(context, appId))
            assertEquals("french", SteamInstallOptions.effectiveLaunchLanguage(context, appId, info))

            SteamInstallOptions.setLanguage(context, appId, "")
            assertFalse(SteamInstallOptions.hasGameLanguage(context, appId))
            assertEquals("japanese", SteamInstallOptions.effectiveLaunchLanguage(context, appId, info))

            // Verify Goldberg writes both force_language.txt and configs.user.ini with the override.
            File(context.filesDir, "steam-components/goldberg/regular/x64/steam_api64.dll").apply {
                parentFile!!.mkdirs()
                writeText("fake-gb-x64")
            }
            File(context.filesDir, "steam-components/goldberg/regular/x86/steam_api.dll").apply {
                parentFile!!.mkdirs()
                writeText("fake-gb-x86")
            }
            val game = File(context.cacheDir, "goldberg-lang-test").apply {
                deleteRecursively()
                mkdirs()
            }
            File(game, "steam_api64.dll").writeText("orig-api")
            SteamGoldberg.prepare(context, game, appId, language = "japanese")
            val settingsDir = File(game, "steam_settings")
            assertEquals("japanese", File(settingsDir, "force_language.txt").readText())
            assertTrue(File(settingsDir, "configs.user.ini").readText().contains("language=japanese"))
        } finally {
            SteamSettings.setDefaultLanguage(context, "english")
            SteamInstallOptions.setLanguage(context, appId, "")
        }
    }
}

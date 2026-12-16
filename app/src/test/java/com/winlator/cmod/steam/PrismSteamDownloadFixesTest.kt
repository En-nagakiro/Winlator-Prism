package com.winlator.cmod.steam

import com.winlator.cmod.feature.stores.steam.ludashisteam.CaBundleExtractor
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class])
class PrismSteamDownloadFixesTest {

    @Test
    fun asyncDownloadFailureIsScopedToTargetAppAndVisibleInGameSheet() {
        try {
            SteamSession.clearDownloadFailure()
            SteamSession.recordDownloadFailure(1001, "Download failed: no usable CDN server")

            assertEquals(
                "Download failed: no usable CDN server",
                SteamSession.visibleErrorForApp(1001, stateStatus = "", stateAppId = 1001, isDownloading = false)
            )
            assertEquals(
                "Error for app 1001 must not leak onto app 2002 sheet",
                "",
                SteamSession.visibleErrorForApp(2002, stateStatus = "", stateAppId = 1001, isDownloading = false)
            )

            SteamSession.clearDownloadFailure()
            assertEquals(
                "Fallback status must still surface when download fails for the same app",
                "Download failed: disk full",
                SteamSession.visibleErrorForApp(1001, stateStatus = "Download failed: disk full", stateAppId = 1001, isDownloading = false)
            )
            assertEquals(
                "",
                SteamSession.visibleErrorForApp(1001, stateStatus = "Download failed: disk full", stateAppId = 1001, isDownloading = true)
            )
        } finally {
            SteamSession.clearDownloadFailure()
        }
    }

    @Test
    fun steamStorageDiscardsEmptyStalePendingRootAfterFolderSwitch() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("steam-settings", 0)
        val staleRoot = File(context.cacheDir, "stale-empty-root").apply { mkdirs() }
        val freshRoot = File(context.cacheDir, "fresh-root").apply { mkdirs() }

        // Simulate a previously recorded pending-root with no downloaded content yet.
        prefs.edit().putString("pending-root-9001", staleRoot.canonicalPath).commit()
        SteamStorage.setRoot(context, freshRoot)

        val resolved = SteamStorage.download(context, 9001, "MyGame")
        assertEquals(
            "Empty stale pending-root must yield to the newly configured download folder",
            File(freshRoot, "LudashiSteam/MyGame").canonicalFile,
            resolved
        )
    }

    @Test
    fun steamCatalogFallsBackToAvailableNonEnglishDepotForLocalizedTitles() {
        val cnAndJpOnly = JSONObject(
            """
            {
              "depots": {
                "101": {"config": {"oslist": "windows", "language": "schinese"}, "manifests": {"public": {"gid": "1001", "size": "500"}}},
                "102": {"config": {"oslist": "windows", "language": "japanese"}, "manifests": {"public": {"gid": "1002", "size": "600"}}},
                "branches": {"public": {}}
              }
            }
            """.trimIndent()
        )

        val cnResolved = SteamCatalog.resolveEffectiveLanguage(
            info = cnAndJpOnly,
            branch = "public",
            preferredLanguage = "english",
            explicitChoice = false,
            locale = Locale.SIMPLIFIED_CHINESE
        )
        assertEquals("schinese", cnResolved)
        assertEquals(listOf(101), SteamCatalog.depots(cnAndJpOnly, "public", cnResolved).map { it.id })

        val jpResolved = SteamCatalog.resolveEffectiveLanguage(
            info = cnAndJpOnly,
            branch = "public",
            preferredLanguage = "english",
            explicitChoice = false,
            locale = Locale.JAPANESE
        )
        assertEquals("japanese", jpResolved)
        assertEquals(listOf(102), SteamCatalog.depots(cnAndJpOnly, "public", jpResolved).map { it.id })

        val standardGame = JSONObject(
            """
            {
              "depots": {
                "201": {"config": {"oslist": "windows"}, "manifests": {"public": {"gid": "2001", "size": "900"}}},
                "202": {"config": {"oslist": "windows", "language": "schinese"}, "manifests": {"public": {"gid": "2002", "size": "100"}}},
                "branches": {"public": {}}
              }
            }
            """.trimIndent()
        )
        assertEquals(
            "english",
            SteamCatalog.resolveEffectiveLanguage(
                info = standardGame,
                branch = "public",
                preferredLanguage = "english",
                explicitChoice = false,
                locale = Locale.SIMPLIFIED_CHINESE
            )
        )
    }

    @Test
    fun caBundleExtractorMergesApexAndSystemDirsAndStripsOpenSslHeaders() {
        val context = RuntimeEnvironment.getApplication()
        val work = File(context.cacheDir, "ca-bundle-test").apply {
            deleteRecursively()
            mkdirs()
        }
        val apexDir = File(work, "apex").apply { mkdirs() }
        val sysDir = File(work, "sys").apply { mkdirs() }
        val outFile = File(work, "bundle.pem")

        val certA = "-----BEGIN CERTIFICATE-----\nMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA1111\n-----END CERTIFICATE-----"
        val certB = "-----BEGIN CERTIFICATE-----\nMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA2222\n-----END CERTIFICATE-----"

        File(apexDir, "aaaa1111.0").writeText("Certificate:\n    Subject: CN=Apex Root\n$certA\nSHA1 Fingerprint=AA:BB\n")
        // Duplicate certA in legacy dir plus unique certB.
        File(sysDir, "aaaa1111.0").writeText("Subject: CN=Legacy Dup\n$certA\n")
        File(sysDir, "bbbb2222.0").writeText("Subject: CN=Legacy Unique\n$certB\n")
        File(sysDir, "corrupt.0").writeText("not a pem certificate")

        val path = CaBundleExtractor.extractBundle(outFile, listOf(apexDir, sysDir), forceRefresh = true)
        assertEquals(outFile.absolutePath, path)
        val content = outFile.readText()
        assertFalse("OpenSSL text headers must be stripped", content.contains("Subject:"))
        assertFalse("OpenSSL fingerprint trailers must be stripped", content.contains("SHA1 Fingerprint"))
        assertEquals(2, CaBundleExtractor.extractPemBlocks(content).size)

        val emptyDir = File(work, "empty").apply { mkdirs() }
        assertEquals("", CaBundleExtractor.extractBundle(File(work, "empty.pem"), listOf(emptyDir), forceRefresh = true))
    }
}

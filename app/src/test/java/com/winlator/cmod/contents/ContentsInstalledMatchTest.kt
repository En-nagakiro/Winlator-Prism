package com.winlator.cmod.contents

import android.net.Uri
import com.winlator.cmod.core.FileUtils
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ContentsInstalledMatchTest {

    @Test
    fun normalizeVersionKeyHandlesArchiveSuffixesCaseAndTypePrefixes() {
        assertEquals(
            "3.0a",
            ContentsManager.normalizeVersionKey("proton-3.0a.wcp", ContentProfile.ContentType.CONTENT_TYPE_PROTON)
        )
        assertEquals(
            "3.0a",
            ContentsManager.normalizeVersionKey("3.0a", ContentProfile.ContentType.CONTENT_TYPE_PROTON)
        )
        assertEquals(
            "3.0.1-gamesir",
            ContentsManager.normalizeVersionKey("3.0.1-Gamesir", ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
        )
        assertEquals(
            "2.14.1-arm64ec",
            ContentsManager.normalizeVersionKey("vkd3d-2.14.1-arm64ec.wcp.xz", ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
        )
        assertFalse(
            "Distinct nightly and release versions must not collide",
            ContentsManager.normalizeVersionKey("2610-nightly", ContentProfile.ContentType.CONTENT_TYPE_FEXCORE) ==
                ContentsManager.normalizeVersionKey("2610", ContentProfile.ContentType.CONTENT_TYPE_FEXCORE)
        )
    }

    @Test
    fun matchesInstalledProfileHandlesCrossTypeAndAvoidsWineProtonCollision() {
        val localWineProton = ContentProfile().apply {
            type = ContentProfile.ContentType.CONTENT_TYPE_WINE
            verName = "proton-9.0-arm64ec"
            verCode = 1
        }
        val remoteProtonTypo = ContentProfile().apply {
            type = ContentProfile.ContentType.CONTENT_TYPE_PROTON
            verName = "proton-9.0-arm64ec.wcp"
            verCode = 0
            remoteUrl = "https://example.com/proton-9.0-arm64ec.wcp"
        }
        assertTrue(ContentsManager.matchesInstalledProfile(localWineProton, remoteProtonTypo, null))

        val localWine = ContentProfile().apply {
            type = ContentProfile.ContentType.CONTENT_TYPE_WINE
            verName = "wine-9.20"
            verCode = 1
        }
        val remoteProton = ContentProfile().apply {
            type = ContentProfile.ContentType.CONTENT_TYPE_PROTON
            verName = "proton-9.20"
            verCode = 1
            remoteUrl = "https://example.com/proton-9.20.wcp"
        }
        assertFalse(
            "Wine 9.20 must never falsely match Proton 9.20",
            ContentsManager.matchesInstalledProfile(localWine, remoteProton, null)
        )
    }

    @Test
    fun syncContentsDeduplicatesNormalizedAndRecordedRemoteUrlsAndPrunesOnRemoval() {
        val context = RuntimeEnvironment.getApplication()
        val manager = ContentsManager(context)

        val localFex = ContentProfile().apply {
            type = ContentProfile.ContentType.CONTENT_TYPE_FEXCORE
            verName = "2610-fc770b3"
            verCode = 1
        }
        val localVkd3d = ContentProfile().apply {
            type = ContentProfile.ContentType.CONTENT_TYPE_VKD3D
            verName = "3.0.1-Gamesir"
            verCode = 1
        }

        val fexDir = ContentsManager.getInstallDir(context, localFex)
        val vkd3dDir = ContentsManager.getInstallDir(context, localVkd3d)
        try {
            writeLocalProfile(fexDir, "FEXCore", localFex.verName, localFex.verCode)
            writeLocalProfile(vkd3dDir, "VKD3D", localVkd3d.verName, localVkd3d.verCode)

            val nightlyUrl = "https://example.com/FEXCore-2610-fc770b3.wcp"
            val remoteJson = JSONArray()
                .put(
                    JSONObject()
                        .put("type", "FEXCore")
                        .put("verName", "2610-nightly")
                        .put("verCode", 0)
                        .put("remoteUrl", nightlyUrl)
                )
                .put(
                    JSONObject()
                        .put("type", "FEXCore")
                        .put("verName", "2503")
                        .put("verCode", 1)
                        .put("remoteUrl", "https://example.com/FEXCore-2503.wcp")
                )
                .put(
                    JSONObject()
                        .put("type", "VKD3D")
                        .put("verName", "vkd3d-3.0.1-gamesir.wcp")
                        .put("verCode", 0)
                        .put("remoteUrl", "https://example.com/vkd3d-3.0.1-Gamesir.wcp")
                )
                .toString()

            manager.setRemoteProfiles(remoteJson)

            // VKD3D case/prefix/.wcp/verCode mismatch is deduplicated immediately without URL recording
            val vkd3dList = manager.getProfiles(ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
            assertEquals(1, vkd3dList.size)
            assertNull("Installed VKD3D should have no remoteUrl duplicate", vkd3dList[0].remoteUrl)

            // FEXCore 2610-nightly has a completely different name from 2610-fc770b3 until recorded
            val fexBeforeRecord = manager.getProfiles(ContentProfile.ContentType.CONTENT_TYPE_FEXCORE)
            assertTrue(fexBeforeRecord.any { it.remoteUrl == nightlyUrl })

            // Record remoteUrl -> installed local profile, then syncContents()
            manager.recordRemoteInstall(nightlyUrl, localFex)
            manager.syncContents()

            val fexAfterRecord = manager.getProfiles(ContentProfile.ContentType.CONTENT_TYPE_FEXCORE)
            assertFalse(
                "Recorded remote URL must disappear from downloadable list once installed",
                fexAfterRecord.any { it.remoteUrl == nightlyUrl }
            )
            assertTrue(
                "Uninstalled 2503 must remain downloadable",
                fexAfterRecord.any { it.verName == "2503" && it.remoteUrl != null }
            )

            // Remove the local profile and verify recorded mapping is cleared and remote entry returns
            val installedProfile = manager.getInstalledProfiles(ContentProfile.ContentType.CONTENT_TYPE_FEXCORE).first()
            manager.removeContent(installedProfile)
            assertNull(manager.getRecordedEntryForRemoteUrl(nightlyUrl))
            assertTrue(
                "Removing local component must restore remote downloadable entry",
                manager.getProfiles(ContentProfile.ContentType.CONTENT_TYPE_FEXCORE).any { it.remoteUrl == nightlyUrl }
            )
        } finally {
            FileUtils.delete(fexDir)
            FileUtils.delete(vkd3dDir)
        }
    }

    @Test
    fun driverUrlTrackingPrunesStaleDriversAndAdrenoInstallIsIdempotent() {
        val context = RuntimeEnvironment.getApplication()
        val contentsManager = ContentsManager(context)
        val adrenotoolsManager = AdrenotoolsManager(context)

        val driverUrl = "https://example.com/turnip_v25.1.0_R2.zip"
        val driverName = "Turnip-Test-" + UUID.randomUUID().toString().substring(0, 8)
        assertEquals(
            "turnipv2510r2",
            ContentsManager.normalizeDriverMatchKey("turnip_v25.1.0_R2.zip")
        )

        val zipFile = File.createTempFile("adreno-driver", ".zip", context.cacheDir)
        try {
            val meta = JSONObject()
                .put("name", driverName)
                .put("driverVersion", "Vulkan 1.3.305")
                .put("libraryName", "libvulkan_freedreno.so")
            ZipOutputStream(FileOutputStream(zipFile)).use { zip ->
                zip.putNextEntry(ZipEntry("meta.json"))
                zip.write(meta.toString().toByteArray(StandardCharsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("libvulkan_freedreno.so"))
                zip.write(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))
                zip.closeEntry()
            }

            val firstInstall = adrenotoolsManager.installDriver(Uri.fromFile(zipFile))
            assertEquals(driverName, firstInstall)

            // Re-installing an already-present valid driver returns its ID instead of failing
            val secondInstall = adrenotoolsManager.installDriver(Uri.fromFile(zipFile))
            assertEquals(driverName, secondInstall)

            contentsManager.recordRemoteDriverInstall(driverUrl, driverName)
            assertEquals(driverName, contentsManager.getRecordedDriverForRemoteUrl(driverUrl))

            // Pruning with installed driver present retains mapping
            contentsManager.pruneStaleRecordedDrivers(listOf(driverName))
            assertNotNull(contentsManager.getRecordedDriverForRemoteUrl(driverUrl))

            // Removing driver and pruning clears stale mapping
            adrenotoolsManager.removeDriver(driverName)
            contentsManager.pruneStaleRecordedDrivers(emptyList())
            assertNull(contentsManager.getRecordedDriverForRemoteUrl(driverUrl))
        } finally {
            zipFile.delete()
            adrenotoolsManager.removeDriver(driverName)
            contentsManager.clearRecordedDriverInstall(driverName)
        }
    }

    private fun writeLocalProfile(dir: File, type: String, verName: String, verCode: Int) {
        assertTrue(dir.exists() || dir.mkdirs())
        val profile = JSONObject()
            .put("type", type)
            .put("versionName", verName)
            .put("versionCode", verCode)
            .put("description", "test")
            .put("files", JSONArray())
        FileUtils.writeString(File(dir, "profile.json"), profile.toString())
    }
}

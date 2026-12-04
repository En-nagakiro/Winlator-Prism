package com.winlator.cmod.storage

import android.net.Uri
import android.os.Environment
import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GitHubMirrorManager
import com.winlator.cmod.xenvironment.ImageFs
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], shadows = [AudioDriverMigrationTest.GpuShadow::class])
class PrismStorageNetTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun ensureNomediaCreatesFileInGameSubfolderAndRefusesProtectedRoots() {
        val gameDir = tempFolder.newFolder("MyVisualNovel")
        val downloadDir = tempFolder.newFolder("Download")
        val downloadGameDir = File(downloadDir, "Clannad").apply { mkdirs() }
        val dcimDir = tempFolder.newFolder("DCIM")
        val dcimCameraDir = File(dcimDir, "Camera").apply { mkdirs() }
        val picturesDir = tempFolder.newFolder("Pictures")
        val screenshotsDir = File(picturesDir, "Screenshots").apply { mkdirs() }

        // Allowed game folders
        assertTrue(FileUtils.ensureNomedia(gameDir))
        assertTrue(File(gameDir, ".nomedia").isFile)
        // Idempotent when already present
        assertTrue(FileUtils.ensureNomedia(gameDir))

        // Allowed game subfolder inside Download
        assertTrue(FileUtils.ensureNomedia(downloadGameDir))
        assertTrue(File(downloadGameDir, ".nomedia").isFile)

        // Refused top-level protected folders & DCIM/Pictures subtrees
        for (protectedDir in listOf(downloadDir, dcimDir, dcimCameraDir, picturesDir, screenshotsDir)) {
            assertFalse("Should refuse ${protectedDir.path}", FileUtils.ensureNomedia(protectedDir))
            assertFalse("Should not create .nomedia in ${protectedDir.path}", File(protectedDir, ".nomedia").exists())
        }

        // Refused storage roots
        assertTrue(FileUtils.isProtectedNomediaDirectory(File("/storage/emulated/0")))
        assertTrue(FileUtils.isProtectedNomediaDirectory(File("/storage/9016-4EF8")))
        assertTrue(FileUtils.isProtectedNomediaDirectory(File("/mnt/media_rw/9016-4EF8")))
        assertTrue(FileUtils.isProtectedNomediaDirectory(Environment.getExternalStorageDirectory()))
        assertFalse(FileUtils.ensureNomedia(Environment.getExternalStorageDirectory()))
    }

    @Test
    fun safVolumeParsingHandlesTreeDocumentAndMediaRwFallbackSafely() {
        val treeUri = Uri.parse("content://com.android.externalstorage.documents/tree/9016-4EF8%3AGames%2FVN")
        assertEquals("9016-4EF8:Games/VN", FileUtils.extractSafDocumentId(null, treeUri))

        val docInTreeUri = Uri.parse(
            "content://com.android.externalstorage.documents/tree/9016-4EF8%3AGames/document/9016-4EF8%3AGames%2FClannad"
        )
        assertEquals("9016-4EF8:Games/Clannad", FileUtils.extractSafDocumentId(null, docInTreeUri))

        val docUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AGames%2FTest%2B1")
        assertEquals("primary:Games/Test+1", FileUtils.extractSafDocumentId(null, docUri))

        // Invalid URI must not crash
        val invalidUri = Uri.parse("content://com.example.unknown/foo/bar")
        assertNull(FileUtils.extractSafDocumentId(null, invalidUri))

        // Percent decoding preserves '+' and stray '%' while decoding UTF-8
        assertEquals(
            "Game+DLC/100%_Clear/\u6e38\u620f",
            FileUtils.decodePercentEscapesSafely("Game+DLC/100%_Clear/%E6%B8%B8%E6%88%8F")
        )

        val volumeDir = tempFolder.newFolder("sv_9016")
        val storageDir = tempFolder.newFolder("storage_9016")
        val mediaRwDir = tempFolder.newFolder("mediarw_9016")
        val volumeGames = File(volumeDir, "Games").apply { mkdirs() }
        val storageGames = File(storageDir, "Games").apply { mkdirs() }
        val mediaRwGames = File(mediaRwDir, "Games").apply { mkdirs() }

        // 1. StorageVolume.getDirectory() takes priority over /storage/<uuid> and /mnt/media_rw/<uuid>
        val resolvedFromVolume = FileUtils.resolveExternalVolumePath(
            "9016-4EF8",
            "Games",
            listOf(volumeDir),
            storageDir,
            mediaRwDir,
            FileUtils.PathAccessChecker { it.exists() }
        )
        assertEquals(volumeGames.absolutePath, resolvedFromVolume)

        // 2. Falls back to readable /storage/<uuid>, never returning unreadable /mnt/media_rw/<uuid>
        val resolvedFromStorage = FileUtils.resolveExternalVolumePath(
            "9016-4EF8",
            "Games",
            emptyList(),
            storageDir,
            mediaRwDir,
            FileUtils.PathAccessChecker { file -> file.absolutePath == storageGames.absolutePath }
        )
        assertEquals(storageGames.absolutePath, resolvedFromStorage)

        // 3. Returns null cleanly when all candidates (including /mnt/media_rw) are unreadable
        val inaccessible = FileUtils.resolveExternalVolumePath(
            "9016-4EF8",
            "Games",
            listOf(volumeDir),
            storageDir,
            mediaRwDir,
            FileUtils.PathAccessChecker { false }
        )
        assertNull(inaccessible)

        // 4. Primary and home volume IDs resolve against primaryRoot; unreadable raw /mnt/media_rw returns null
        val fakePrimary = tempFolder.newFolder("primary_root")
        assertEquals(
            File(fakePrimary, "Winlator/Games").absolutePath,
            FileUtils.resolveSafDocumentId("primary:Winlator/Games", emptyList(), fakePrimary, null)
        )
        assertEquals(
            File(fakePrimary, "Documents/Saves").absolutePath,
            FileUtils.resolveSafDocumentId("home:Saves", emptyList(), fakePrimary, null)
        )
        assertNull(
            FileUtils.resolveSafDocumentId(
                "raw:/mnt/media_rw/9016-4EF8/Games",
                emptyList(),
                fakePrimary,
                FileUtils.PathAccessChecker { false }
            )
        )
        assertTrue(mediaRwGames.exists())
    }

    @Test
    fun storageBackupRoundTripAutoRecreatesMissingContainerConfigShortcutsRegistryAndSaves() {
        val context = RuntimeEnvironment.getApplication()
        val homeDir = File(ImageFs.find(context).rootDir, "home")
        homeDir.deleteRecursively()
        try {
            val containerRoot = File(homeDir, "${ImageFs.USER}-1").apply { mkdirs() }
            val original = Container(1).apply {
                setRootDir(containerRoot)
                setName("Galgame Box")
                setScreenSize("1920x1080")
                setEnvVars("WINEESYNC=1 LANG=ja_JP.UTF-8")
                setDrives("D:/storage/emulated/0/DownloadE:/storage/9016-4EF8/Games")
                saveData()
            }
            assertTrue(original.configFile.isFile)

            val wineDir = File(containerRoot, ".wine").apply { mkdirs() }
            File(wineDir, "user.reg").writeText("WINE REGISTRY Version 2\n[Software\\\\Prism]\n\"Mode\"=\"VN\"\n")
            File(wineDir, "system.reg").writeText("WINE REGISTRY Version 2\n[System\\\\CurrentControlSet]\n")

            val userDir = File(wineDir, "drive_c/users/${ImageFs.USER}").apply { mkdirs() }
            val desktopDir = File(userDir, "Desktop").apply { mkdirs() }
            File(desktopDir, "Clannad.desktop").writeText(
                "[Desktop Entry]\nName=Clannad\nExec=env WINEPREFIX=\"/home/${ImageFs.USER}/.wine\" wine \"D:\\\\Clannad\\\\Clannad.exe\"\nType=Application\ncontainer_id:1\n"
            )
            val saveFile = File(userDir, "Documents/save01.sav").apply {
                parentFile?.mkdirs()
                writeText("precious-save-slot-01")
            }
            val iconFile = File(containerRoot, ".local/share/icons/hicolor/64x64/apps/Clannad.png").apply {
                parentFile?.mkdirs()
                writeText("fake-png-icon")
            }

            assertEquals(1, ContainerManager(context).containers.size)

            val archiveBytes = ByteArrayOutputStream().use { out ->
                StorageBackup.backupToStream(
                    context = context,
                    stream = out,
                    parts = setOf(BackupPart.SETTINGS, BackupPart.SAVES)
                )
                out.toByteArray()
            }

            // Simulate reinstall / device migration where the container does not exist yet
            homeDir.deleteRecursively()
            assertTrue(ContainerManager(context).containers.isEmpty())

            StorageBackup.restoreFromStream(context, archiveBytes.inputStream())

            val restoredManager = ContainerManager(context)
            val restored = restoredManager.getContainerById(1)
            assertNotNull("Container 1 should be auto-recreated from backup config", restored)
            assertEquals("Galgame Box", restored!!.name)
            assertEquals("1920x1080", restored.screenSize)
            assertEquals("WINEESYNC=1 LANG=ja_JP.UTF-8", restored.envVars)
            assertEquals("D:/storage/emulated/0/DownloadE:/storage/9016-4EF8/Games", restored.drives)

            assertEquals(
                "WINE REGISTRY Version 2\n[Software\\\\Prism]\n\"Mode\"=\"VN\"\n",
                File(restored.rootDir, ".wine/user.reg").readText()
            )
            assertEquals(
                "WINE REGISTRY Version 2\n[System\\\\CurrentControlSet]\n",
                File(restored.rootDir, ".wine/system.reg").readText()
            )
            assertEquals(
                "precious-save-slot-01",
                File(restored.rootDir, ".wine/drive_c/users/${ImageFs.USER}/Documents/save01.sav").readText()
            )
            assertEquals(
                "fake-png-icon",
                File(restored.rootDir, ".local/share/icons/hicolor/64x64/apps/Clannad.png").readText()
            )
            assertTrue(saveFile.isFile && iconFile.isFile)
            val shortcuts = restoredManager.loadShortcuts()
            assertTrue("Restored desktop shortcut should be discovered", shortcuts.any { it.name == "Clannad" })

            // Legacy archive without container-config for a missing container must still fail cleanly
            val legacySource = tempFolder.newFolder("legacy_saves")
            File(legacySource, "slot.dat").writeText("legacy")
            val legacyRoot = JSONObject().put("kind", "saves").put("path", "").put("container", 9)
            val legacyManifest = JSONObject()
                .put("format", "ludashi-data")
                .put("version", 1)
                .put("roots", JSONArray().put(legacyRoot))
                .put("settings", JSONObject())
            val legacyBytes = ByteArrayOutputStream().use { out ->
                StorageBackup.write(out, listOf(legacyRoot to legacySource), legacyManifest)
                out.toByteArray()
            }
            val missingErr = assertThrows(IllegalStateException::class.java) {
                StorageBackup.restoreFromStream(context, legacyBytes.inputStream())
            }
            assertTrue(missingErr.message.orEmpty().contains("Create container 9"))
        } finally {
            homeDir.deleteRecursively()
        }
    }

    @Test
    fun mirrorHealthDeprioritizesUnhealthyNodesAndRecoversAfterCooldown() {
        var fakeNow = 100_000L
        val originalClock = GitHubMirrorManager.clockMs
        val originalUrl = "https://github.com/example/winlator/releases/download/v1/runtime.tar.zst"
        try {
            GitHubMirrorManager.clockMs = { fakeNow }
            GitHubMirrorManager.clearUnhealthyNodes()

            assertTrue("Curated node pool should have at least 4 nodes", GitHubMirrorManager.BUILTIN_NODES.size >= 4)

            val initial = GitHubMirrorManager.candidateUrls(originalUrl)
            assertEquals(GitHubMirrorManager.BUILTIN_NODES.first().prefix + originalUrl, initial.first())
            assertEquals(originalUrl, initial.last())

            // Mark first mirror unhealthy -> next healthy mirror moves to front; failed node moves behind direct
            val failedCandidate = initial.first()
            GitHubMirrorManager.markCandidateUnhealthy(failedCandidate, originalUrl)
            assertTrue(GitHubMirrorManager.isCandidateUnhealthy(failedCandidate, originalUrl))

            val rotated = GitHubMirrorManager.candidateUrls(originalUrl)
            assertTrue("Should rotate away from unhealthy first node", rotated.first() != failedCandidate)
            assertTrue(
                "Unhealthy mirror should be deprioritized after direct fallback",
                rotated.indexOf(failedCandidate) > rotated.indexOf(originalUrl)
            )

            // Cooldown expiry automatically restores node eligibility
            fakeNow += GitHubMirrorManager.UNHEALTHY_COOLDOWN_MS + 1L
            assertFalse(GitHubMirrorManager.isCandidateUnhealthy(failedCandidate, originalUrl))
            assertEquals(failedCandidate, GitHubMirrorManager.candidateUrls(originalUrl).first())
        } finally {
            GitHubMirrorManager.clockMs = originalClock
            GitHubMirrorManager.clearUnhealthyNodes()
        }
    }

    @Test
    fun stallWatchdogAbortsZeroByteMirrorAndHtmlInterceptionThenFailsOverCleanly() {
        GitHubMirrorManager.clearUnhealthyNodes()
        val releaseStalledServer = CountDownLatch(1)
        val stallServer = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val htmlServer = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val goodServer = ServerSocket(0, 5, InetAddress.getLoopbackAddress())

        val stallThread = Thread {
            runCatching {
                stallServer.accept().use { socket ->
                    drainHttpHeaders(socket.getInputStream())
                    val headers = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/octet-stream\r\n" +
                        "Content-Length: 64\r\n" +
                        "Connection: close\r\n\r\n"
                    socket.getOutputStream().write(headers.toByteArray(StandardCharsets.US_ASCII))
                    socket.getOutputStream().flush()
                    // Hold open with 0 payload bytes until test finishes
                    releaseStalledServer.await(10, TimeUnit.SECONDS)
                }
            }
        }.apply { isDaemon = true; start() }

        val htmlThread = Thread {
            runCatching {
                htmlServer.accept().use { socket ->
                    drainHttpHeaders(socket.getInputStream())
                    val body = "<!DOCTYPE html><html><head><title>Blocked</title></head><body>WAF</body></html>"
                        .toByteArray(StandardCharsets.UTF_8)
                    val headers = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/octet-stream\r\n" +
                        "Content-Length: ${body.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    socket.getOutputStream().write(headers.toByteArray(StandardCharsets.US_ASCII))
                    socket.getOutputStream().write(body)
                    socket.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        val goodPayload = "PRISM-MIRROR-OK-BYTES"
        val goodThread = Thread {
            runCatching {
                goodServer.accept().use { socket ->
                    drainHttpHeaders(socket.getInputStream())
                    val body = goodPayload.toByteArray(StandardCharsets.UTF_8)
                    val headers = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/octet-stream\r\n" +
                        "Content-Length: ${body.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    socket.getOutputStream().write(headers.toByteArray(StandardCharsets.US_ASCII))
                    socket.getOutputStream().write(body)
                    socket.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val originalUrl = "https://github.com/example/repo/releases/download/v1/pkg.bin"
            val stallUrl = "http://127.0.0.1:${stallServer.localPort}/pkg.bin"
            val htmlUrl = "http://127.0.0.1:${htmlServer.localPort}/pkg.bin"
            val goodUrl = "http://127.0.0.1:${goodServer.localPort}/pkg.bin"

            val dest = File(tempFolder.root, "downloaded/pkg.bin")
            val startedMs = System.currentTimeMillis()
            val ok = GitHubMirrorManager.downloadCandidatesToFile(
                originalUrl = originalUrl,
                candidates = listOf(stallUrl, htmlUrl, goodUrl),
                destination = dest,
                stallTimeoutMs = 350L,
                connectTimeoutMs = 2_000,
            )
            val elapsedMs = System.currentTimeMillis() - startedMs

            assertTrue("Download should fail over to healthy candidate", ok)
            assertTrue("Stall watchdog should abort promptly instead of hanging (elapsed=${elapsedMs}ms)", elapsedMs < 5_000L)
            assertEquals(goodPayload, dest.readText(StandardCharsets.UTF_8))
            assertFalse("Temporary .part file must be cleaned up", File(dest.parentFile, "${dest.name}.part").exists())

            assertTrue("Stalled node should be marked unhealthy", GitHubMirrorManager.isCandidateUnhealthy(stallUrl, originalUrl))
            assertTrue("HTML interception node should be marked unhealthy", GitHubMirrorManager.isCandidateUnhealthy(htmlUrl, originalUrl))
            assertFalse("Healthy node should not be marked unhealthy", GitHubMirrorManager.isCandidateUnhealthy(goodUrl, originalUrl))
        } finally {
            releaseStalledServer.countDown()
            runCatching { stallServer.close() }
            runCatching { htmlServer.close() }
            runCatching { goodServer.close() }
            stallThread.join(1_000)
            htmlThread.join(1_000)
            goodThread.join(1_000)
            GitHubMirrorManager.clearUnhealthyNodes()
        }
    }

    private fun drainHttpHeaders(input: java.io.InputStream) {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.US_ASCII))
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
        }
    }
}

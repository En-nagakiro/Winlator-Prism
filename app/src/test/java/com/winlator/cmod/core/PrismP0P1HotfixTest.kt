package com.winlator.cmod.core

import androidx.compose.ui.unit.Density
import com.winlator.cmod.XServerDisplayActivity
import com.winlator.cmod.components.Component
import com.winlator.cmod.components.ComponentStep
import com.winlator.cmod.components.OfflineComponentInstaller
import com.winlator.cmod.services.NotificationService
import com.winlator.cmod.steam.SteamStorage
import com.winlator.cmod.ui.PrismLaunchStages
import com.winlator.cmod.ui.container.shouldSkipOpenGlDefaultAutoSwitch
import com.winlator.cmod.ui.settings.isNonSystemRendererDriver
import com.winlator.cmod.ui.theme.PrismAdaptiveDensity
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class])
class PrismP0P1HotfixTest {

    @Test
    fun xServerDisplayActivityRemovesRedundantEnglishNotificationMethod() {
        val methodNames = XServerDisplayActivity::class.java.declaredMethods.map { it.name }
        assertFalse(
            "Redundant hardcoded English notification helper must be removed",
            methodNames.contains("createNotifcationChannel")
        )
        assertEquals(-1, XServerDisplayActivity.NOTIFICATION_ID)
    }

    @Test
    fun notificationServiceEnsureStartedLaunchesForegroundKeepAlive() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(NotificationService.isRunning())
        assertTrue(NotificationService.ensureStarted(app))
        val started = shadowOf(app).nextStartedService
        assertNotNull("ensureStarted must launch NotificationService", started)
        assertEquals(NotificationService::class.java.name, started.component?.className)
    }

    @Test
    fun existingContainersNeverSilentlyFlipGraphicsDriverOnOpen() {
        assertTrue(shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting = true, extraFlag = null))
        assertTrue(shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting = true, extraFlag = "0"))
        assertTrue(shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting = false, extraFlag = "1"))
        assertFalse(shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting = false, extraFlag = null))
        assertFalse(shouldSkipOpenGlDefaultAutoSwitch(isEditingExisting = false, extraFlag = "0"))
    }

    @Test
    fun rendererDriverGuardDetectsNonSystemDriverIds() {
        assertFalse(isNonSystemRendererDriver(null))
        assertFalse(isNonSystemRendererDriver(""))
        assertFalse(isNonSystemRendererDriver("system"))
        assertFalse(isNonSystemRendererDriver("System"))
        assertTrue(isNonSystemRendererDriver("turnip-25.2.0"))
        assertTrue(isNonSystemRendererDriver("adreno_custom"))
    }

    @Test
    fun steamManualFolderNormalizationAndDeduplicatedLudashiSubdir() {
        val context = RuntimeEnvironment.getApplication()
        assertNull(SteamStorage.normalizeManualFolderPath("   "))

        val base = File(context.cacheDir, "manual-steam-dir").apply { mkdirs() }
        val normalized = SteamStorage.normalizeManualFolderPath("  ${base.absolutePath}  ")
        assertEquals(base.canonicalFile, normalized)

        SteamStorage.setRoot(context, normalized)
        val firstRoot = SteamStorage.root(context).canonicalFile
        assertEquals(File(base, "LudashiSteam").canonicalFile, firstRoot)

        // Saving the already-normalized LudashiSteam path must not nest LudashiSteam/LudashiSteam.
        SteamStorage.setRoot(context, firstRoot)
        assertEquals(firstRoot, SteamStorage.root(context).canonicalFile)
    }

    @Test
    fun launchCurtainSlowDiagnosticThresholdAndSummaryFormat() {
        assertFalse(PrismLaunchStages.isSlowWindowLaunch(PrismLaunchStages.STAGE_PREPARE_ENV, 60_000L))
        assertFalse(PrismLaunchStages.isSlowWindowLaunch(PrismLaunchStages.STAGE_LOAD_DRIVER, 60_000L))
        assertFalse(PrismLaunchStages.isSlowWindowLaunch(PrismLaunchStages.STAGE_START_WINDOW, 24_999L))
        assertTrue(PrismLaunchStages.isSlowWindowLaunch(PrismLaunchStages.STAGE_START_WINDOW, 25_000L))

        assertEquals(
            "X++ · Vulkan · wrapper",
            PrismLaunchStages.buildDiagnosticSummary("X++", "Vulkan", "wrapper", "system")
        )
        assertEquals(
            "X++ · Vulkan · freedreno · Renderer: turnip-v27",
            PrismLaunchStages.buildDiagnosticSummary("X++", "Vulkan", "freedreno", "turnip-v27")
        )
    }

    @Test
    fun tarCompressorCreatesMissingParentDirsForFlatVcredistArchives() {
        val context = RuntimeEnvironment.getApplication()
        val archive = File(context.cacheDir, "vcredist2005_dll__libs.tar.xz")
        val dest = File(context.cacheDir, "vcredist_extract_${System.nanoTime()}").apply { mkdirs() }
        try {
            FileOutputStream(archive).use { fos ->
                XZCompressorOutputStream(fos).use { xzos ->
                    TarArchiveOutputStream(xzos).use { tar ->
                        val files = mapOf(
                            "win64/msvcm80.dll" to "PE64-MSVCM80".toByteArray(),
                            "win32/msvcr80.dll" to "PE32-MSVCR80".toByteArray()
                        )
                        for ((path, payload) in files) {
                            val entry = TarArchiveEntry(path)
                            entry.size = payload.size.toLong()
                            tar.putArchiveEntry(entry)
                            tar.write(payload)
                            tar.closeArchiveEntry()
                        }
                        tar.finish()
                    }
                }
            }

            assertTrue(
                "Archives omitting parent directory entries must still unpack cleanly",
                TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, archive, dest)
            )
            assertEquals("PE64-MSVCM80", File(dest, "win64/msvcm80.dll").readText())
            assertEquals("PE32-MSVCR80", File(dest, "win32/msvcr80.dll").readText())
        } finally {
            archive.delete()
            dest.deleteRecursively()
        }
    }

    @Test
    fun githubMirrorManagerRejectsCorruptArchivePayloadsAndTextErrors() {
        val xzUrl = "https://github.com/Other-backup/winlator-imagefs-v2/releases/download/ludashi-system-libraries-v1/vcredist2005_dll__libs.tar.xz"
        val tzstUrl = "https://github.com/example/repo/releases/download/v1/pkg.tzst"
        val zipUrl = "https://github.com/example/repo/releases/download/v1/driver.zip"

        assertTrue(GitHubMirrorManager.looksLikeMirrorHtmlError(xzUrl, "text/html; charset=utf-8"))
        assertTrue(GitHubMirrorManager.looksLikeMirrorHtmlError(xzUrl, "text/plain"))
        assertTrue(GitHubMirrorManager.looksLikeMirrorHtmlError(xzUrl, "application/json"))
        assertFalse(GitHubMirrorManager.looksLikeMirrorHtmlError(xzUrl, "application/octet-stream"))
        assertFalse(GitHubMirrorManager.looksLikeMirrorHtmlError("https://raw.githubusercontent.com/a/b/main/components.json", "application/json"))

        val errBytes = "{\"error\":\"rate limited\"}".toByteArray()
        assertTrue(GitHubMirrorManager.looksLikeCorruptArchivePayload(xzUrl, errBytes, errBytes.size))
        assertTrue(GitHubMirrorManager.looksLikeCorruptArchivePayload(tzstUrl, errBytes, errBytes.size))
        assertTrue(GitHubMirrorManager.looksLikeCorruptArchivePayload(zipUrl, errBytes, errBytes.size))

        val xzMagic = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00, 0x00, 0x04)
        val zstdMagic = byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte(), 0x00, 0x00)
        val zipMagic = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertFalse(GitHubMirrorManager.looksLikeCorruptArchivePayload(xzUrl, xzMagic, xzMagic.size))
        assertFalse(GitHubMirrorManager.looksLikeCorruptArchivePayload(tzstUrl, zstdMagic, zstdMagic.size))
        assertFalse(GitHubMirrorManager.looksLikeCorruptArchivePayload(zipUrl, zipMagic, zipMagic.size))
    }

    @Test
    fun offlineComponentInstallerAcceptsTzstArchiveSteps() {
        val step = ComponentStep(
            "download_archive",
            JSONObject().put("url", "https://github.com/example/repo/releases/download/v1/runtime.tzst")
        )
        val comp = Component(
            name = "sample_tzst_runtime",
            description = "Sample",
            provider = "Test",
            status = "ready",
            dependencies = emptyList(),
            steps = listOf(step)
        )
        assertTrue(OfflineComponentInstaller.canInstall(comp, mapOf(comp.name to comp)))
    }

    @Test
    fun adaptiveDensityScalesShortWideLandscapeWhileKeepingNormalScreensUnchanged() {
        // Normal flagship landscape (Meizu 21 Note: 922x419dp) & tablet: untouched 1.0x
        assertEquals(1f, PrismAdaptiveDensity.computeScale(922, 419), 0.0001f)
        assertEquals(1f, PrismAdaptiveDensity.computeScale(1200, 750), 0.0001f)

        // 2400x1080 @ 480dpi (800x360dp): scales cleanly so effective height matches safe design floor (~416dp)
        val scale2400 = PrismAdaptiveDensity.computeScale(800, 360)
        assertEquals(360f / PrismAdaptiveDensity.MIN_LANDSCAPE_HEIGHT_DP, scale2400, 0.001f)
        val adapted2400 = PrismAdaptiveDensity.adapt(Density(3.0f, 1.35f), 800, 360)
        assertEquals(3.0f * scale2400, adapted2400.density, 0.001f)
        assertEquals(PrismAdaptiveDensity.MAX_FONT_SCALE, adapted2400.fontScale, 0.0001f)

        // Extreme split-screen / very small height: shortest < 340dp uses ultra-compact readability floor
        assertEquals(PrismAdaptiveDensity.MIN_SCALE_ULTRA_COMPACT, PrismAdaptiveDensity.computeScale(600, 260), 0.0001f)

        // Portrait: standard 412dp stays 1.0x; narrow 360dp scales gently
        assertEquals(1f, PrismAdaptiveDensity.computeScale(412, 915), 0.0001f)
        assertEquals(360f / PrismAdaptiveDensity.MIN_PORTRAIT_WIDTH_DP, PrismAdaptiveDensity.computeScale(360, 780), 0.001f)
    }
}

package com.winlator.cmod.ui

import com.winlator.cmod.R
import com.winlator.cmod.ui.PrismDisplayRefreshHelper.DisplayModeSpec
import com.winlator.cmod.ui.onboarding.resolveInitPhaseStringRes
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream

class PrismMotionAndRefreshTest {

    @Test
    fun selectHighestRefreshMode_picksMaxRateAtMatchingResolution() {
        val current = DisplayModeSpec(modeId = 1, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 60f)
        val modes = listOf(
            current,
            DisplayModeSpec(modeId = 2, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 120f),
            DisplayModeSpec(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 144f)
        )
        val selected = PrismDisplayRefreshHelper.selectHighestRefreshMode(current, modes)
        assertNotNull(selected)
        assertEquals(2, selected!!.modeId)
        assertEquals(120f, selected.refreshRate, 0.01f)
    }

    @Test
    fun selectHighestRefreshMode_preservesCurrentModeOnRefreshRateTie() {
        val current = DisplayModeSpec(modeId = 7, physicalWidth = 1200, physicalHeight = 2670, refreshRate = 120f)
        val modes = listOf(
            DisplayModeSpec(modeId = 5, physicalWidth = 1200, physicalHeight = 2670, refreshRate = 120f),
            current,
            DisplayModeSpec(modeId = 6, physicalWidth = 1200, physicalHeight = 2670, refreshRate = 60f)
        )
        val selected = PrismDisplayRefreshHelper.selectHighestRefreshMode(current, modes)
        assertNotNull(selected)
        assertEquals(7, selected!!.modeId)
    }

    @Test
    fun selectHighestRefreshMode_handlesEmptySupportedList() {
        val current = DisplayModeSpec(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 90f)
        val selected = PrismDisplayRefreshHelper.selectHighestRefreshMode(current, emptyList())
        assertEquals(current, selected)
    }

    @Test
    fun formatRuntimeLabelFast_formatsWithoutDiskSync() {
        assertEquals("Proton 11.0-7 arm64ec", com.winlator.cmod.GameDetailFragment.formatRuntimeLabelFast("proton-11.0-7-arm64ec"))
        assertEquals("Proton 9 x86_64", com.winlator.cmod.GameDetailFragment.formatRuntimeLabelFast("proton-9.0-x86_64"))
        assertEquals("Wine 9.20 arm64ec", com.winlator.cmod.GameDetailFragment.formatRuntimeLabelFast("wine-9.20-arm64ec"))
        assertEquals("Wine", com.winlator.cmod.GameDetailFragment.formatRuntimeLabelFast(""))
    }

    @Test
    fun resolveInitPhaseStringRes_tracksLifecyclePhases() {
        assertEquals(R.string.prism_init_phase_system, resolveInitPhaseStringRes(coreReady = false, progress = 0))
        assertEquals(R.string.prism_init_phase_system, resolveInitPhaseStringRes(coreReady = false, progress = 74))
        assertEquals(R.string.prism_init_phase_runtime, resolveInitPhaseStringRes(coreReady = false, progress = 75))
        assertEquals(R.string.prism_init_phase_runtime, resolveInitPhaseStringRes(coreReady = false, progress = 96))
        assertEquals(R.string.prism_init_phase_ready, resolveInitPhaseStringRes(coreReady = false, progress = 100))
        assertEquals(R.string.prism_init_phase_ready, resolveInitPhaseStringRes(coreReady = true, progress = 42))
    }

    @Test
    fun slimmedBundledArchives_decompressCleanlyWithRuntimeZstdJni() {
        val assetsDir = resolveAssetsDir()
        assertFalse("layers.tzst should be removed from release assets", File(assetsDir, "layers.tzst").exists())

        val archives = listOf(
            "graphics_driver/opengl_zink.tzst",
            "graphics_driver/wrapper.tzst",
            "graphics_driver/extra_libs.tzst",
            "dxwrapper/dxvk-1.10.3.tzst",
            "dxwrapper/vkd3d-3.2.tzst",
            "fexcore/fexcore-2612.1.tzst"
        )
        for (rel in archives) {
            val file = File(assetsDir, rel)
            assertTrue("Missing asset: $rel", file.isFile)
            var entries = 0
            ZstdCompressorInputStream(BufferedInputStream(FileInputStream(file))).use { zis ->
                TarArchiveInputStream(zis).use { tis ->
                    while (tis.nextTarEntry != null) {
                        entries++
                    }
                }
            }
            assertTrue("Expected non-empty tar archive for $rel", entries > 0)
        }

        // Verify slimmed imagefs.tar.zst (if present locally) streams cleanly with runtime zstd-jni (windowLog=27).
        val imageFs = File(assetsDir, "imagefs.tar.zst")
        if (imageFs.isFile) {
            var entries = 0
            var foundUsrLib = false
            ZstdCompressorInputStream(BufferedInputStream(FileInputStream(imageFs))).use { zis ->
                TarArchiveInputStream(zis).use { tis ->
                    while (true) {
                        val entry = tis.nextTarEntry ?: break
                        entries++
                        if (entry.name.contains("usr/lib/")) foundUsrLib = true
                    }
                }
            }
            assertTrue("Expected >1000 entries in slimmed imagefs.tar.zst, got $entries", entries > 1000)
            assertTrue("Expected usr/lib entries inside imagefs.tar.zst", foundUsrLib)
        }
    }

    private fun resolveAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/assets from ${File(".").absolutePath}")
    }
}

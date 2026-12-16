package com.winlator.cmod.ui

import com.winlator.cmod.R
import com.winlator.cmod.lsfg.LosslessScaling
import com.winlator.cmod.session.DisplaySurfaceBinder
import com.winlator.cmod.ui.library.computePortraitPosterStageHeightDp
import com.winlator.cmod.ui.settings.normalizeResolution
import com.winlator.cmod.ui.theme.PrismAdaptiveDensity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class PrismEdgeResolutionAndUpstreamTest {

    @Test
    fun edgeHeaderAndTwoPaneBreakpointsProtectCompactAndSquareDevices() {
        // 4:3 & near-square handhelds must NOT crowd a single-row header or crush 2-pane forms
        assertFalse(PrismEdgeLayout.useSingleRowHeader(480, 360))
        assertFalse(PrismEdgeLayout.useTwoPaneLayout(480, 360))
        assertFalse(PrismEdgeLayout.useSingleRowHeader(413, 360))
        assertFalse(PrismEdgeLayout.useTwoPaneLayout(413, 360))
        assertFalse(PrismEdgeLayout.useSingleRowHeader(360, 360))
        assertFalse(PrismEdgeLayout.useTwoPaneLayout(360, 360))
        assertFalse(PrismEdgeLayout.useSingleRowHeader(568, 320))
        assertFalse(PrismEdgeLayout.useTwoPaneLayout(568, 320))

        // Compact 16:9 landscape (640x360dp): two-pane editors fit with narrower 176dp rail,
        // while header stays 2-tier until >=660dp to avoid Wordmark+Tabs+4-Actions overlap
        assertFalse(PrismEdgeLayout.useSingleRowHeader(640, 360))
        assertTrue(PrismEdgeLayout.useTwoPaneLayout(640, 360))
        assertEquals(176, PrismEdgeLayout.expertRailWidthDp(640))

        // Unfolded foldable portrait (600x680dp) stays single-column; landscape (680x600dp) uses wide layout
        assertFalse(PrismEdgeLayout.useSingleRowHeader(600, 680))
        assertFalse(PrismEdgeLayout.useTwoPaneLayout(600, 680))
        assertTrue(PrismEdgeLayout.useSingleRowHeader(680, 600))
        assertTrue(PrismEdgeLayout.useTwoPaneLayout(680, 600))

        // Standard flagship landscape (915x411dp) and ultra-wide (1000x412dp)
        assertTrue(PrismEdgeLayout.useSingleRowHeader(915, 411))
        assertTrue(PrismEdgeLayout.useTwoPaneLayout(915, 411))
        assertEquals(220, PrismEdgeLayout.expertRailWidthDp(915))
        assertTrue(PrismEdgeLayout.settingsHorizontalPaddingDp(1000) >= 80)
        assertEquals(12, PrismEdgeLayout.settingsHorizontalPaddingDp(320))
        assertEquals(16, PrismEdgeLayout.settingsHorizontalPaddingDp(411))
    }

    @Test
    fun sidebarDrawerAndDialogHeightsStayWithinCompactViewports() {
        // 320dp cover screen / 360dp RG Cube retain dismissible scrim margin
        assertEquals(276, PrismEdgeLayout.sidebarDrawerWidthDp(320))
        assertEquals(316, PrismEdgeLayout.sidebarDrawerWidthDp(360))
        assertEquals(320, PrismEdgeLayout.sidebarDrawerWidthDp(411))
        assertEquals(320, PrismEdgeLayout.sidebarDrawerWidthDp(800))
        assertEquals(340, PrismEdgeLayout.sidebarDrawerWidthDp(960))

        // Dialogs never exceed viewport height even on 320dp-tall screens
        for (h in listOf(300, 320, 360, 411, 720, 915)) {
            val maxH = PrismEdgeLayout.dialogMaxHeightDp(h, fraction = 0.84f, minPreferredDp = 300f)
            assertTrue("Dialog height $maxH must fit inside viewport $h", maxH <= h - 24f)
            assertTrue("Dialog height $maxH must stay usable", maxH >= 180f)
        }

        // Grid columns adapt cleanly from narrow cover screen up to desktop/DeX
        assertEquals(1, PrismEdgeLayout.libraryGridColumns(411, gridEnabled = false))
        assertEquals(2, PrismEdgeLayout.libraryGridColumns(320, gridEnabled = true))
        assertEquals(2, PrismEdgeLayout.libraryGridColumns(411, gridEnabled = true))
        assertEquals(5, PrismEdgeLayout.libraryGridColumns(960, gridEnabled = true))
        assertEquals(6, PrismEdgeLayout.libraryGridColumns(1440, gridEnabled = true))
    }

    @Test
    fun adaptiveDensityHandlesFoldablesAndUltraCompactHandhelds() {
        // Large unfolded foldable (600x640dp) should NOT be downscaled
        assertEquals(1f, PrismAdaptiveDensity.computeScale(600, 640), 0.001f)
        assertEquals(1f, PrismAdaptiveDensity.computeScale(720, 680), 0.001f)

        // Standard phone (411x915dp) stays 1.0
        assertEquals(1f, PrismAdaptiveDensity.computeScale(411, 915), 0.001f)

        // Ultra-compact 320x320dp / 568x320dp allows downscaling to 0.72 floor
        val squareTiny = PrismAdaptiveDensity.computeScale(320, 320)
        assertTrue("Expected <= 0.78 for 320x320dp, got $squareTiny", squareTiny in 0.72f..0.78f)
        val shortLand = PrismAdaptiveDensity.computeScale(568, 320)
        assertTrue("Expected in [0.72, 0.78] for 568x320dp, got $shortLand", shortLand in 0.72f..0.78f)

        // 360x360dp keeps standard 0.78 floor
        assertEquals(0.78f, PrismAdaptiveDensity.computeScale(360, 360), 0.001f)
    }

    @Test
    fun portraitPosterStageHeightNeverOverflowsSquareOrShortScreens() {
        // Square 360x360dp handheld must fit hero cleanly inside screen height
        val squareStage = computePortraitPosterStageHeightDp(360, 360, hasTallOrSquarePoster = true)
        assertTrue("Square stage $squareStage must be < 360dp", squareStage < 320f)
        assertTrue("Square stage $squareStage must stay >= 210dp", squareStage >= 210f)

        // Compact 320x568dp phone keeps header + dock space
        val compactStage = computePortraitPosterStageHeightDp(320, 568, hasTallOrSquarePoster = true)
        assertTrue("Compact stage $compactStage must fit with header+dock", compactStage <= 380f)

        // Standard flagship phone (411x915dp) remains full 2:3 edge-to-edge height (~616.5dp)
        val flagshipStage = computePortraitPosterStageHeightDp(411, 915, hasTallOrSquarePoster = true)
        assertEquals(616.5f, flagshipStage, 1.5f)
    }

    @Test
    fun pipAspectRatioClampsExtremeUltraWideAndPortraitResolutions() {
        val ultraWide = DisplaySurfaceBinder.clampPipAspectRatio(3200, 1000)
        assertTrue(ultraWide.toDouble() <= 2.39 && ultraWide.toDouble() >= 2.35)

        val portraitTall = DisplaySurfaceBinder.clampPipAspectRatio(720, 2160)
        assertTrue(portraitTall.toDouble() >= 0.4185 && portraitTall.toDouble() <= 0.43)

        val standard = DisplaySurfaceBinder.clampPipAspectRatio(1680, 720)
        assertEquals(7, standard.numerator)
        assertEquals(3, standard.denominator)

        val square = DisplaySurfaceBinder.clampPipAspectRatio(720, 720)
        assertEquals(1.0, square.toDouble(), 0.0001)

        val invalid = DisplaySurfaceBinder.clampPipAspectRatio(0, -10)
        assertEquals(16, invalid.numerator)
        assertEquals(9, invalid.denominator)
    }

    @Test
    fun screenSizePresetsAreValidAlignedAndCoverEdgeAspectRatios() {
        val context = RuntimeEnvironment.getApplication()
        val entries = context.resources.getStringArray(R.array.screen_size_entries).toList()
        assertEquals("Custom", entries.first())

        val normalized = entries.drop(1).map { normalizeResolution(it) }
        assertEquals("No duplicate resolution presets", normalized.size, normalized.distinct().size)

        for (res in normalized) {
            val parts = res.split('x')
            assertEquals("Valid WxH format: $res", 2, parts.size)
            val w = parts[0].toInt()
            val h = parts[1].toInt()
            assertTrue("Width >= 320: $res", w >= 320)
            assertTrue("Height >= 240: $res", h >= 240)
            assertEquals("Width divisible by 2: $res", 0, w % 2)
            assertEquals("Height divisible by 2: $res", 0, h % 2)
        }

        // Verify key edge-device aspect ratios are present
        val expected = listOf(
            "720x720",    // 1:1 retro square
            "960x960",    // 1:1 high-res square
            "1080x720",   // 3:2 handheld/tablet
            "1200x1080",  // 10:9 unfolded foldable
            "1280x800",   // 16:10 Steam Deck / tablet
            "1440x960",   // 3:2 high-res
            "1680x720",   // 21:9 Xperia / ultra-wide
            "1920x864",   // 20:9 high-res flagship
            "1920x1200"   // 16:10 high-res tablet
        )
        for (item in expected) {
            assertTrue("Expected edge resolution preset $item", item in normalized)
        }
    }

    @Test
    fun losslessScalingClearDeletesAllCacheAndPendingFiles() {
        val context = RuntimeEnvironment.getApplication()
        val store = LosslessScaling.getStoreDir(context).apply { mkdirs() }
        val fp32 = LosslessScaling.getCacheFile(context, false).apply { writeText("fp32") }
        val fp16 = LosslessScaling.getCacheFile(context, true).apply { writeText("fp16") }
        val pending32 = File(store, "shaders-fp32.cache.pending").apply { writeText("p32") }
        val pending16 = File(store, "shaders-fp16.cache.pending").apply { writeText("p16") }

        LosslessScaling.clear(context)

        assertFalse(fp32.exists())
        assertFalse(fp16.exists())
        assertFalse(pending32.exists())
        assertFalse(pending16.exists())
    }
}

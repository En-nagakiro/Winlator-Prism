package com.winlator.cmod.ui.report

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PrismPerformanceReportTest {

    private fun sampleReport(points: List<PrismTelemetryPoint> = defaultPoints()): PrismReportSnapshot =
        PrismReportSnapshot(
            gameTitle = "Hollow Knight",
            deviceModel = "Snapdragon 8 Gen 2",
            gpuName = "Adreno 740",
            backendLine = "X++ · Turnip 27.0 · Proton 11 · WFG 2x",
            screenSize = "1280×720",
            runtimeTitle = "Proton 11",
            timestampMs = 1_760_000_000_000L,
            durationSec = 2520,
            hasFrameGen = true,
            frameGenEngine = "WFG",
            frameGenMultiplier = 2,
            avgNativeFps = 59.4f,
            avgOutputFps = 118.8f,
            onePctLowNative = 54.2f,
            onePctLowOutput = 108.4f,
            avgPowerW = 4.8f,
            peakTempC = 40.5f,
            points = points,
            configCode = "PRISM1:sample"
        )

    private fun defaultPoints(): List<PrismTelemetryPoint> = listOf(
        PrismTelemetryPoint(10, 58f, 116f, 4.7f, 38.0f, true),
        PrismTelemetryPoint(600, 60f, 120f, 4.9f, 39.5f, true),
        PrismTelemetryPoint(1260, 59f, 118f, 4.8f, 40.2f, true),
        PrismTelemetryPoint(2520, 60f, 120f, 4.8f, 40.5f, true)
    )

    @Test
    fun titaniumAndLegacyReportThemesExposeDistinctPalettes() {
        assertTrue(PrismReportTheme.TITANIUM_DARK.isTitanium)
        assertTrue(PrismReportTheme.TITANIUM_LIGHT.isTitanium)
        assertFalse(PrismReportTheme.PURE_WHITE.isTitanium)
        assertFalse(PrismReportTheme.CHARCOAL_GOLD.isTitanium)

        val tiDark = PrismReportPosterRenderer.paletteFor(PrismReportTheme.TITANIUM_DARK)
        val tiLight = PrismReportPosterRenderer.paletteFor(PrismReportTheme.TITANIUM_LIGHT)
        val white = PrismReportPosterRenderer.paletteFor(PrismReportTheme.PURE_WHITE)
        val charcoal = PrismReportPosterRenderer.paletteFor(PrismReportTheme.CHARCOAL_GOLD)

        assertTrue(tiDark.isDark)
        assertTrue(tiDark.useSpectralCurve)
        assertEquals(0xFF000000.toInt(), tiDark.bg)
        assertEquals(0xFF141416.toInt(), tiDark.surface)

        assertFalse(tiLight.isDark)
        assertTrue(tiLight.useSpectralCurve)
        assertEquals(0xFFF5F5F7.toInt(), tiLight.bg)
        assertEquals(0xFFFFFFFF.toInt(), tiLight.surface)

        assertFalse(white.isDark)
        assertFalse(white.useSpectralCurve)
        assertTrue(charcoal.isDark)
        assertFalse(charcoal.useSpectralCurve)
    }

    @Test
    fun renderStyleBExportsTitaniumBentoPostersWithAndWithoutScreenshot() {
        val context = RuntimeEnvironment.getApplication()
        val report = sampleReport()
        val shot = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(42, 64, 96))
        }
        try {
            // Default theme is TITANIUM_DARK
            val defaultPoster = PrismReportPosterRenderer.renderStyleB(context, report, null, showFrameGen = true)
            assertEquals(1080, defaultPoster.width)
            assertEquals(1380, defaultPoster.height)
            assertEquals(
                PrismReportPosterRenderer.paletteFor(PrismReportTheme.TITANIUM_DARK).bg,
                defaultPoster.getPixel(4, 4)
            )
            defaultPoster.recycle()

            for (theme in PrismReportTheme.entries) {
                val pal = PrismReportPosterRenderer.paletteFor(theme)
                val noShot = PrismReportPosterRenderer.renderStyleB(context, report, null, showFrameGen = false, theme = theme)
                assertEquals(1080, noShot.width)
                assertEquals(1380, noShot.height)
                assertEquals(pal.bg, noShot.getPixel(4, 4))
                noShot.recycle()

                val withShot = PrismReportPosterRenderer.renderStyleB(context, report, shot, showFrameGen = true, theme = theme)
                assertEquals(1080, withShot.width)
                assertEquals(1380, withShot.height)
                assertEquals(pal.bg, withShot.getPixel(4, 4))
                withShot.recycle()
            }
        } finally {
            shot.recycle()
        }
    }

    @Test
    fun renderStyleBHandlesSparseAndEmptyTelemetrySafely() {
        val context = RuntimeEnvironment.getApplication()
        val emptyReport = sampleReport(points = emptyList()).copy(gpuName = "", runtimeTitle = "", hasFrameGen = false)
        val singlePointReport = sampleReport(points = listOf(PrismTelemetryPoint(5, 60f, 60f, 0f, 0f, false)))

        val bmpEmpty = PrismReportPosterRenderer.renderStyleB(
            context, emptyReport, null, showFrameGen = false, theme = PrismReportTheme.TITANIUM_DARK
        )
        assertEquals(1080, bmpEmpty.width)
        assertEquals(1380, bmpEmpty.height)
        bmpEmpty.recycle()

        val bmpSingle = PrismReportPosterRenderer.renderStyleB(
            context, singlePointReport, null, showFrameGen = true, theme = PrismReportTheme.TITANIUM_LIGHT
        )
        assertEquals(1080, bmpSingle.width)
        assertEquals(1380, bmpSingle.height)
        bmpSingle.recycle()
    }
}

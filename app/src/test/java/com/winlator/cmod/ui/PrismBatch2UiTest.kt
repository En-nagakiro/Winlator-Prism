package com.winlator.cmod.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.KeyEvent
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import com.winlator.cmod.R
import com.winlator.cmod.core.PreloaderDialog
import com.winlator.cmod.ui.library.ConsoleGamepadAction
import com.winlator.cmod.ui.library.LibraryImageCache
import com.winlator.cmod.ui.library.LibraryItem
import com.winlator.cmod.ui.library.ambientGlowAlpha
import com.winlator.cmod.ui.library.formatCompactScreenSize
import com.winlator.cmod.ui.library.resolveConsoleGamepadAction
import com.winlator.cmod.ui.report.PrismGameFpsStore
import com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot
import com.winlator.cmod.ui.report.PrismReportPosterRenderer
import com.winlator.cmod.ui.report.PrismReportSnapshot
import com.winlator.cmod.ui.report.PrismReportTheme
import com.winlator.cmod.ui.report.PrismSessionRecorder
import com.winlator.cmod.ui.report.PrismTelemetryPoint
import com.winlator.cmod.widget.PrismTouchAssistPill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PrismBatch2UiTest {

    @Test
    fun dominantColorExtractsCleanMutedHueAndCachesByKey() {
        LibraryImageCache.clearDominantColorCacheForTest()

        // Vivid red bitmap should extract a muted red-family accent (R > G && R > B) and stay within HSV envelope
        val redBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        redBmp.eraseColor(Color.rgb(220, 32, 32))
        val redAccent = LibraryImageCache.dominantColorFor("test-red", redBmp)
        assertEquals(0xFF, Color.alpha(redAccent))
        assertTrue("Expected red channel dominant, got ${Integer.toHexString(redAccent)}", Color.red(redAccent) > Color.green(redAccent))
        assertTrue(Color.red(redAccent) > Color.blue(redAccent))

        // Cached key returns identical color even if null bitmap passed next
        assertEquals(redAccent, LibraryImageCache.dominantColorFor("test-red", null))

        // Vivid cyan/teal bitmap extracts blue/green dominant muted accent
        val tealPixels = IntArray(32 * 32) { Color.rgb(20, 185, 210) }
        val tealAccent = LibraryImageCache.extractDominantColorFromPixels(tealPixels, "teal-seed")
        assertTrue(Color.blue(tealAccent) > Color.red(tealAccent))
        assertTrue(Color.green(tealAccent) > Color.red(tealAccent))

        // Pure black / white / transparent pixels fall back deterministically to curated Atelier accent
        val emptyOrMono = IntArray(64) { idx ->
            when (idx % 3) {
                0 -> Color.TRANSPARENT
                1 -> Color.BLACK
                else -> Color.WHITE
            }
        }
        val fallback1 = LibraryImageCache.extractDominantColorFromPixels(emptyOrMono, "Hollow Knight")
        val fallback2 = LibraryImageCache.extractDominantColorFromPixels(emptyOrMono, "Hollow Knight")
        assertEquals(fallback1, fallback2)
        assertEquals(0xFF, Color.alpha(fallback1))

        // Empty array and null bitmap never crash
        assertEquals(LibraryImageCache.DEFAULT_DOMINANT_ACCENT, LibraryImageCache.extractDominantColorFromPixels(IntArray(0), null))
        assertEquals(LibraryImageCache.DEFAULT_DOMINANT_ACCENT, LibraryImageCache.dominantColorFor(null, null))
        redBmp.recycle()
    }

    @Test
    fun perGameAvgFpsStorePersistsNormalizesAndEnforces200EntryCap() {
        val tempDir = Files.createTempDirectory("prism-fps-store-test").toFile()
        try {
            val storeFile = File(tempDir, PrismGameFpsStore.FILE_NAME)

            // Rejects blank titles, non-finite, and sub-threshold FPS (< 1.5)
            assertEquals(0, PrismGameFpsStore.recordToFile(storeFile, "   ", 60f))
            assertEquals(0, PrismGameFpsStore.recordToFile(storeFile, "Celeste", 0.9f))
            assertEquals(0, PrismGameFpsStore.recordToFile(storeFile, "Celeste", Float.NaN))
            assertFalse(storeFile.exists())

            // Trims key and rounds FPS cleanly
            assertEquals(60, PrismGameFpsStore.recordToFile(storeFile, "  Celeste  ", 59.6f, nowMs = 1000L))
            assertEquals(120, PrismGameFpsStore.recordToFile(storeFile, "Hades", 119.8f, nowMs = 2000L))
            val loaded = PrismGameFpsStore.loadFromFile(storeFile)
            assertEquals(60, loaded["Celeste"])
            assertEquals(120, loaded["Hades"])

            // Updating an existing title replaces its FPS cleanly
            assertEquals(90, PrismGameFpsStore.recordToFile(storeFile, "Celeste", 90.2f, nowMs = 3000L))
            assertEquals(90, PrismGameFpsStore.loadFromFile(storeFile)["Celeste"])

            // Enforce cap: inserting 210 entries into a fresh file keeps exactly the 200 newest
            val cappedFile = File(tempDir, "capped_fps.json")
            for (i in 1..210) {
                PrismGameFpsStore.recordToFile(
                    file = cappedFile,
                    gameTitle = "Game-$i",
                    avgFps = 30f + (i % 60),
                    nowMs = i * 1000L,
                    maxEntries = PrismGameFpsStore.MAX_ENTRIES
                )
            }
            val capped = PrismGameFpsStore.loadFromFile(cappedFile)
            assertEquals(PrismGameFpsStore.MAX_ENTRIES, capped.size)
            assertNull("Oldest entries should be evicted", capped["Game-1"])
            assertNull(capped["Game-10"])
            assertTrue("Newest entries should be retained", capped.containsKey("Game-11"))
            assertTrue(capped.containsKey("Game-210"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun sessionRecorderReturns15sSlidingWindowAndSavesShortSessionAvgFps() {
        val context = RuntimeEnvironment.getApplication()
        PrismGameFpsStore.clearCacheForTest()

        val recorder = PrismSessionRecorder(
            context = context,
            gameTitle = "Persona 4 Golden",
            screenSize = "1280x720",
            runtimeTitle = "Proton 11",
            backendTag = "X++",
            configCode = "PRISM1:test",
            configuredFgEngine = "wfg",
            configuredFgMultiplier = 2
        )

        // Empty state snapshot is safe
        val emptySnap = recorder.snapshotRecentTelemetry(15)
        assertFalse(emptySnap.hasSamples)
        assertTrue(emptySnap.recentOutputFps.isEmpty())
        assertEquals("-- FPS", formatCockpitFpsHeadline(emptySnap))
        assertEquals("-- W · --°C", formatCockpitPowerTemp(emptySnap))

        // Feed 25 1Hz samples via recordFromHud (advancing Robolectric SystemClock by 1s per tick)
        for (sec in 1..25) {
            SystemClock.sleep(1000L)
            val nativeFps = 30f + (sec % 10)
            val outputFps = nativeFps * 2f
            recorder.recordFromHud(
                nativeFps = nativeFps,
                outputFps = outputFps,
                onePctLow = nativeFps - 4f,
                powerW = 4.5f,
                tempC = 39.2f,
                fgActive = true,
                fgTag = "WFG",
                gpuName = "Adreno 740",
                rendererName = "Turnip"
            )
        }

        val window15 = recorder.snapshotRecentTelemetry(15)
        assertTrue(window15.hasSamples)
        assertEquals(15, window15.recentOutputFps.size)
        assertEquals(15, window15.recentNativeFps.size)
        assertTrue(window15.fgActive)
        assertEquals("WFG", window15.fgEngine)
        assertEquals(2, window15.fgMultiplier)
        // Last sample was sec = 25 -> native = 35, output = 70
        assertEquals(70f, window15.currentOutputFps, 0.01f)
        assertEquals(35f, window15.currentNativeFps, 0.01f)
        assertEquals("70 FPS", formatCockpitFpsHeadline(window15))
        assertEquals("4.5 W · 39°C", formatCockpitPowerTemp(window15))

        // Even though session duration (25s) < 120s full report threshold, saveIfQualified MUST persist per-game avg FPS!
        recorder.saveIfQualified(null)
        val recordedAvg = PrismGameFpsStore.getAvgFps(context, "Persona 4 Golden")
        assertTrue("Expected persisted avg FPS > 50, got $recordedAvg", recordedAvg in 60..80)
    }

    @Test
    fun performanceReportDualThemePalettesAndV2MetadataRenderCleanly() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals("v6.0.1", PrismReportPosterRenderer.editionBadgeText())
        assertTrue(PrismReportPosterRenderer.editionTitleText().contains("Winlator Prism"))
        assertTrue(PrismReportPosterRenderer.editionTitleText().contains("Caustic"))

        val whitePal = PrismReportPosterRenderer.paletteFor(PrismReportTheme.PURE_WHITE)
        val darkPal = PrismReportPosterRenderer.paletteFor(PrismReportTheme.CHARCOAL_GOLD)

        assertFalse(whitePal.isDark)
        assertTrue(darkPal.isDark)
        assertEquals(0xFFFFFFFF.toInt(), whitePal.bg)
        assertEquals(0xFF141310.toInt(), darkPal.bg)
        // Neither theme uses the old clashing glacier blue #2563EB
        assertNotEquals(0xFF2563EB.toInt(), whitePal.accent)
        assertNotEquals(0xFF2563EB.toInt(), darkPal.accent)
        assertEquals(0xFF8C6D46.toInt(), whitePal.accent)
        assertEquals(0xFFD4BA8B.toInt(), darkPal.accent)

        val sampleReport = PrismReportSnapshot(
            gameTitle = "Hollow Knight",
            deviceModel = "Test Phone",
            gpuName = "Adreno 740",
            backendLine = "X++ · Turnip · Proton 11 · WFG 2x",
            screenSize = "1280×720",
            runtimeTitle = "Proton 11",
            timestampMs = 1_760_000_000_000L,
            durationSec = 300,
            hasFrameGen = true,
            frameGenEngine = "WFG",
            frameGenMultiplier = 2,
            avgNativeFps = 60f,
            avgOutputFps = 120f,
            onePctLowNative = 54f,
            onePctLowOutput = 108f,
            avgPowerW = 5.2f,
            peakTempC = 41.0f,
            points = listOf(
                PrismTelemetryPoint(10, 58f, 116f, 5.1f, 38f, true),
                PrismTelemetryPoint(150, 60f, 120f, 5.2f, 40f, true),
                PrismTelemetryPoint(300, 61f, 120f, 5.3f, 41f, true)
            ),
            configCode = "PRISM1:sample"
        )

        val whitePoster = PrismReportPosterRenderer.renderStyleB(
            context, sampleReport, null, showFrameGen = true, theme = PrismReportTheme.PURE_WHITE
        )
        val darkPoster = PrismReportPosterRenderer.renderStyleB(
            context, sampleReport, null, showFrameGen = true, theme = PrismReportTheme.CHARCOAL_GOLD
        )
        assertEquals(1080, whitePoster.width)
        assertEquals(1380, whitePoster.height)
        assertEquals(1080, darkPoster.width)
        assertEquals(1380, darkPoster.height)
        assertEquals(whitePal.bg, whitePoster.getPixel(4, 4))
        assertEquals(darkPal.bg, darkPoster.getPixel(4, 4))
        whitePoster.recycle()
        darkPoster.recycle()
    }

    @Test
    fun modernSidebarTelemetryFormattingHandlesAllEdgeCases() {
        val nativeOnly = PrismLiveTelemetrySnapshot(
            recentOutputFps = listOf(59.4f, 60.1f),
            recentNativeFps = listOf(59.4f, 60.1f),
            currentOutputFps = 60.1f,
            currentNativeFps = 60.1f,
            powerW = 0f,
            tempC = 42.6f,
            fgActive = false
        )
        assertEquals("60 FPS", formatCockpitFpsHeadline(nativeOnly))
        assertEquals("-- W · 43°C", formatCockpitPowerTemp(nativeOnly))

        val fgBoosted = PrismLiveTelemetrySnapshot(
            recentOutputFps = listOf(118f, 120f),
            recentNativeFps = listOf(59f, 60f),
            currentOutputFps = 120f,
            currentNativeFps = 60f,
            powerW = 6.36f,
            tempC = 10f, // below valid sensor floor 15°C -> masked
            fgActive = true,
            fgEngine = "WFG",
            fgMultiplier = 2
        )
        assertEquals("120 FPS", formatCockpitFpsHeadline(fgBoosted))
        assertEquals("6.4 W · --°C", formatCockpitPowerTemp(fgBoosted))
    }

    @Test
    fun preloaderStageMappingAndControllerProgressionAreMonotonicAndBounded() {
        assertEquals(PreloaderDialog.STAGE_PREPARE_ENV, PrismLaunchStages.clamp(-5))
        assertEquals(PreloaderDialog.STAGE_PREPARE_ENV, PrismLaunchStages.clamp(0))
        assertEquals(PreloaderDialog.STAGE_LOAD_DRIVER, PrismLaunchStages.clamp(1))
        assertEquals(PreloaderDialog.STAGE_START_WINDOW, PrismLaunchStages.clamp(2))
        assertEquals(PreloaderDialog.STAGE_START_WINDOW, PrismLaunchStages.clamp(99))

        assertEquals(R.string.prism_launch_stage_env, PrismLaunchStages.labelRes(0))
        assertEquals(R.string.prism_launch_stage_driver, PrismLaunchStages.labelRes(1))
        assertEquals(R.string.prism_launch_stage_window, PrismLaunchStages.labelRes(2))
        assertEquals(R.string.prism_launch_stage_window, PrismLaunchStages.labelRes(2, isGameLaunch = true))
        assertEquals(R.string.prism_launch_stage_desktop, PrismLaunchStages.labelRes(2, isGameLaunch = false))
        assertEquals(R.string.prism_launch_slow_title, PrismLaunchStages.slowTitleRes(isGameLaunch = true))
        assertEquals(R.string.prism_launch_slow_title_container, PrismLaunchStages.slowTitleRes(isGameLaunch = false))

        assertTrue(PrismLaunchStages.progressFraction(0) < PrismLaunchStages.progressFraction(1))
        assertTrue(PrismLaunchStages.progressFraction(1) < PrismLaunchStages.progressFraction(2))

        val controller = PrismLaunchCurtainController("Elden Ring")
        assertEquals(0, controller.stage.intValue)
        controller.setStage(PreloaderDialog.STAGE_LOAD_DRIVER)
        assertEquals(1, controller.stage.intValue)
        // Out-of-order lower stage must not regress progress backwards
        controller.setStage(PreloaderDialog.STAGE_PREPARE_ENV)
        assertEquals(1, controller.stage.intValue)
        controller.setStage(PreloaderDialog.STAGE_START_WINDOW)
        assertEquals(2, controller.stage.intValue)
    }

    @Test
    fun consoleLibraryHelpersAndGamepadNavigationBehaveSafely() {
        // Light Ivory glow alpha strictly inside 0.08..0.11; Dark Charcoal inside 0.20..0.25
        val lightAlpha = ambientGlowAlpha(isLightTheme = true)
        val darkAlpha = ambientGlowAlpha(isLightTheme = false)
        assertTrue("Light glow $lightAlpha out of 0.08..0.11", lightAlpha in 0.08f..0.11f)
        assertTrue("Dark glow $darkAlpha out of 0.20..0.25", darkAlpha in 0.20f..0.25f)

        assertEquals("720p", formatCompactScreenSize("1280x720"))
        assertEquals("1080p", formatCompactScreenSize("1920x1080"))
        assertEquals("1280×800", formatCompactScreenSize("1280x800"))
        assertEquals("", formatCompactScreenSize("  "))

        // LibraryItem backward-compatible constructor defaults
        val item = LibraryItem("1", "/a.desktop", "Game", "Proton 11", null, null, null, null, false, 0L)
        assertEquals("", item.screenSize)
        assertEquals("", item.frameGenBadge)
        assertEquals("", item.controlBadge)
        assertEquals(0, item.lastAvgFps)

        // Gamepad navigation boundaries
        assertNull(resolveConsoleGamepadAction(KeyEvent.KEYCODE_DPAD_LEFT, 0, 0))
        assertNull(resolveConsoleGamepadAction(KeyEvent.KEYCODE_DPAD_LEFT, 0, 3))
        assertEquals(ConsoleGamepadAction.SelectIndex(1), resolveConsoleGamepadAction(KeyEvent.KEYCODE_DPAD_RIGHT, 0, 3))
        assertNull(resolveConsoleGamepadAction(KeyEvent.KEYCODE_DPAD_RIGHT, 2, 3))
        assertEquals(ConsoleGamepadAction.SelectIndex(1), resolveConsoleGamepadAction(KeyEvent.KEYCODE_DPAD_LEFT, 2, 3))
        assertEquals(ConsoleGamepadAction.LaunchSelected, resolveConsoleGamepadAction(KeyEvent.KEYCODE_BUTTON_A, 1, 3))
        assertEquals(ConsoleGamepadAction.LaunchSelected, resolveConsoleGamepadAction(KeyEvent.KEYCODE_ENTER, 1, 3))
        assertEquals(ConsoleGamepadAction.OpenDetails, resolveConsoleGamepadAction(KeyEvent.KEYCODE_BUTTON_X, 1, 3))
        assertEquals(
            ConsoleGamepadAction.SwitchMainTab(R.id.main_menu_containers),
            resolveConsoleGamepadAction(KeyEvent.KEYCODE_BUTTON_R1, 1, 3, R.id.main_menu_shortcuts)
        )
        assertEquals(
            ConsoleGamepadAction.SwitchMainTab(R.id.main_menu_settings),
            resolveConsoleGamepadAction(KeyEvent.KEYCODE_BUTTON_L1, 1, 3, R.id.main_menu_shortcuts)
        )

        // Magnetic pill edge-snap math
        assertEquals(8f, PrismTouchAssistPill.computeMagneticSnapX(100f, 50f, 1000f, 8f), 0.01f)
        assertEquals(942f, PrismTouchAssistPill.computeMagneticSnapX(600f, 50f, 1000f, 8f), 0.01f)
        assertEquals(8f, PrismTouchAssistPill.computeMagneticSnapX(0f, 50f, 0f, 8f), 0.01f)
    }

    @Test(timeout = 15_000L)
    fun preloaderDialogShowStartingUpBindsDialogTreeOwnersAndPreservesPreShowStage() {
        val controller = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup()
        val activity = controller.get()
        val preloader = PreloaderDialog(activity)
        try {
            // Setting a stage prior to show(starting_up) must not be wiped out by internal show() reset.
            preloader.setStage(PreloaderDialog.STAGE_LOAD_DRIVER)
            preloader.show(R.string.starting_up)
            // Execute bounded looper tasks so Compose attaches and composes without draining infinite pulse animation frames.
            repeat(6) { org.robolectric.shadows.ShadowLooper.shadowMainLooper().runOneTask() }
            assertTrue("PreloaderDialog should be showing after show(starting_up)", preloader.isShowing())

            val dialogField = PreloaderDialog::class.java.getDeclaredField("dialog").apply { isAccessible = true }
            val dialog = dialogField.get(preloader) as android.app.Dialog
            val preloaderRoot = dialog.findViewById<android.view.View>(R.id.PreloaderRoot)
            val decorView = dialog.window!!.decorView
            assertTrue(
                "PreloaderRoot (window contentChild) MUST have a ViewTreeLifecycleOwner so Compose WindowRecomposer never crashes on real Android",
                preloaderRoot.findViewTreeLifecycleOwner() != null
            )
            assertTrue(
                "DecorView MUST have a ViewTreeSavedStateRegistryOwner for Compose WindowRecomposer",
                decorView.findViewTreeSavedStateRegistryOwner() != null
            )

            val curtainField = PreloaderDialog::class.java.getDeclaredField("launchCurtainView").apply { isAccessible = true }
            val curtainView = curtainField.get(preloader) as androidx.compose.ui.platform.ComposeView
            assertTrue("Compose Launch Curtain must successfully compose without throwing", curtainView.hasComposition)

            val ctrlField = PreloaderDialog::class.java.getDeclaredField("launchCurtainController").apply { isAccessible = true }
            val curtainCtrl = ctrlField.get(preloader) as PrismLaunchCurtainController
            assertEquals(PreloaderDialog.STAGE_LOAD_DRIVER, curtainCtrl.stage.intValue)
            assertFalse("Container-only launch without shortcut intent extras must mark isGameLaunch=false", curtainCtrl.isGameLaunch)

            preloader.setStage(PreloaderDialog.STAGE_START_WINDOW)
            repeat(4) { org.robolectric.shadows.ShadowLooper.shadowMainLooper().runOneTask() }
            assertEquals(PreloaderDialog.STAGE_START_WINDOW, curtainCtrl.stage.intValue)
        } finally {
            preloader.close()
            controller.destroy()
        }
    }

    @Test
    fun wordmarkEditionLabelFormatsCausticVersionAndLite() {
        assertEquals("6.0 Caustic", formatWordmarkEditionLabel("6.0.0-caustic", isLite = false))
        assertEquals("6.0.1 Caustic", formatWordmarkEditionLabel("6.0.1-caustic", isLite = false))
        assertEquals("6.1.0", formatWordmarkEditionLabel("6.1.0", isLite = false))
        assertEquals("Lite", formatWordmarkEditionLabel("6.0.0-caustic", isLite = true))
        assertEquals("Caustic", formatWordmarkEditionLabel("", isLite = false))
    }

    @Test(timeout = 15_000L)
    fun preloaderDialogShortcutIntentMarksGameLaunchTrue() {
        val intent = android.content.Intent().apply {
            putExtra("container_id", 1)
            putExtra("shortcut_path", "/data/user/0/com.winlator.prism/files/Container-1/Desktop/Game.desktop")
            putExtra("shortcut_name", "Game")
        }
        val controller = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java, intent).setup()
        val activity = controller.get()
        val preloader = PreloaderDialog(activity)
        try {
            preloader.show(R.string.starting_up)
            repeat(6) { org.robolectric.shadows.ShadowLooper.shadowMainLooper().runOneTask() }
            val ctrlField = PreloaderDialog::class.java.getDeclaredField("launchCurtainController").apply { isAccessible = true }
            val curtainCtrl = ctrlField.get(preloader) as PrismLaunchCurtainController
            assertTrue("Shortcut intent must mark isGameLaunch=true", curtainCtrl.isGameLaunch)
        } finally {
            preloader.close()
            controller.destroy()
        }
    }

    @Test
    fun wideSteamBannerThumbnailRecognizedAsRealPosterArtwork() {
        // 1920x620 Steam library hero downsampled to <=512px max dimension becomes 480x155
        val bannerThumb = Bitmap.createBitmap(480, 155, Bitmap.Config.ARGB_8888)
        val tinyExeIcon = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val mediumExeIcon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            assertTrue(
                "480x155 wide Steam banner thumbnail should be recognized as real poster artwork",
                com.winlator.cmod.ui.library.isHighResPosterBitmap(bannerThumb)
            )
            assertFalse(
                "32x32 .exe icon must NOT be treated as full-bleed poster artwork",
                com.winlator.cmod.ui.library.isHighResPosterBitmap(tinyExeIcon)
            )
            assertFalse(
                "64x64 .exe icon must NOT be treated as full-bleed poster artwork",
                com.winlator.cmod.ui.library.isHighResPosterBitmap(mediumExeIcon)
            )
        } finally {
            bannerThumb.recycle()
            tinyExeIcon.recycle()
            mediumExeIcon.recycle()
        }
    }

    @Test
    fun notifyArtworkChangedInvalidatesDominantColorCache() {
        LibraryImageCache.clearDominantColorCacheForTest()
        val red = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(220, 30, 30)) }
        val blue = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(30, 60, 225)) }
        try {
            val key = "hero:game1:/sdcard/Winlator/icons/game1.user.png"
            val first = LibraryImageCache.dominantColorFor(key, red)
            assertTrue(Color.red(first) > Color.blue(first))

            LibraryImageCache.notifyArtworkChanged()

            val second = LibraryImageCache.dominantColorFor(key, blue)
            assertTrue(
                "After notifyArtworkChanged(), dominantColorFor must recompute from updated artwork instead of returning stale red",
                Color.blue(second) > Color.red(second)
            )
        } finally {
            red.recycle()
            blue.recycle()
        }
    }

    @Test
    fun touchAssistPillSupportsAsymmetricCutoutMarginsAndDrawsMicroIconsCleanly() {
        // Left cutout (48px) vs right margin (8px) on a 1000px landscape viewport
        assertEquals(48f, PrismTouchAssistPill.computeMagneticSnapX(120f, 52f, 1000f, 48f, 8f), 0.01f)
        assertEquals(940f, PrismTouchAssistPill.computeMagneticSnapX(650f, 52f, 1000f, 48f, 8f), 0.01f)

        val context = RuntimeEnvironment.getApplication()
        val pill = PrismTouchAssistPill(context, null) {}
        val widthSpec = android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.AT_MOST)
        val heightSpec = android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.AT_MOST)
        pill.measure(widthSpec, heightSpec)
        assertTrue(pill.measuredWidth > 0)
        assertTrue(pill.measuredHeight > 0)
        pill.layout(0, 0, pill.measuredWidth, pill.measuredHeight)
        val bmp = Bitmap.createBitmap(pill.measuredWidth.coerceAtLeast(1), pill.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        try {
            pill.draw(android.graphics.Canvas(bmp))
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun touchAssistPillPlacesRightClickModeDirectlyBelowRightClickAndTogglesCleanly() {
        val context = RuntimeEnvironment.getApplication()
        val callbacks = ArrayList<Boolean>()
        val pill = PrismTouchAssistPill(context, null, {}, { callbacks.add(it) })

        val containerField = PrismTouchAssistPill::class.java.getDeclaredField("buttonsContainer").apply { isAccessible = true }
        val rClickField = PrismTouchAssistPill::class.java.getDeclaredField("rightClickBtn").apply { isAccessible = true }
        val rModeField = PrismTouchAssistPill::class.java.getDeclaredField("rightClickModeBtn").apply { isAccessible = true }
        val buttonsContainer = containerField.get(pill) as android.widget.LinearLayout
        val rClickBtn = rClickField.get(pill) as android.view.View
        val rModeBtn = rModeField.get(pill) as android.view.View

        val rClickIndex = buttonsContainer.indexOfChild(rClickBtn)
        val rModeIndex = buttonsContainer.indexOfChild(rModeBtn)
        assertTrue("rightClickBtn must be inside buttonsContainer", rClickIndex >= 0)
        // Divider occupies index rClickIndex + 1, so rightClickModeBtn is immediately below at rClickIndex + 2
        assertEquals("rightClickModeBtn must sit directly below rightClickBtn", rClickIndex + 2, rModeIndex)

        assertFalse(pill.isRightClickMode)
        rModeBtn.performClick()
        assertTrue(pill.isRightClickMode)
        assertEquals(listOf(true), callbacks)

        // Draw active state to verify toggle glyph renders without error
        val spec = android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.AT_MOST)
        pill.measure(spec, spec)
        pill.layout(0, 0, pill.measuredWidth, pill.measuredHeight)
        val bmp = Bitmap.createBitmap(pill.measuredWidth.coerceAtLeast(1), pill.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        try {
            pill.draw(android.graphics.Canvas(bmp))
        } finally {
            bmp.recycle()
        }

        // syncRightClickModeVisual updates UI without triggering callback loop
        pill.syncRightClickModeVisual(false)
        assertFalse(pill.isRightClickMode)
        assertEquals(listOf(true), callbacks)

        // releaseHeldKeys resets latched right-click mode and notifies listener
        pill.setRightClickMode(true)
        assertEquals(listOf(true, true), callbacks)
        pill.releaseHeldKeys()
        assertFalse(pill.isRightClickMode)
        assertEquals(listOf(true, true, false), callbacks)
    }
}

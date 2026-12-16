package com.winlator.cmod.ui

import com.winlator.cmod.R
import com.winlator.cmod.ui.settings.StartPageSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrismSupportNoticeAndStartPageTest {

    @Test
    fun startPageSettings_resolvesAutoShortcutsAndContainers() {
        assertEquals(StartPageSettings.MODE_AUTO, StartPageSettings.normalize(null))
        assertEquals(StartPageSettings.MODE_AUTO, StartPageSettings.normalize("unexpected"))
        assertEquals(StartPageSettings.MODE_SHORTCUTS, StartPageSettings.normalize("shortcuts"))
        assertEquals(StartPageSettings.MODE_CONTAINERS, StartPageSettings.normalize("containers"))

        assertEquals(R.id.main_menu_shortcuts, StartPageSettings.resolveStartDestination(StartPageSettings.MODE_AUTO, true))
        assertEquals(R.id.main_menu_containers, StartPageSettings.resolveStartDestination(StartPageSettings.MODE_AUTO, false))
        assertEquals(R.id.main_menu_shortcuts, StartPageSettings.resolveStartDestination(StartPageSettings.MODE_SHORTCUTS, false))
        assertEquals(R.id.main_menu_containers, StartPageSettings.resolveStartDestination(StartPageSettings.MODE_CONTAINERS, true))
    }

    @Test
    fun supportNotice_launchTriggerHonorsSuppressionAndContextGuards() {
        assertTrue(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = false,
                isFreshCreate = true,
                editInputControls = false,
                selectedMenuItemId = 0,
                bigPictureMode = false,
                installingImageFs = false
            )
        )
        assertFalse(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = true,
                isFreshCreate = true,
                editInputControls = false,
                selectedMenuItemId = 0,
                bigPictureMode = false,
                installingImageFs = false
            )
        )
        assertFalse(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = false,
                isFreshCreate = false,
                editInputControls = false,
                selectedMenuItemId = 0,
                bigPictureMode = false,
                installingImageFs = false
            )
        )
        assertFalse(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = false,
                isFreshCreate = true,
                editInputControls = true,
                selectedMenuItemId = 0,
                bigPictureMode = false,
                installingImageFs = false
            )
        )
        assertFalse(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = false,
                isFreshCreate = true,
                editInputControls = false,
                selectedMenuItemId = R.id.main_menu_settings,
                bigPictureMode = false,
                installingImageFs = false
            )
        )
        assertFalse(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = false,
                isFreshCreate = true,
                editInputControls = false,
                selectedMenuItemId = 0,
                bigPictureMode = true,
                installingImageFs = false
            )
        )
        assertFalse(
            PrismSupportNoticeDialog.shouldShowOnLaunch(
                suppressed = false,
                isFreshCreate = true,
                editInputControls = false,
                selectedMenuItemId = 0,
                bigPictureMode = false,
                installingImageFs = true
            )
        )
    }

    @Test
    fun supportNotice_formatsDeviceDiagnosticsCleanly() {
        val text = PrismSupportNoticeDialog.formatDeviceDiagnostics(
            versionName = "5.0-prism-2.0.2",
            versionCode = 71,
            manufacturer = "Xiaomi",
            model = "Xiaomi 24129PN74C",
            androidRelease = "15",
            sdkInt = 35,
            soc = "SM8750",
            gpuRenderer = "Adreno (TM) 830",
            driverSummary = "Turnip (turnip27.0.0)",
            subreaperActive = true,
            logsPath = "/storage/emulated/0/Winlator/logs"
        )
        assertTrue(text.contains("App: Winlator Prism v5.0-prism-2.0.2 (code 71)"))
        assertTrue(text.contains("Device: Xiaomi 24129PN74C"))
        assertFalse(text.contains("Xiaomi Xiaomi"))
        assertTrue(text.contains("Android: 15 (API 35)"))
        assertTrue(text.contains("SoC: SM8750"))
        assertTrue(text.contains("GPU: Adreno (TM) 830"))
        assertTrue(text.contains("DefaultDriver: Turnip (turnip27.0.0)"))
        assertTrue(text.contains("Subreaper: Active"))
        assertTrue(text.contains("LogsDir: /storage/emulated/0/Winlator/logs"))
    }

    @Test
    fun diagnosticsBuilder_sanitizesSecretsAndIncludesContainerAndGameDetails() {
        val sanitized = PrismDiagnosticsBuilder.sanitizeEnvVars(
            "TU_DEBUG=sysmem STEAM_TOKEN=abc123 ZINK_DESCRIPTORS=lazy API_KEY=xyz PASSWORD=secret"
        )
        assertTrue(sanitized.contains("TU_DEBUG=sysmem"))
        assertTrue(sanitized.contains("ZINK_DESCRIPTORS=lazy"))
        assertTrue(sanitized.contains("STEAM_TOKEN=<redacted>"))
        assertTrue(sanitized.contains("API_KEY=<redacted>"))
        assertTrue(sanitized.contains("PASSWORD=<redacted>"))
        assertFalse(sanitized.contains("abc123"))

        assertEquals("ChronicleOfScarlet.exe", PrismDiagnosticsBuilder.extractExeName("\"D:\\Games\\ChronicleOfScarlet.exe\""))
        assertEquals("san10.exe", PrismDiagnosticsBuilder.extractExeName("/storage/emulated/0/Games/san10.exe"))

        val device = DeviceDiagnosticsSnapshot(
            versionName = "5.0-prism-2.0.2",
            versionCode = 71,
            manufacturer = "Meizu",
            model = "MEIZU 21 Note",
            androidRelease = "14",
            sdkInt = 34,
            soc = "SM8550",
            gpuRenderer = "Adreno (TM) 740",
            driverSummary = "Turnip (turnip27.0.0)",
            subreaperActive = true,
            useDri3 = true,
            disableXinputGlobal = false,
            winlatorLogsEnabled = true,
            wineDebugEnabled = false,
            box64LogsEnabled = false,
            logsPath = "/storage/emulated/0/Winlator/logs",
            recentLogFiles = listOf("game_winlator_2026-12-14.txt (12KB)"),
            installedComponents = listOf("FEXCore: 2612 (built-in)", "DXVK: 2.7.1-arm64ec-gplasync-fix-leegao")
        )
        val container = ContainerDiagnosticsSnapshot(
            id = 1,
            name = "Container-1",
            wineVersion = "proton-11-arm64ec",
            graphicsDriver = "wrapper",
            graphicsDriverConfig = "version=turnip27.0.0",
            dxWrapper = "dxvk",
            dxWrapperConfig = "version=2.7.1-arm64ec-gplasync-fix-leegao",
            emulator = "FEXCore",
            fexCoreVersion = "2612",
            fexCorePreset = "Intermediate",
            box64Version = "0.3.7",
            box64Preset = "Intermediate",
            screenSize = "1280x720",
            displayServer = "X++",
            renderer = "Vulkan",
            presentMode = "fifo",
            fullscreenStretched = false,
            frameGenSummary = "off",
            audioDriver = "alsa",
            lcAll = "zh_CN.UTF-8",
            startupSelection = 1,
            winComponents = "direct3d=1,directsound=1",
            envVars = "ZINK_DESCRIPTORS=lazy"
        )
        val shortcut = ShortcutDiagnosticsSnapshot(
            name = "ChronicleOfScarlet",
            containerId = 1,
            containerName = "Container-1",
            exeName = "ChronicleOfScarlet.exe",
            steamAppId = "",
            graphicsDriver = "wrapper",
            graphicsDriverConfig = "version=turnip27.0.0",
            dxWrapper = "dxvk",
            dxWrapperConfig = "version=2.7.1-arm64ec-gplasync-fix-leegao",
            emulator = "FEXCore",
            fexCoreVersion = "2612",
            fexCorePreset = "Intermediate",
            box64Version = "0.3.7",
            box64Preset = "Intermediate",
            screenSize = "1280x720",
            displayServer = "X++",
            renderer = "Vulkan",
            presentMode = "fifo",
            fullscreenStretched = false,
            frameGenSummary = "off",
            audioDriver = "alsa",
            lcAll = "zh_CN.UTF-8",
            startupSelection = 1,
            disableXinput = false,
            execArgs = "--rendering-driver vulkan",
            winComponents = "direct3d=1,directsound=1",
            envVars = "TU_DEBUG=sysmem AUTH_TOKEN=secret"
        )

        val report = PrismDiagnosticsBuilder.formatReport(
            device = device,
            containers = listOf(container),
            shortcut = shortcut
        )
        assertTrue(report.contains("[Installed Components]"))
        assertTrue(report.contains("FEXCore: 2612 (built-in)"))
        assertTrue(report.contains("[Container #1 · Container-1]"))
        assertTrue(report.contains("Wine: proton-11-arm64ec"))
        assertTrue(report.contains("[Game · ChronicleOfScarlet]"))
        assertTrue(report.contains("TargetExe: ChronicleOfScarlet.exe"))
        assertTrue(report.contains("ExecArgs: --rendering-driver vulkan"))
        assertTrue(report.contains("TU_DEBUG=sysmem AUTH_TOKEN=<redacted>"))
        assertTrue(report.contains("RecentLogs: game_winlator_2026-12-14.txt (12KB)"))
    }

    @Test
    fun aboutDialog_formatsVersionWithoutStaleSuffixAndPointsToPrismReleases() {
        assertEquals("v6.0.0-caustic", PrismAboutDialog.formatVersionLabel("6.0.0-caustic", isLite = false))
        assertEquals("v5.0-prism-2.0.2", PrismAboutDialog.formatVersionLabel("5.0-prism-2.0.2", isLite = false))
        assertEquals("v5.0-prism-2.0.3 · Lite", PrismAboutDialog.formatVersionLabel("v5.0-prism-2.0.3", isLite = true))
        assertEquals("https://github.com/En-nagakiro/Winlator-Prism/releases", PrismAboutDialog.GITHUB_RELEASES_URL)
        assertEquals("https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases", PrismAboutDialog.CNB_RELEASES_URL)
    }

    @Test
    fun sidebarFrameGenTile_usesLsfgLabelForLsfgAndWfgOtherwise() {
        assertEquals(R.string.prism_cockpit_tile_fg_lsfg, resolveFrameGenTileLabelRes("lsfg"))
        assertEquals(R.string.prism_cockpit_tile_fg_lsfg, resolveFrameGenTileLabelRes("LSFG"))
        assertEquals(R.string.prism_cockpit_tile_fg, resolveFrameGenTileLabelRes("wfg"))
        assertEquals(R.string.prism_cockpit_tile_fg, resolveFrameGenTileLabelRes(null))
        assertEquals(R.string.prism_cockpit_tile_fg, resolveFrameGenTileLabelRes(""))
    }
}

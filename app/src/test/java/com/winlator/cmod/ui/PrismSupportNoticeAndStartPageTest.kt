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
        assertEquals("v6.0.1-caustic", PrismAboutDialog.formatVersionLabel("6.0.1-caustic", isLite = false))
        assertEquals("v6.0.2-caustic", PrismAboutDialog.formatVersionLabel("6.0.2-caustic", isLite = false))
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

    @Test
    fun supportNotice_splitsHeadlinesAcrossChineseAndAsciiColons() {
        assertEquals("单个游戏适配" to "自行排查。", splitNoticeLine("单个游戏适配：自行排查。"))
        assertEquals("Per-game tuning" to "self-service.", splitNoticeLine("Per-game tuning: self-service."))
        assertEquals("" to "No colon line", splitNoticeLine("No colon line"))
    }

    @Test
    fun controllerDiagnostics_prioritizesXinputAccessibilityAndDevicePresence() {
        val globalOff = com.winlator.cmod.ui.inputcontrols.PrismControllerDiagnostics.evaluate(
            connectedNames = listOf("Xbox Wireless Controller"),
            accessibilityLabels = listOf("AutoClicker"),
            globalXinputDisabled = true,
            targetXinputDisabled = true
        )
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerHealthLevel.WARNING, globalOff.level)
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerIssueKind.GLOBAL_XINPUT_DISABLED, globalOff.issue)

        val targetOff = com.winlator.cmod.ui.inputcontrols.PrismControllerDiagnostics.evaluate(
            connectedNames = listOf("Xbox Wireless Controller"),
            accessibilityLabels = listOf("AutoClicker"),
            globalXinputDisabled = false,
            targetXinputDisabled = true
        )
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerIssueKind.TARGET_XINPUT_DISABLED, targetOff.issue)

        val a11yConflict = com.winlator.cmod.ui.inputcontrols.PrismControllerDiagnostics.evaluate(
            connectedNames = listOf("Xbox Wireless Controller"),
            accessibilityLabels = listOf("GKD", "GKD"),
            globalXinputDisabled = false,
            targetXinputDisabled = false
        )
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerHealthLevel.WARNING, a11yConflict.level)
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerIssueKind.ACCESSIBILITY_CONFLICT, a11yConflict.issue)
        assertEquals(listOf("GKD"), a11yConflict.accessibilityLabels)

        val noDevice = com.winlator.cmod.ui.inputcontrols.PrismControllerDiagnostics.evaluate(
            connectedNames = emptyList(),
            accessibilityLabels = emptyList(),
            globalXinputDisabled = false,
            targetXinputDisabled = false
        )
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerHealthLevel.NO_CONTROLLER, noDevice.level)
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerIssueKind.NO_DEVICE, noDevice.issue)

        val ready = com.winlator.cmod.ui.inputcontrols.PrismControllerDiagnostics.evaluate(
            connectedNames = listOf("DualSense Wireless Controller"),
            accessibilityLabels = emptyList(),
            globalXinputDisabled = false,
            targetXinputDisabled = false
        )
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerHealthLevel.READY, ready.level)
        assertEquals(com.winlator.cmod.ui.inputcontrols.ControllerIssueKind.NONE, ready.issue)
    }

    @Test
    fun steamDiagnostics_classifiesNetworkAuthDiskCdnAndZeroSpeedStall() {
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.NONE,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify("", stalledZeroSpeed = false)
        )
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.NETWORK_TIMEOUT,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify(null, stalledZeroSpeed = true)
        )
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.NETWORK_TIMEOUT,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify("Connection timed out during TLS handshake")
        )
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.AUTH_OR_GUARD,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify("Login failed: InvalidPassword or Steam Guard expired")
        )
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.DISK_OR_PERMISSION,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify("Download failed: No space left on device (ENOSPC)")
        )
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.REGION_OR_CDN,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify("Download failed: CDN manifest HTTP 503")
        )
        assertEquals(
            com.winlator.cmod.steam.SteamDiagnosticCategory.GENERIC,
            com.winlator.cmod.steam.PrismSteamDiagnostics.classify("Unexpected internal error")
        )
        assertEquals(
            R.string.prism_steam_diag_network,
            com.winlator.cmod.steam.PrismSteamDiagnostics.hintRes(com.winlator.cmod.steam.SteamDiagnosticCategory.NETWORK_TIMEOUT)
        )
    }
}

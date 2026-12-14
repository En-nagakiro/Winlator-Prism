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
        assertTrue(text.contains("Driver: Turnip (turnip27.0.0)"))
        assertTrue(text.contains("Subreaper: Active"))
        assertTrue(text.contains("Logs: /storage/emulated/0/Winlator/logs"))
    }

    @Test
    fun aboutDialog_formatsVersionWithoutStaleSuffixAndPointsToPrismReleases() {
        assertEquals("v5.0-prism-2.0.2", PrismAboutDialog.formatVersionLabel("5.0-prism-2.0.2", isLite = false))
        assertEquals("v5.0-prism-2.0.3 · Lite", PrismAboutDialog.formatVersionLabel("v5.0-prism-2.0.3", isLite = true))
        assertEquals("https://github.com/En-nagakiro/Winlator-Prism/releases", PrismAboutDialog.GITHUB_RELEASES_URL)
        assertEquals("https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases", PrismAboutDialog.CNB_RELEASES_URL)
    }
}

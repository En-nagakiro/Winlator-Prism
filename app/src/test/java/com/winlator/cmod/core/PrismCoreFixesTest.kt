package com.winlator.cmod.core

import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.services.NotificationService
import com.winlator.cmod.ui.PrismShellController
import com.winlator.cmod.ui.containers.ContainerSpecFormatters
import com.winlator.cmod.ui.onboarding.OnboardingComposeHost
import com.winlator.cmod.ui.onboarding.detectOnboardingGpuStatus
import com.winlator.cmod.ui.onboarding.resolveOnboardingGpuStatus
import com.winlator.cmod.ui.onboarding.shouldPublishOnboardingGpuStatus
import com.winlator.cmod.ui.settings.applyHideVmFingerprint
import com.winlator.cmod.ui.settings.applyTuRenderingMode
import com.winlator.cmod.ui.settings.cleanContainerEnvironment
import com.winlator.cmod.ui.settings.defaultNewContainerDxWrapperConfig
import com.winlator.cmod.ui.settings.envHasToken
import com.winlator.cmod.ui.settings.envMergeTuDebug
import com.winlator.cmod.ui.settings.envTokens
import com.winlator.cmod.ui.settings.envValue
import com.winlator.cmod.ui.settings.initialCpuSelection
import com.winlator.cmod.ui.settings.isVmFingerprintHidden
import com.winlator.cmod.ui.settings.readConfig
import com.winlator.cmod.ui.settings.resolveTuRenderingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    sdk = [28],
    shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class]
)
class PrismCoreFixesTest {

    @Test
    fun cleanContainerEnvironmentPreservesTuDebugTokens() {
        val raw = "WINEESYNC=1 TU_DEBUG=deck_emu,nolrz FD_MESA_DEBUG=hiprio,sysmem"
        val cleaned = cleanContainerEnvironment(raw)
        assertEquals("deck_emu,nolrz", envValue(cleaned, "TU_DEBUG"))
        assertEquals("1", envValue(cleaned, "WINEESYNC"))
        assertEquals("hiprio,sysmem", envValue(cleaned, "FD_MESA_DEBUG"))

        // Deduplicates repeated TU_DEBUG tokens while preserving order and removing empty tokens.
        val messy = "WINEESYNC=1  TU_DEBUG=deck_emu,,nolrz,DECK_EMU  FOO=bar"
        val normalized = cleanContainerEnvironment(messy)
        assertEquals("deck_emu,nolrz", envValue(normalized, "TU_DEBUG"))
        assertEquals("bar", envValue(normalized, "FOO"))

        // Drops empty TU_DEBUG= cleanly without touching other vars.
        val emptyTu = cleanContainerEnvironment("WINEESYNC=1 TU_DEBUG= FOO=bar")
        assertNull(envValue(emptyTu, "TU_DEBUG"))
        assertEquals("1", envValue(emptyTu, "WINEESYNC"))
        assertEquals("bar", envValue(emptyTu, "FOO"))
    }

    @Test
    fun tuDebugMergeAndRenderingModePreserveOtherTokens() {
        val start = "WINEESYNC=1 TU_DEBUG=deck_emu,nolrz"

        val sysmem = applyTuRenderingMode(start, "Sysmem")
        assertEquals(listOf("deck_emu", "nolrz", "sysmem"), envTokens(sysmem, "TU_DEBUG"))
        assertEquals("Sysmem", resolveTuRenderingMode(sysmem))
        assertEquals("1", envValue(sysmem, "WINEESYNC"))

        val gmem = applyTuRenderingMode(sysmem, "Gmem")
        assertEquals(listOf("deck_emu", "nolrz", "gmem"), envTokens(gmem, "TU_DEBUG"))
        assertFalse(envHasToken(gmem, "TU_DEBUG", "sysmem"))
        assertEquals("Gmem", resolveTuRenderingMode(gmem))

        val profiled = applyTuRenderingMode(gmem, "Autotuner Profiled")
        assertEquals(listOf("deck_emu", "nolrz"), envTokens(profiled, "TU_DEBUG"))
        assertEquals("profiled", envValue(profiled, "TU_AUTOTUNE_ALGO"))
        assertEquals("Autotuner Profiled", resolveTuRenderingMode(profiled))

        val none = applyTuRenderingMode(profiled, "None")
        assertEquals(listOf("deck_emu", "nolrz"), envTokens(none, "TU_DEBUG"))
        assertNull(envValue(none, "TU_AUTOTUNE_ALGO"))
        assertEquals("None", resolveTuRenderingMode(none))

        // Removing the sole TU_DEBUG token removes TU_DEBUG completely.
        val singleRemoved = envMergeTuDebug("WINEESYNC=1 TU_DEBUG=sysmem", remove = listOf("sysmem"))
        assertNull(envValue(singleRemoved, "TU_DEBUG"))
        assertEquals("1", envValue(singleRemoved, "WINEESYNC"))
    }

    @Test
    fun hideVmFingerprintToggleMergesAndCleansSafely() {
        val start = "WINEESYNC=1 TU_DEBUG=nolrz,sysmem"
        assertFalse(isVmFingerprintHidden(start))

        val hidden = applyHideVmFingerprint(start, true)
        assertTrue(isVmFingerprintHidden(hidden))
        assertEquals(listOf("nolrz", "sysmem", "deck_emu"), envTokens(hidden, "TU_DEBUG"))
        assertEquals("1", envValue(hidden, "FEX_HIDEHYPERVISORBIT"))
        assertEquals("1", envValue(hidden, "WINEESYNC"))

        // Re-enabling does not duplicate deck_emu.
        val hiddenAgain = applyHideVmFingerprint(hidden, true)
        assertEquals(listOf("nolrz", "sysmem", "deck_emu"), envTokens(hiddenAgain, "TU_DEBUG"))

        val restored = applyHideVmFingerprint(hiddenAgain, false)
        assertFalse(isVmFingerprintHidden(restored))
        assertEquals(listOf("nolrz", "sysmem"), envTokens(restored, "TU_DEBUG"))
        assertNull(envValue(restored, "FEX_HIDEHYPERVISORBIT"))
        assertEquals("1", envValue(restored, "WINEESYNC"))

        // Disabling when deck_emu was the only TU_DEBUG token removes TU_DEBUG cleanly.
        val onlyDeck = applyHideVmFingerprint("WINEESYNC=1", true)
        assertEquals("deck_emu", envValue(onlyDeck, "TU_DEBUG"))
        assertEquals("1", envValue(onlyDeck, "FEX_HIDEHYPERVISORBIT"))

        val cleared = applyHideVmFingerprint(onlyDeck, false)
        assertNull(envValue(cleared, "TU_DEBUG"))
        assertNull(envValue(cleared, "FEX_HIDEHYPERVISORBIT"))
        assertEquals("1", envValue(cleared, "WINEESYNC"))
    }

    @Test
    fun wow64DefaultSkipsCpu0OnMultiCoreDevices() {
        assertEquals("4,5,6,7", Container.getFallbackCPUListWoW64(8))
        assertEquals("2,3", Container.getFallbackCPUListWoW64(4))
        assertEquals("1", Container.getFallbackCPUListWoW64(2))
        assertEquals("0", Container.getFallbackCPUListWoW64(1))

        val wow64Selection = initialCpuSelection(
            configured = null,
            cpuCount = 8,
            fallback = Container.getFallbackCPUListWoW64(8)
        )
        assertEquals(listOf(false, false, false, false, true, true, true, true), wow64Selection)
        assertFalse(wow64Selection[0])

        val cpu64Selection = initialCpuSelection(
            configured = null,
            cpuCount = 8,
            fallback = "0,1,2,3,4,5,6,7"
        )
        assertEquals(List(8) { true }, cpu64Selection)
    }

    @Test
    fun newContainerDefaultsTo60FpsCap() {
        assertEquals(60, Container.DEFAULT_FRAME_RATE)
        assertEquals("60", readConfig(Container.DEFAULT_DXWRAPPERCONFIG, "framerate", ','))

        val updated = defaultNewContainerDxWrapperConfig(
            baseConfig = "version=2.3.1,framerate=0,async=0",
            defaultFrameRate = Container.DEFAULT_FRAME_RATE
        )
        assertEquals("60", readConfig(updated, "framerate", ','))
        assertEquals("2.3.1", readConfig(updated, "version", ','))
        assertEquals("0", readConfig(updated, "async", ','))

        val fallback = defaultNewContainerDxWrapperConfig(
            baseConfig = Container.DEFAULT_DXWRAPPERCONFIG,
            defaultFrameRate = Container.DEFAULT_FRAME_RATE,
            dxvkVersionOverride = "1.10.3"
        )
        assertEquals("60", readConfig(fallback, "framerate", ','))
        assertEquals("1.10.3", readConfig(fallback, "version", ','))
    }

    @Test
    fun onboardingGpuStatusSelectsTurnipOrSafeFallback() {
        val turnip = resolveOnboardingGpuStatus("Adreno (TM) 740", turnipSupported = true)
        assertEquals("Adreno (TM) 740", turnip.renderer)
        assertTrue(turnip.turnipSupported)
        assertEquals(DefaultVersion.WRAPPER_ADRENO, turnip.driverVersion)
        assertEquals("2.3.1", turnip.dxvkVersion)

        val maliFallback = resolveOnboardingGpuStatus("Mali-G720", turnipSupported = false)
        assertEquals("Mali-G720", maliFallback.renderer)
        assertFalse(maliFallback.turnipSupported)
        assertEquals(DefaultVersion.WRAPPER, maliFallback.driverVersion)
        assertEquals("1.10.3", maliFallback.dxvkVersion)

        val adreno8EliteFallback = resolveOnboardingGpuStatus("Adreno (TM) 830", turnipSupported = false)
        assertFalse(adreno8EliteFallback.turnipSupported)
        assertEquals("System", adreno8EliteFallback.driverVersion)
        assertEquals("1.10.3", adreno8EliteFallback.dxvkVersion)

        val xclipseVulkan13 = resolveOnboardingGpuStatus("Samsung Xclipse 940", turnipSupported = false, systemVulkanVersion = "1.3.277")
        assertFalse(xclipseVulkan13.turnipSupported)
        assertEquals(DefaultVersion.WRAPPER, xclipseVulkan13.driverVersion)
        assertEquals("2.3.1", xclipseVulkan13.dxvkVersion)

        val immortalisVulkan13 = resolveOnboardingGpuStatus("Immortalis-G925", turnipSupported = false, systemVulkanVersion = "1.3.289")
        assertEquals("2.3.1", immortalisVulkan13.dxvkVersion)

        val xclipseOldVulkan = resolveOnboardingGpuStatus("Samsung Xclipse 920", turnipSupported = false, systemVulkanVersion = "1.1.179")
        assertEquals("1.10.3", xclipseOldVulkan.dxvkVersion)

        val adrenoSystemVulkan13 = resolveOnboardingGpuStatus("Adreno (TM) 830", turnipSupported = false, systemVulkanVersion = "1.3.289")
        assertEquals("2.3.1", adrenoSystemVulkan13.dxvkVersion)
    }

    @Test
    fun coldInstallExtractsBundledTurnipBeforeProbingVulkan() {
        val events = mutableListOf<String>()
        var extracted = false

        val adreno740 = detectOnboardingGpuStatus(
            ensureDriverLibrary = { id ->
                events += "ensure:$id"
                extracted = true
                "vulkan.freedreno.so"
            },
            queryRenderer = {
                events += "renderer"
                "Adreno (TM) 740"
            },
            queryDriverSupported = { id ->
                events += "probe:$id"
                // Simulates vulkan.c returning false if turnip27.0.0 is not yet extracted on disk.
                extracted && id == DefaultVersion.WRAPPER_ADRENO
            }
        )

        assertEquals(
            listOf("ensure:${DefaultVersion.WRAPPER_ADRENO}", "renderer", "probe:${DefaultVersion.WRAPPER_ADRENO}"),
            events
        )
        assertTrue(adreno740.turnipSupported)
        assertEquals(DefaultVersion.WRAPPER_ADRENO, adreno740.driverVersion)
        assertEquals("2.3.1", adreno740.dxvkVersion)

        // Extraction failure must not crash and must safely fall back to System Wrapper + DXVK 1.10.3.
        val fallbackOnError = detectOnboardingGpuStatus(
            ensureDriverLibrary = { throw IllegalStateException("asset IO error") },
            queryRenderer = { "Adreno (TM) 830" },
            queryDriverSupported = { false }
        )
        assertFalse(fallbackOnError.turnipSupported)
        assertEquals(DefaultVersion.WRAPPER, fallbackOnError.driverVersion)
        assertEquals("1.10.3", fallbackOnError.dxvkVersion)

        // While core extraction is still running on cold install, suppress false "Turnip unsupported"
        // warnings, but publish Turnip success immediately and publish fallback once core is ready.
        assertFalse(shouldPublishOnboardingGpuStatus(fallbackOnError, coreReady = false, managerMode = false))
        assertTrue(shouldPublishOnboardingGpuStatus(adreno740, coreReady = false, managerMode = false))
        assertTrue(shouldPublishOnboardingGpuStatus(fallbackOnError, coreReady = true, managerMode = false))
        assertTrue(shouldPublishOnboardingGpuStatus(fallbackOnError, coreReady = false, managerMode = true))
    }

    @Test
    fun onboardingGraphicsDriverConfigAlwaysInjectsNonEmptyVersion() {
        val turnipConfig = OnboardingComposeHost.buildGraphicsDriverConfig(
            DefaultVersion.WRAPPER_ADRENO,
            Container.DEFAULT_GRAPHICSDRIVERCONFIG
        )
        assertEquals(DefaultVersion.WRAPPER_ADRENO, readConfig(turnipConfig, "version", ';'))
        assertFalse(turnipConfig.contains(";version=;"))

        val systemConfig = OnboardingComposeHost.buildGraphicsDriverConfig(
            DefaultVersion.WRAPPER,
            Container.DEFAULT_GRAPHICSDRIVERCONFIG
        )
        assertEquals(DefaultVersion.WRAPPER, readConfig(systemConfig, "version", ';'))
        assertFalse(systemConfig.contains(";version=;"))

        val blankFallback = OnboardingComposeHost.buildGraphicsDriverConfig("   ", Container.DEFAULT_GRAPHICSDRIVERCONFIG)
        assertEquals(DefaultVersion.WRAPPER, readConfig(blankFallback, "version", ';'))

        val missingKeyConfig = OnboardingComposeHost.buildGraphicsDriverConfig(
            DefaultVersion.WRAPPER_ADRENO,
            "vulkanVersion=1.3;presentMode=mailbox"
        )
        assertEquals(DefaultVersion.WRAPPER_ADRENO, readConfig(missingKeyConfig, "version", ';'))

        val leadingEmptyVersion = OnboardingComposeHost.buildGraphicsDriverConfig(
            DefaultVersion.WRAPPER_ADRENO,
            "version=;gpuName=Device"
        )
        assertEquals(DefaultVersion.WRAPPER_ADRENO, readConfig(leadingEmptyVersion, "version", ';'))

        val trailingEmptyVersion = OnboardingComposeHost.buildGraphicsDriverConfig(
            DefaultVersion.WRAPPER_ADRENO,
            "vulkanVersion=1.3;version="
        )
        assertEquals(DefaultVersion.WRAPPER_ADRENO, readConfig(trailingEmptyVersion, "version", ';'))
    }

    @Test
    fun containerSpecFormattersAndShellControllerOwnerScoping() {
        assertEquals(
            "turnip27.0.0",
            ContainerSpecFormatters.formatDriverLabel("wrapper", "vulkanVersion=1.3;version=turnip27.0.0;presentMode=mailbox")
        )
        assertEquals(
            "Freedreno",
            ContainerSpecFormatters.formatDriverLabel("freedreno", "vulkanVersion=1.3;version=;")
        )
        assertEquals(
            DefaultVersion.WRAPPER,
            ContainerSpecFormatters.formatDriverLabel("wrapper", "")
        )
        assertEquals(
            "FEXCore 2611",
            ContainerSpecFormatters.formatTranslatorLabel("proton-10-arm64ec", "FEXCore", "2611", "0.4.2")
        )
        assertEquals(
            "WOWBox64 0.4.2",
            ContainerSpecFormatters.formatTranslatorLabel("proton-10-arm64ec", "Box64", "2611", "0.4.2")
        )
        assertEquals(
            "Box64 0.4.5",
            ContainerSpecFormatters.formatTranslatorLabel("wine-10-x86_64", "Box64", "2611", "0.4.5")
        )

        // Persistent shell controller: monotonic owner tokens prevent an outgoing Fragment
        // recomposing OR disposing during its exit animation from hijacking ownership or
        // wiping the incoming Fragment's actions/destination/onArtwork state.
        val shell = PrismShellController()
        val layoutEvents = mutableListOf<Triple<Boolean, Boolean, Int>>()
        shell.setOnLayoutSync { visible, onArtwork, height ->
            layoutEvents += Triple(visible, onArtwork, height)
        }
        val ownerA = shell.registerOwner()
        assertTrue(shell.bind(ownerA, destination = R.id.main_menu_shortcuts, onArtwork = true, backTitle = null))
        assertTrue(shell.isOnArtwork())

        val ownerB = shell.registerOwner()
        val containersActions: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
        assertTrue(
            shell.bind(
                ownerB,
                destination = R.id.main_menu_containers,
                onArtwork = false,
                backTitle = null,
                actions = containersActions
            )
        )
        assertFalse(shell.isOnArtwork())
        assertEquals(R.id.main_menu_containers, shell.selectedDestination.intValue)

        // Simulate outgoing Fragment A recomposing mid-exit-animation: MUST be ignored!
        assertFalse(shell.bind(ownerA, destination = R.id.main_menu_shortcuts, onArtwork = true))
        assertEquals(R.id.main_menu_containers, shell.selectedDestination.intValue)
        assertFalse(shell.isOnArtwork())
        assertTrue(shell.actions.value === containersActions)

        // Stale Fragment A disposes after Fragment B has already bound: MUST NOT clear B's actions!
        shell.unbind(ownerA)
        assertEquals(R.id.main_menu_containers, shell.selectedDestination.intValue)
        assertFalse(shell.isOnArtwork())
        assertTrue(shell.actions.value === containersActions)

        // If Fragment A is later explicitly resumed (ON_RESUME), activateOwner lets it re-bind cleanly.
        shell.activateOwner(ownerA)
        assertTrue(shell.bind(ownerA, destination = R.id.main_menu_shortcuts, onArtwork = true))
        assertEquals(R.id.main_menu_shortcuts, shell.selectedDestination.intValue)
        assertTrue(shell.isOnArtwork())

        // FileManager destination maps to 0 (no main tab active).
        shell.setSelectedDestination(R.id.main_menu_file_manager)
        assertEquals(0, shell.selectedDestination.intValue)

        shell.setVisible(false)
        assertFalse(shell.isVisible())
        assertTrue(layoutEvents.last().first.not())
    }

    @Test
    @Config(sdk = [33])
    fun notificationServiceStopsSafelyWithoutPermissionOnApi33() {
        val controller = Robolectric.buildService(NotificationService::class.java).create().startCommand(0, 1)
        try {
            assertFalse(NotificationService.isRunning())
        } finally {
            controller.destroy()
        }
    }
}

package com.winlator.cmod.core

import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.PrismFrameRatePolicy.TargetFpsInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE,
    sdk = [28],
    shadows = [com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow::class]
)
class PrismFrameRatePolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newTestShortcut(
        name: String,
        containerDxConfig: String = Container.DEFAULT_DXWRAPPERCONFIG,
        extraLines: List<String> = emptyList()
    ): Pair<Container, Shortcut> {
        val root = tempFolder.newFolder("fps_${name.hashCode()}_${System.nanoTime()}")
        val container = Container(1).apply {
            setRootDir(root)
            setName("Test Container")
            setDXWrapper("dxvk")
            setDXWrapperConfig(containerDxConfig)
        }
        val desktopFile = File(root, "$name.desktop")
        val content = buildString {
            appendLine("[Desktop Entry]")
            appendLine("Name=$name")
            appendLine("Exec=C:\\Games\\$name\\game.exe")
            if (extraLines.isNotEmpty()) {
                appendLine()
                appendLine("[Extra Data]")
                extraLines.forEach { appendLine(it) }
            }
        }
        desktopFile.writeText(content)
        return container to Shortcut(container, desktopFile)
    }

    @Test
    fun parseAndDxWrapperHelpersClampAndPreserveOtherKeys() {
        assertEquals(0, PrismFrameRatePolicy.parseFpsLimit(null))
        assertEquals(0, PrismFrameRatePolicy.parseFpsLimit(""))
        assertEquals(0, PrismFrameRatePolicy.parseFpsLimit("-10"))
        assertEquals(0, PrismFrameRatePolicy.parseFpsLimit("abc"))
        assertEquals(60, PrismFrameRatePolicy.parseFpsLimit(" 60 "))
        assertEquals(1000, PrismFrameRatePolicy.parseFpsLimit("2400"))

        assertEquals(0, PrismFrameRatePolicy.parseLegacyPreset("0"))
        assertEquals(30, PrismFrameRatePolicy.parseLegacyPreset("1"))
        assertEquals(60, PrismFrameRatePolicy.parseLegacyPreset("2"))
        assertEquals(90, PrismFrameRatePolicy.parseLegacyPreset("3"))
        assertEquals(120, PrismFrameRatePolicy.parseLegacyPreset("4"))
        assertEquals(0, PrismFrameRatePolicy.parseLegacyPreset("9"))

        assertNull(PrismFrameRatePolicy.parseDxWrapperFramerate(null))
        assertNull(PrismFrameRatePolicy.parseDxWrapperFramerate("version=2.3.1,async=1"))
        assertEquals(0, PrismFrameRatePolicy.parseDxWrapperFramerate("version=2.3.1,framerate=0"))
        assertEquals(60, PrismFrameRatePolicy.parseDxWrapperFramerate("version=2.3.1,framerate=60"))

        val updated = PrismFrameRatePolicy.withDxWrapperFramerate(
            "version=2.7.1-arm64ec-gplasync,framerate=60,async=1",
            45
        )
        val parsed = KeyValueSet(updated)
        assertEquals("2.7.1-arm64ec-gplasync", parsed.get("version"))
        assertEquals("45", parsed.get("framerate"))
        assertEquals("1", parsed.get("async"))

        // Null/blank base falls back to Container.DEFAULT_DXWRAPPERCONFIG and clamps out-of-range caps
        val defaultClampedHigh = KeyValueSet(PrismFrameRatePolicy.withDxWrapperFramerate(null, 5000))
        assertEquals("1000", defaultClampedHigh.get("framerate"))
        val defaultClampedLow = KeyValueSet(PrismFrameRatePolicy.withDxWrapperFramerate("   ", -20))
        assertEquals("0", defaultClampedLow.get("framerate"))
    }

    @Test
    fun resolvesPreExistingOutsideFramerateWhenNativeFpsLimitAbsent() {
        // Container set to 60 FPS outside (no nativeFpsLimit yet, even with stale graphicsFpsPreset=0)
        val container = TargetFpsInputs(
            nativeFpsLimit = "",
            legacyGraphicsFpsPreset = "0",
            dxwrapperConfig = "version=2.3.1,framerate=60,async=0"
        )
        assertEquals(60, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, null))

        // Shortcut copied dxwrapperConfig=60 and stamped legacy graphicsFpsPreset=0 -> must still honor 60 FPS!
        val legacySnapshottedShortcut = TargetFpsInputs(
            nativeFpsLimit = "",
            legacyGraphicsFpsPreset = "0",
            dxwrapperConfig = "version=2.3.1,framerate=60,async=0"
        )
        assertEquals(60, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, legacySnapshottedShortcut))
    }

    @Test
    fun explicitNativeFpsLimitAndLegacyDisableOverrideStaleWrapperFramerate() {
        val container = TargetFpsInputs(
            nativeFpsLimit = "0",
            dxwrapperConfig = "version=2.3.1,framerate=60"
        )
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, null))

        val sidebarChanged = TargetFpsInputs(
            nativeFpsLimit = "45",
            dxwrapperConfig = "version=2.3.1,framerate=60"
        )
        assertEquals(45, PrismFrameRatePolicy.resolveEffectiveFpsLimit(sidebarChanged, null))

        val legacyDisabled = TargetFpsInputs(
            nativeFpsLimit = "60",
            nativeFpsLimiterEnabled = "0",
            dxwrapperConfig = "version=2.3.1,framerate=60"
        )
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(legacyDisabled, null))

        val legacyNonZeroPreset = TargetFpsInputs(
            nativeFpsLimit = "",
            legacyGraphicsFpsPreset = "3",
            dxwrapperConfig = "version=2.3.1,framerate=60"
        )
        assertEquals(90, PrismFrameRatePolicy.resolveEffectiveFpsLimit(legacyNonZeroPreset, null))
    }

    @Test
    fun shortcutInheritanceAndPreExistingUncapReconciliation() {
        // 1. Untouched shortcut inherits container nativeFpsLimit
        val container60Native = TargetFpsInputs(
            nativeFpsLimit = "60",
            dxwrapperConfig = "version=2.3.1,framerate=60"
        )
        val untouchedShortcut = TargetFpsInputs()
        assertEquals(60, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container60Native, untouchedShortcut))

        // 2. Shortcut explicitly turned off via nativeFpsLimit="0" overrides container 60
        val shortcutOff = TargetFpsInputs(nativeFpsLimit = "0")
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container60Native, shortcutOff))

        // 3. Pre-existing shortcut explicitly uncapped outside (framerate=0 vs container framerate=60, no container nativeFpsLimit)
        val containerOutside60 = TargetFpsInputs(dxwrapperConfig = "version=2.3.1,framerate=60")
        val shortcutOutsideUncapped = TargetFpsInputs(dxwrapperConfig = "version=2.3.1,framerate=0")
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(containerOutside60, shortcutOutsideUncapped))

        // 4. Pre-existing shortcut copied stale container framerate=0 while container sidebar set nativeFpsLimit=60 -> inherits 60
        val containerSidebar60StaleZero = TargetFpsInputs(
            nativeFpsLimit = "60",
            dxwrapperConfig = "version=2.3.1,framerate=0"
        )
        assertEquals(
            60,
            PrismFrameRatePolicy.resolveEffectiveFpsLimit(containerSidebar60StaleZero, shortcutOutsideUncapped)
        )
    }

    @Test
    fun nullInputsResolveToUnlimitedAndNoOpWritesSafely() {
        assertNull(PrismFrameRatePolicy.fromContainer(null))
        assertNull(PrismFrameRatePolicy.fromShortcut(null))
        assertEquals(0, PrismFrameRatePolicy.resolveContainerFpsLimit(null))
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(null as Container?, null as Shortcut?))
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(null as TargetFpsInputs?, null as TargetFpsInputs?))
        PrismFrameRatePolicy.writeContainerFpsLimit(null, 60, false)
        PrismFrameRatePolicy.writeShortcutFpsLimit(null, 60, false)
        PrismFrameRatePolicy.writeActiveTargetFpsLimit(null, null, 60, false)
    }

    @Test
    fun bidirectionalWriteSyncsBothStoresClearsLegacyKeysAndPreservesIsolation() {
        val (container, shortcut) = newTestShortcut(
            name = "HollowKnight",
            containerDxConfig = "version=2.7.1-arm64ec-gplasync,framerate=60,async=1,asyncCache=1"
        )
        container.putExtra(PrismFrameRatePolicy.EXTRA_LIMIT, "60")
        container.putExtra(PrismFrameRatePolicy.EXTRA_LEGACY_PRESET, "2")

        // 1. Shortcut-only save (e.g. sidebar or ShortcutEditorV2) writes BOTH nativeFpsLimit and dxwrapperConfig["framerate"],
        //    preserves container's DXVK version, clears legacy keys, and leaves container untouched.
        shortcut.putExtra(PrismFrameRatePolicy.EXTRA_LEGACY_ENABLED, "0")
        shortcut.putExtra(PrismFrameRatePolicy.EXTRA_LEGACY_PRESET, "1")
        PrismFrameRatePolicy.writeActiveTargetFpsLimit(container, shortcut, 45, true)

        assertEquals("45", shortcut.getExtra(PrismFrameRatePolicy.EXTRA_LIMIT, ""))
        assertEquals("", shortcut.getExtra(PrismFrameRatePolicy.EXTRA_LEGACY_ENABLED, ""))
        assertEquals("", shortcut.getExtra(PrismFrameRatePolicy.EXTRA_LEGACY_PRESET, ""))
        val scDx = KeyValueSet(shortcut.getExtra(PrismFrameRatePolicy.EXTRA_DXWRAPPER_CONFIG, ""))
        assertEquals("45", scDx.get("framerate"))
        assertEquals("2.7.1-arm64ec-gplasync", scDx.get("version"))
        assertEquals("60", container.getExtra(PrismFrameRatePolicy.EXTRA_LIMIT, ""))
        assertEquals(45, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, shortcut))

        // Reload shortcut from disk to verify persistence survived saveData()
        val reloaded = Shortcut(container, shortcut.file)
        assertEquals(45, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, reloaded))

        // 2. Custom non-step FPS (73) and explicit Off (0) round-trip cleanly on shortcut
        PrismFrameRatePolicy.writeActiveTargetFpsLimit(container, shortcut, 73, true)
        assertEquals(73, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, Shortcut(container, shortcut.file)))
        PrismFrameRatePolicy.writeActiveTargetFpsLimit(container, shortcut, 0, true)
        val reloadedOff = Shortcut(container, shortcut.file)
        assertEquals("0", reloadedOff.getExtra(PrismFrameRatePolicy.EXTRA_LIMIT, ""))
        assertEquals("0", KeyValueSet(reloadedOff.getExtra(PrismFrameRatePolicy.EXTRA_DXWRAPPER_CONFIG, "")).get("framerate"))
        assertEquals(0, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, reloadedOff))

        // 3. Container session (shortcut == null) updates BOTH container dxwrapperConfig and nativeFpsLimit, clearing legacy keys
        PrismFrameRatePolicy.writeActiveTargetFpsLimit(container, null, 30, false)
        assertEquals("30", container.getExtra(PrismFrameRatePolicy.EXTRA_LIMIT, ""))
        assertEquals("", container.getExtra(PrismFrameRatePolicy.EXTRA_LEGACY_PRESET, ""))
        assertEquals("30", KeyValueSet(container.dxWrapperConfig).get("framerate"))
        assertEquals(30, PrismFrameRatePolicy.resolveContainerFpsLimit(container))
    }

    @Test
    fun preserveGameSettingsSnapshotsUnifiedFpsWithoutStampingLegacyZeroPreset() {
        val (container, shortcut) = newTestShortcut(
            name = "DDLC",
            containerDxConfig = "version=2.3.1,framerate=60,async=0"
        )
        // Container only had outside framerate=60 (no nativeFpsLimit yet)
        shortcut.preserveGameSettings()

        assertEquals("60", shortcut.getExtra(PrismFrameRatePolicy.EXTRA_LIMIT, ""))
        assertEquals("60", KeyValueSet(shortcut.getExtra(PrismFrameRatePolicy.EXTRA_DXWRAPPER_CONFIG, "")).get("framerate"))
        assertFalse(
            "preserveGameSettings must not stamp legacy graphicsFpsPreset=0",
            shortcut.getExtra(PrismFrameRatePolicy.EXTRA_LEGACY_PRESET, "").isNotEmpty()
        )
        assertEquals(60, PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, shortcut))
    }
}

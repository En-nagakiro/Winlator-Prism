package com.winlator.cmod.components

import com.winlator.cmod.R
import com.winlator.cmod.contentdialog.RepositoryManagerDialog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PrismComponentModernizationTest {

    @Test
    fun bundledOverlayJsonParsesCleanlyAndAllEntriesAreOfflineInstallable() {
        val context = RuntimeEnvironment.getApplication()
        val overlay = ComponentCatalog.loadOverlay(context)
        assertTrue("Bundled overlay must not be empty", overlay.isNotEmpty())

        val names = overlay.map { it.name }
        assertEquals("Overlay component names must be unique", names.distinct(), names)
        assertTrue("Overlay must include mono-11.3.0", "mono-11.3.0" in names)
        assertTrue("Overlay must include dotnetcoredesktop10", "dotnetcoredesktop10" in names)

        val byName = overlay.associateBy { it.name }
        for (comp in overlay) {
            assertTrue("${comp.name} must be ready", comp.ready)
            assertTrue("${comp.name} must have steps", comp.steps.isNotEmpty())
            assertTrue(
                "${comp.name} must be offline-installable by OfflineComponentInstaller",
                OfflineComponentInstaller.canInstall(comp, byName)
            )
            assertNotNull(
                "${comp.name} must have localized metadata in PrismComponentMetadata",
                PrismComponentMetadata.catalogMeta[comp.name]
            )
            for (step in comp.steps) {
                val url = step.str("url")
                if (url.isNotEmpty()) {
                    assertTrue("${comp.name} step URL must use HTTPS: $url", url.startsWith("https://"))
                }
            }
        }
        assertEquals(PrismComponentCategory.DOTNET, PrismComponentMetadata.categorize("mono-11.3.0"))
        assertEquals(PrismComponentCategory.DOTNET, PrismComponentMetadata.categorize("dotnetcoredesktop10"))
    }

    @Test
    fun catalogMergeOverridesInPlaceAppendsNewAndWorksOffline() {
        val step = listOf(ComponentStep("override_dll", JSONObject().put("dll", "mscoree").put("type", "native,builtin")))
        val upA = Component("alpha", "old-a", "up", "ready", emptyList(), step)
        val upB = Component("beta", "old-b", "up", "ready", emptyList(), step)
        val ovA = Component("alpha", "new-a", "prism", "ready", emptyList(), step)
        val ovC = Component("gamma", "new-c", "prism", "ready", emptyList(), step)

        val merged = ComponentCatalog.mergeCatalogs(listOf(upA, upB), listOf(ovA, ovC))
        assertEquals(listOf("alpha", "beta", "gamma"), merged.map { it.name })
        assertEquals("new-a", merged[0].description)
        assertEquals("old-b", merged[1].description)
        assertEquals("new-c", merged[2].description)

        val offlineOnly = ComponentCatalog.mergeCatalogs(emptyList(), listOf(ovA, ovC, ovA))
        assertEquals(listOf("alpha", "gamma"), offlineOnly.map { it.name })
    }

    @Test
    fun hasSnapshotAcceptsRawGithubUnlocksWorkingSnapshotsAndBlocksBrokenUpstreamArchives() {
        val rawBase = "https://raw.githubusercontent.com/Other-backup/winlator-imagefs-v2/ludashi-components/snapshots/"
        val exeStep = listOf(ComponentStep("install_exe", JSONObject().put("url", "https://github.com/example/setup.exe")))

        for (working in listOf("aairruntime", "dirac", "gfw", "quicktime72")) {
            val comp = Component(working, working, "test", "ready", emptyList(), exeStep, "$rawBase$working.snapshot.json")
            assertTrue("$working raw.githubusercontent.com snapshot should be accepted", OfflineComponentInstaller.hasSnapshot(comp))
            assertTrue("$working should be offline-installable via snapshot", OfflineComponentInstaller.canInstall(comp, mapOf(working to comp)))
        }

        for (broken in listOf("K-Lite", "lavfilters741", "dotnet35sp1", "ffdshow")) {
            val comp = Component(broken, broken, "test", "ready", emptyList(), exeStep, "$rawBase$broken.snapshot.json")
            assertFalse("$broken broken upstream snapshot archive must be rejected", OfflineComponentInstaller.hasSnapshot(comp))
            assertFalse("$broken must not advertise broken offline install", OfflineComponentInstaller.canInstall(comp, mapOf(broken to comp)))
        }

        // Same component name hosted at a repaired Prism snapshot URL is accepted.
        val repaired = Component(
            "K-Lite", "K-Lite", "prism", "ready", emptyList(), exeStep,
            "https://github.com/winlator-prism/snapshots/releases/download/v1/K-Lite.snapshot.json"
        )
        assertTrue(OfflineComponentInstaller.hasSnapshot(repaired))

        // Non-HTTPS or non-snapshot URLs remain rejected.
        val insecure = Component("gfw", "gfw", "test", "ready", emptyList(), exeStep, "http://raw.githubusercontent.com/a/gfw.snapshot.json")
        assertFalse(OfflineComponentInstaller.hasSnapshot(insecure))
    }

    @Test
    fun cjkfontsStepsAreOfflineInstallable() {
        val cjk = Component(
            name = "cjkfonts",
            description = "CJK fonts",
            provider = "Various",
            status = "ready",
            dependencies = emptyList(),
            steps = listOf(
                ComponentStep("archive_extract", JSONObject().put("url", "https://github.com/example/cjkfonts.zip")),
                ComponentStep("install_fonts", JSONObject().put("url", "temp/SourceHanSans.ttc").put("fonts", "")),
                ComponentStep("register_font", JSONObject().put("name", "Source Han Sans SC").put("file", "SourceHanSans.ttc"))
            )
        )
        assertTrue(OfflineComponentInstaller.canInstall(cjk, mapOf("cjkfonts" to cjk)))
    }

    @Test
    fun fixBundlesIncludeVcArm64RegistryAndExcludeXinput() {
        val vcPack = PrismComponentMetadata.fixBundles.first { it.id == "vc_dx_pack" }
        assertTrue("vc_dx_pack must include vcredist2022_dll", "vcredist2022_dll" in vcPack.componentNames)
        assertTrue("vc_dx_pack must include vcredist2022_arm64", "vcredist2022_arm64" in vcPack.componentNames)

        val dx11Pack = PrismComponentMetadata.fixBundles.first { it.id == "dx11_audio_pack" }
        assertFalse("dx11_audio_pack must NOT override xinput", "xinput" in dx11Pack.componentNames)
    }

    @Test
    fun legacyCategorizationAndCollapsibleSplitWorkAsExpected() {
        val expectedLegacy = listOf(
            "ie8_kb2936068", "quicktime72", "art2kmin", "art2k7min", "jet40", "mdac28",
            "vcredist6", "vcredist6sp6", "ffdshow", "dirac", "XLiveRedist", "gfw", "aairruntime", "winXP"
        )
        for (name in expectedLegacy) {
            assertTrue("$name should be marked legacy", PrismComponentMetadata.isLegacy(name))
        }
        for (modern in listOf("vcredist2022", "mono-11.3.0", "dotnetcoredesktop10", "d3dx9", "oalinst", "cjkfonts")) {
            assertFalse("$modern should remain primary", PrismComponentMetadata.isLegacy(modern))
        }

        val step = listOf(ComponentStep("override_dll", JSONObject().put("dll", "x").put("type", "native")))
        val items = listOf(
            Component("mono-11.3.0", "Mono", "WineHQ", "ready", emptyList(), step),
            Component("winXP", "WinXP", "MS", "ready", emptyList(), step),
            Component("ie8_kb2936068", "IE8", "MS", "ready", emptyList(), step)
        )

        val (primary, legacy) = PrismComponentMetadata.splitPrimaryAndLegacy(items, "", PrismComponentCategory.ALL)
        assertEquals(listOf("mono-11.3.0"), primary.map { it.name })
        assertEquals(listOf("winXP", "ie8_kb2936068"), legacy.map { it.name })

        // Searching flattens legacy into visible results immediately.
        val (searchPrimary, searchLegacy) = PrismComponentMetadata.splitPrimaryAndLegacy(items, "xp", PrismComponentCategory.ALL)
        assertEquals(3, searchPrimary.size)
        assertTrue(searchLegacy.isEmpty())

        // INSTALLED tab flattens legacy so installed items are never hidden.
        val (instPrimary, instLegacy) = PrismComponentMetadata.splitPrimaryAndLegacy(items, "", PrismComponentCategory.INSTALLED)
        assertEquals(3, instPrimary.size)
        assertTrue(instLegacy.isEmpty())
    }

    @Test
    fun cleanupRemovesGhostBox64AndDefunctWeabChanDriverRepo() {
        val context = RuntimeEnvironment.getApplication()
        val box64Versions = context.resources.getStringArray(R.array.box64_version_entries).toList()
        assertTrue("Bundled Box64 0.4.5 must stay listed", "0.4.5" in box64Versions)
        assertFalse("Unbundled ghost Box64 0.4.2 must be removed", "0.4.2" in box64Versions)

        val repos = RepositoryManagerDialog.loadDriverRepos(context, 0)
        assertTrue("At least 2 active driver repos should remain", repos.size >= 2)
        assertFalse(
            "Defunct Weab-Chan repo must be removed",
            repos.any { it.name.contains("weab-chan", ignoreCase = true) || it.apiUrl.contains("weab-chan", ignoreCase = true) }
        )
    }
}

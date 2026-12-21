package com.winlator.cmod.ui.onboarding

import com.winlator.cmod.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComponentCenterCatalogTest {
    private fun item(
        id: String,
        type: String,
        name: String,
        installed: Boolean = false,
        recommended: Boolean = false
    ) = OnboardingComponent(id, type, name, installed, recommended, true)

    @Test
    fun mapsAllComponentTypesToLogicalGroups() {
        assertEquals(ComponentGroup.RUNTIME, componentGroupOf("Proton"))
        assertEquals(ComponentGroup.RUNTIME, componentGroupOf("Wine"))
        assertEquals(ComponentGroup.GRAPHICS, componentGroupOf("DXVK"))
        assertEquals(ComponentGroup.GRAPHICS, componentGroupOf("VKD3D"))
        assertEquals(ComponentGroup.EMULATOR, componentGroupOf("FEXCore"))
        assertEquals(ComponentGroup.EMULATOR, componentGroupOf("WOWBox64"))
        assertEquals(ComponentGroup.EMULATOR, componentGroupOf("Box64"))
        assertEquals(ComponentGroup.DRIVERS, componentGroupOf("AdrenoTools"))
        assertEquals(ComponentGroup.DRIVERS, componentGroupOf("Freedreno"))
    }

    @Test
    fun filtersByGroupSubFilterSearchAndInstalled() {
        val catalog = listOf(
            item("p11", "Proton", "Proton 11.0-1 arm64ec", installed = true),
            item("dxvk-async", "DXVK", "2.4.1-gplasync-arm64ec"),
            item("dxvk-old", "DXVK", "1.10.3", installed = true),
            item("vkd3d", "VKD3D", "2.13-arm64ec"),
            item("fex", "FEXCore", "2503"),
            item("wow", "WOWBox64", "0.3.4"),
            item("turnip", "AdrenoTools", "Turnip v25.1.0"),
            item("freedreno", "Freedreno", "Freedreno 24.3")
        )
        val recommended = recommendedComponentIds(catalog)

        // Sub-filter under DX Layers
        val onlyVkd3d = filterOnboardingComponents(catalog, ComponentGroup.GRAPHICS, "VKD3D", "", recommended)
        assertEquals(listOf("vkd3d"), onlyVkd3d.map { it.id })

        // Installed items sort first inside DX Layers
        val allDx = filterOnboardingComponents(catalog, ComponentGroup.GRAPHICS, "all", "", recommended)
        assertEquals("dxvk-old", allDx.first().id)

        // Sub-filter under GPU Drivers
        val onlyTurnip = filterOnboardingComponents(catalog, ComponentGroup.DRIVERS, "AdrenoTools", "", recommended)
        assertEquals(listOf("turnip"), onlyTurnip.map { it.id })

        // Cross-group search finds keywords regardless of active category
        val searchAsync = filterOnboardingComponents(catalog, ComponentGroup.DRIVERS, "all", "async", recommended)
        assertEquals(listOf("dxvk-async"), searchAsync.map { it.id })

        val searchChineseDrivers = filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "驱动", recommended)
        assertEquals(setOf("turnip", "freedreno"), searchChineseDrivers.map { it.id }.toSet())

        // Installed group restricts search to installed components only
        val installedSearch = filterOnboardingComponents(catalog, ComponentGroup.INSTALLED, "all", "dxvk", recommended)
        assertEquals(listOf("dxvk-old"), installedSearch.map { it.id })

        // Capability-tag and Chinese category keywords match corresponding components
        assertEquals(listOf("vkd3d"), filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "dx12", recommended).map { it.id })
        assertEquals(listOf("dxvk-async"), filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "异步", recommended).map { it.id })
        assertEquals(setOf("fex", "wow"), filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "转译", recommended).map { it.id }.toSet())
        assertEquals(listOf("p11"), filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "兼容层", recommended).map { it.id })
    }

    @Test
    fun matchesBundledRuntimeQueryWithoutSingleCharFalsePositives() {
        val name = "Proton 11.0-1 ARM64EC"
        assertTrue(matchesBundledRuntimeQuery("", name))
        assertTrue(matchesBundledRuntimeQuery("proton", name))
        assertTrue(matchesBundledRuntimeQuery("ARM64EC", name))
        assertTrue(matchesBundledRuntimeQuery("推荐", name))
        assertTrue(matchesBundledRuntimeQuery("兼容层", name))
        assertFalse(matchesBundledRuntimeQuery("dxvk", name))
        assertFalse(matchesBundledRuntimeQuery("turnip", name))
        // Must not false-match via inverted `"arm64ec".contains(q)` on unrelated names
        assertFalse(matchesBundledRuntimeQuery("4", "Proton 11.0"))
        assertFalse(matchesBundledRuntimeQuery("c", "Proton 11.0"))
    }

    @Test
    fun assignsExpectedTagsAndDescriptions() {
        assertEquals(R.string.prism_comp_desc_dxvk_async, componentDescriptionRes("DXVK", "2.4.1-gplasync"))
        assertEquals(R.string.prism_comp_desc_dxvk_classic, componentDescriptionRes("DXVK", "1.10.3"))
        assertEquals(R.string.prism_comp_desc_proton_arm64ec, componentDescriptionRes("Proton", "Proton 11 arm64ec"))
        assertEquals(R.string.prism_comp_desc_proton_x86, componentDescriptionRes("Wine", "wine-9.20-x86_64"))

        val dxvkTags = componentTagResIds("DXVK", "2.4.1-gplasync-arm64ec", isRecommended = true)
        assertTrue(R.string.prism_comp_tag_recommended in dxvkTags)
        assertTrue(R.string.prism_comp_tag_dx9_11 in dxvkTags)
        assertTrue(R.string.prism_comp_tag_async in dxvkTags)
        assertTrue(R.string.prism_comp_tag_arm64ec in dxvkTags)

        // Qualcomm proprietary driver hosted in a Turnip repo must NOT get falsely tagged Turnip
        val qualcommTags = componentTagResIds("AdrenoTools", "Qualcomm driver v891.17 • StevenMXZ Turnip Drivers", false)
        assertFalse(R.string.prism_comp_tag_turnip in qualcommTags)
        val turnipTags = componentTagResIds("AdrenoTools", "Turnip v27.0.0-R3 • StevenMXZ Turnip Drivers", false)
        assertTrue(R.string.prism_comp_tag_turnip in turnipTags)
    }

    @Test
    fun formatsDisplayTitleWithComponentTypeWhenOmitted() {
        assertEquals("DXVK 3.1-arm64ec-gplasync", componentDisplayTitle("DXVK", "3.1-arm64ec-gplasync"))
        assertEquals("VKD3D 3.0.1-gamesir", componentDisplayTitle("VKD3D", "3.0.1-gamesir"))
        assertEquals("FEXCore 2611", componentDisplayTitle("FEXCore", "2611"))
        assertEquals("Box64 0.4.4", componentDisplayTitle("Box64", "0.4.4"))
        assertEquals("WOWBox64 0.4.4", componentDisplayTitle("WOWBox64", "0.4.4"))
        assertEquals("Proton 9 arm64ec", componentDisplayTitle("Proton", "Proton 9 arm64ec"))
        assertEquals("Turnip v27.0.0-R3 • Repo", componentDisplayTitle("AdrenoTools", "Turnip v27.0.0-R3 • Repo"))
    }

    @Test
    fun sortsVersionsInstalledFirstThenDescendingSemanticVersionInGroupsAndSearch() {
        val catalog = listOf(
            item("dxvk-155", "DXVK", "1.5.5"),
            item("dxvk-1103", "DXVK", "1.10.3", installed = true),
            item("dxvk-26", "DXVK", "2.6"),
            item("dxvk-271", "DXVK", "2.7.1"),
            item("fex-old", "FEXCore", "241214"),
            item("fex-new", "FEXCore", "2611"),
            item("box-35", "Box64", "0.3.5"),
            item("box-44", "Box64", "0.4.4")
        )
        val recommended = recommendedComponentIds(catalog)

        val dxvkRows = filterOnboardingComponents(catalog, ComponentGroup.GRAPHICS, "DXVK", "", recommended)
        assertEquals(listOf("dxvk-1103", "dxvk-271", "dxvk-26", "dxvk-155"), dxvkRows.map { it.id })

        val searchDxvk = filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "dxvk", recommended)
        assertEquals(listOf("dxvk-1103", "dxvk-271", "dxvk-26", "dxvk-155"), searchDxvk.map { it.id })

        val fexRows = filterOnboardingComponents(catalog, ComponentGroup.EMULATOR, "FEXCore", "", recommended)
        assertEquals(listOf("fex-new", "fex-old"), fexRows.map { it.id })

        val boxRows = filterOnboardingComponents(catalog, ComponentGroup.EMULATOR, "Box64", "", recommended)
        assertEquals(listOf("box-44", "box-35"), boxRows.map { it.id })
    }

    @Test
    fun bundledFexCoreCardIsReadOnlyRecommendedAndVisibleAcrossTabs() {
        val catalog = mutableListOf(
            item("fex-2610", "FEXCore", "2610"),
            item("fex-2603", "FEXCore", "2603"),
            item("fex-custom", "FEXCore", "2612-PPA-unix", installed = true)
        )
        com.winlator.cmod.OnboardingActivity.appendBundledFexCoreIfAbsent(catalog)

        val bundled = catalog.firstOrNull { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_FEXCORE_ID }
        assertTrue(bundled != null)
        assertEquals("FEXCore", bundled!!.type)
        assertEquals(com.winlator.cmod.core.DefaultVersion.FEXCORE, bundled.name)
        assertTrue(bundled.installed)
        assertFalse(bundled.removable)
        assertTrue(bundled.bundled)

        val recommended = recommendedComponentIds(catalog)
        assertTrue(bundled.id in recommended)
        assertFalse("fex-2610" in recommended)

        val fexRows = filterOnboardingComponents(catalog, ComponentGroup.EMULATOR, "FEXCore", "", recommended)
        assertTrue(fexRows.any { it.id == bundled.id })
        assertTrue(fexRows.take(2).any { it.id == bundled.id })

        val installedRows = filterOnboardingComponents(catalog, ComponentGroup.INSTALLED, "all", "", recommended)
        assertTrue(installedRows.any { it.id == bundled.id })

        val searchRows = filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "2612", recommended)
        assertTrue(searchRows.any { it.id == bundled.id })
    }

    @Test
    fun bundledFexCoreCardDoesNotDuplicateInstalledExactOverride() {
        val catalog = mutableListOf(
            item("fex-override", "FEXCore", com.winlator.cmod.core.DefaultVersion.FEXCORE, installed = true)
        )
        com.winlator.cmod.OnboardingActivity.appendBundledFexCoreIfAbsent(catalog)
        assertEquals(1, catalog.size)
        assertEquals("fex-override", catalog.first().id)
    }

    @Test
    fun bundledComponentsUpsertUninstalledRemoteMatchesAndEmitBuiltInTag() {
        val catalog = mutableListOf(
            item("remote-dxvk-321", "DXVK", "3.2.1", installed = false),
            item("remote-dxvk-231", "DXVK", "2.3.1", installed = false),
            item("remote-dxvk-261", "DXVK", "2.6.1", installed = false),
            item("installed-box64-override", "Box64", com.winlator.cmod.core.DefaultVersion.BOX64, installed = true)
        )
        com.winlator.cmod.OnboardingActivity.appendBundledComponentsIfAbsent(catalog)

        // Uninstalled remote DXVK 3.2.1 is upgraded in-place to the bundled entry without duplicates
        val dxvk321 = catalog.filter { it.type == "DXVK" && it.name == "3.2.1" }
        assertEquals(1, dxvk321.size)
        assertEquals(com.winlator.cmod.OnboardingActivity.BUNDLED_DXVK_321_ID, dxvk321.first().id)
        assertTrue(dxvk321.first().installed)
        assertTrue(dxvk321.first().bundled)
        assertFalse(dxvk321.first().removable)

        // DXVK 2.3.1 is no longer bundled; an uninstalled remote entry is left as-is.
        val dxvk231 = catalog.filter { it.type == "DXVK" && it.name == "2.3.1" }
        assertEquals(1, dxvk231.size)
        assertEquals("remote-dxvk-231", dxvk231.first().id)
        assertFalse(dxvk231.first().bundled)

        // Installed external Box64 override stays intact and is not duplicated
        val box64Matches = catalog.filter { it.type == "Box64" && it.name == com.winlator.cmod.core.DefaultVersion.BOX64 }
        assertEquals(1, box64Matches.size)
        assertEquals("installed-box64-override", box64Matches.first().id)

        // Remaining bundled components are present and tagged consistently with ui_built_in
        assertTrue(catalog.any { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_DXVK_1103_ID && it.bundled })
        assertTrue(catalog.any { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_VKD3D_ID && it.bundled })
        assertTrue(catalog.any { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_FEXCORE_ID && it.bundled })
        assertTrue(catalog.any { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_WOWBOX64_ID && it.bundled })
        assertTrue(catalog.any { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_FREEDRENO_ID && it.bundled })

        val bundledTags = componentTagResIds("DXVK", "3.2.1", isRecommended = true, isBundled = true)
        assertTrue(R.string.ui_built_in in bundledTags)
        assertTrue(R.string.prism_comp_tag_dx9_11 in bundledTags)

        val externalTags = componentTagResIds("DXVK", "2.6.1", isRecommended = false, isBundled = false)
        assertFalse(R.string.ui_built_in in externalTags)

        val searchBuiltIn = filterOnboardingComponents(catalog, ComponentGroup.RECOMMENDED, "all", "内置", emptySet())
        assertTrue(searchBuiltIn.any { it.id == com.winlator.cmod.OnboardingActivity.BUNDLED_DXVK_321_ID })
        assertFalse(searchBuiltIn.any { it.id == "remote-dxvk-231" })
        assertFalse(searchBuiltIn.any { it.id == "remote-dxvk-261" })
    }
}

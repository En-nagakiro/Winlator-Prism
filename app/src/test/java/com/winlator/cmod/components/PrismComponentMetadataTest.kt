package com.winlator.cmod.components

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PrismComponentMetadataTest {
    private fun comp(
        name: String,
        desc: String = "",
        offlineReady: Boolean = true,
        deps: List<String> = emptyList()
    ): Component {
        val steps = if (offlineReady) {
            listOf(ComponentStep("override_dll", JSONObject().put("dll", "test").put("type", "native")))
        } else {
            listOf(ComponentStep("install_exe", JSONObject().put("url", "http://insecure.example/setup.exe")))
        }
        return Component(
            name = name,
            description = desc,
            provider = "test",
            status = "ready",
            dependencies = deps,
            steps = steps
        )
    }

    @Test
    fun categorizesKnownAndFallbackComponents() {
        assertEquals(PrismComponentCategory.VC_RUNTIME, PrismComponentMetadata.categorize("vcredist2022"))
        assertEquals(PrismComponentCategory.VC_RUNTIME, PrismComponentMetadata.categorize("vcredist2022_dll"))
        assertEquals(PrismComponentCategory.DIRECTX, PrismComponentMetadata.categorize("d3dx9"))
        assertEquals(PrismComponentCategory.DIRECTX, PrismComponentMetadata.categorize("cnc-ddraw"))
        assertEquals(PrismComponentCategory.AUDIO_VIDEO, PrismComponentMetadata.categorize("l3codecx"))
        assertEquals(PrismComponentCategory.AUDIO_VIDEO, PrismComponentMetadata.categorize("directshow"))
        assertEquals(PrismComponentCategory.DOTNET, PrismComponentMetadata.categorize("mono"))
        assertEquals(PrismComponentCategory.DOTNET, PrismComponentMetadata.categorize("dotnetcoredesktop8"))
        assertEquals(PrismComponentCategory.UI_SYSTEM, PrismComponentMetadata.categorize("gdiplus"))
        assertEquals(PrismComponentCategory.UI_SYSTEM, PrismComponentMetadata.categorize("unknown_future_lib"))
    }

    @Test
    fun matchesChineseSymptomKeywordsAndEnglishDescriptions() {
        val mp3 = comp("l3codecx", "MP3 codec")
        val ddraw = comp("cnc-ddraw", "DirectDraw wrapper")
        val dplay = comp("directplay", "DirectPlay")
        assertTrue(PrismComponentMetadata.matchesQuery(mp3, "BGM"))
        assertTrue(PrismComponentMetadata.matchesQuery(mp3, "无声"))
        assertTrue(PrismComponentMetadata.matchesQuery(mp3, "MP3"))
        assertTrue(PrismComponentMetadata.matchesQuery(ddraw, "花屏"))
        assertTrue(PrismComponentMetadata.matchesQuery(dplay, "联机"))
        assertFalse(PrismComponentMetadata.matchesQuery(ddraw, "dotnet"))
    }

    @Test
    fun visibleDescriptionsAndBundlesExcludeNamedGameTitles() {
        val forbiddenTitles = listOf("三国志", "星露谷", "泰拉瑞亚", "英雄无敌", "帝国时代", "红警")
        for ((key, info) in PrismComponentMetadata.catalogMeta) {
            for (title in forbiddenTitles) {
                assertFalse("Component $key titleZh must not contain $title", info.titleZh.contains(title))
                assertFalse("Component $key descZh must not contain $title", info.descZh.contains(title))
                assertFalse("Component $key keywords must not contain $title", info.keywords.contains(title))
            }
        }
        for (bundle in PrismComponentMetadata.fixBundles) {
            for (title in forbiddenTitles) {
                assertFalse("Bundle ${bundle.id} titleZh must not contain $title", bundle.titleZh.contains(title))
                assertFalse("Bundle ${bundle.id} descZh must not contain $title", bundle.descZh.contains(title))
                assertFalse("Bundle ${bundle.id} keywords must not contain $title", bundle.keywords.contains(title))
            }
        }
    }

    @Test
    fun filtersSixBundlesByCategoryAndQuery() {
        assertEquals(6, PrismComponentMetadata.filterBundles("", PrismComponentCategory.ALL).size)
        assertEquals(6, PrismComponentMetadata.filterBundles("", PrismComponentCategory.BUNDLES).size)
        assertTrue(PrismComponentMetadata.filterBundles("", PrismComponentCategory.VC_RUNTIME).isEmpty())

        val gal = PrismComponentMetadata.filterBundles("galgame", PrismComponentCategory.ALL)
        assertTrue(gal.any { it.id == "galgame_vn_pack" })

        val indie = PrismComponentMetadata.filterBundles("xna", PrismComponentCategory.BUNDLES)
        assertEquals(listOf("dotnet_indie_pack"), indie.map { it.id })
    }

    @Test
    fun filtersHidesDllVariantsAndRespectsOfflineOnlyAndInstalledOrder() {
        val vc = comp("vcredist2022", "VC++", offlineReady = false)
        val vcDll = comp("vcredist2022_dll", "VC++ DLL", offlineReady = true)
        val klite = comp("K-Lite", "K-Lite", offlineReady = false)
        val dx9 = comp("d3dx9", "DX9", offlineReady = true)
        val quartz = comp("quartz", "Quartz sub", offlineReady = true)

        val catalog = listOf(vc, vcDll, klite, dx9, quartz)
        val byName = catalog.associateBy { it.name }

        // _dll variant is hidden as standalone row, but used as install target for vcredist2022
        val all = PrismComponentMetadata.filterComponents(
            catalog = catalog,
            query = "",
            category = PrismComponentCategory.ALL,
            offlineOnly = false,
            installed = setOf("d3dx9"),
            byName = byName
        )
        assertFalse(all.any { it.name.endsWith("_dll") })
        assertEquals("d3dx9", all.first().name)
        assertEquals("K-Lite", all.last().name)

        // offlineOnly keeps vcredist2022 because vcredist2022_dll is offline-installable, drops K-Lite
        val offline = PrismComponentMetadata.filterComponents(
            catalog = catalog,
            query = "",
            category = PrismComponentCategory.ALL,
            offlineOnly = true,
            installed = emptySet(),
            byName = byName
        )
        assertTrue(offline.any { it.name == "vcredist2022" })
        assertFalse(offline.any { it.name == "K-Lite" })

        // INSTALLED category only returns installed items (including when *_dll is in installed set)
        val installedOnly = PrismComponentMetadata.filterComponents(
            catalog = catalog,
            query = "",
            category = PrismComponentCategory.INSTALLED,
            offlineOnly = false,
            installed = setOf("vcredist2022_dll"),
            byName = byName
        )
        assertEquals(listOf("vcredist2022"), installedOnly.map { it.name })
    }

    @Test
    fun resolvesBundleTargetsUsingDllVariantsAndDeduplicates() {
        val vc = comp("vcredist2022", "VC++", offlineReady = false)
        val vcDll = comp("vcredist2022_dll", "VC++ DLL", offlineReady = true)
        val dx9 = comp("d3dx9", "DX9", offlineReady = true)
        val klite = comp("K-Lite", "K-Lite", offlineReady = false)
        val byName = listOf(vc, vcDll, dx9, klite).associateBy { it.name }

        val bundle = PrismFixBundle(
            id = "test_pack",
            titleZh = "测试", titleEn = "Test",
            tagZh = "测试", tagEn = "Test",
            descZh = "", descEn = "", keywords = "",
            componentNames = listOf("vcredist2022", "vcredist2022_dll", "d3dx9", "K-Lite", "missing_comp")
        )
        val targets = PrismComponentMetadata.resolveBundleTargets(bundle, byName)
        assertEquals(listOf("vcredist2022_dll", "d3dx9"), targets.map { it.name })
    }

    @Test
    fun isZhHonorsAppCompatApplicationLocalesOverride() {
        val context = RuntimeEnvironment.getApplication()
        val previous = AppCompatDelegate.getApplicationLocales()
        try {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-CN"))
            assertTrue(PrismComponentMetadata.isZh(context))

            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
            assertFalse(PrismComponentMetadata.isZh(context))
        } finally {
            AppCompatDelegate.setApplicationLocales(previous)
        }
    }

    @Test
    fun loadsBundlesAndCatalogMetadataFromJsonAssetWithSafeFallback() {
        PrismComponentMetadata.resetCacheForTest()
        assertTrue(
            "Expected prism_components_metadata.json to load from catalog asset/resources",
            PrismComponentMetadata.isLoadedFromJson()
        )
        assertEquals(6, PrismComponentMetadata.fixBundles.size)
        assertEquals(117, PrismComponentMetadata.catalogMeta.size)
        assertEquals(
            mapOf("directshow" to "1", "directmusic" to "1"),
            PrismComponentMetadata.fixBundles.first { it.id == "bgm_video_pack" }.enableNativeWinComponents
        )
        assertTrue(PrismComponentMetadata.isSubComponent("quartz"))
        assertTrue(PrismComponentMetadata.isLegacy("vcredist6"))
        assertFalse(PrismComponentMetadata.isLegacy("vcredist2022"))

        // Malformed / invalid schemaVersion payloads are rejected cleanly.
        assertNull(PrismComponentMetadata.parseMetadataJson("{corrupt"))
        assertNull(PrismComponentMetadata.parseMetadataJson("""{"schemaVersion": 0, "fixBundles": []}"""))
        val custom = PrismComponentMetadata.parseMetadataJson(
            """
            {
              "schemaVersion": 1,
              "fixBundles": [
                {
                  "id": "custom_pack",
                  "titleZh": "自定义包",
                  "titleEn": "Custom Pack",
                  "tagZh": "测试",
                  "tagEn": "Test",
                  "descZh": "说明",
                  "descEn": "Desc",
                  "keywords": "test",
                  "componentNames": ["d3dx9"]
                }
              ],
              "catalogMeta": {
                "d3dx9": {
                  "titleZh": "DX9",
                  "descZh": "测试",
                  "category": "dx",
                  "keywords": "dx9"
                }
              }
            }
            """.trimIndent()
        )
        assertNotNull(custom)
        assertEquals(1, custom!!.fixBundles.size)
        assertEquals(PrismComponentCategory.DIRECTX, custom.catalogMeta["d3dx9"]?.category)
    }
}

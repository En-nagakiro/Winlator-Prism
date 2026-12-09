package com.winlator.cmod.ui.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrismPresetCatalogOrderingTest {

    private fun stubPreset(
        id: String,
        category: PresetCategory,
        tip: String = "tip"
    ) = PrismGamePreset(
        id = id,
        titleCn = id,
        titleEn = id,
        category = category,
        exeNames = listOf("$id.exe"),
        tipCn = tip
    )

    @Test
    fun pinsAutoMatchedPresetAtIndexZeroAndDeduplicatesWhenQueryIsBlank() {
        val hk = stubPreset("hollow_knight", PresetCategory.INDIE_LIGHT)
        val clannad = stubPreset("clannad", PresetCategory.GALGAME_VN)
        val san11 = stubPreset("san11_pk", PresetCategory.RETRO_STRATEGY)
        val sekiro = stubPreset("sekiro", PresetCategory.POPULAR_3D_STEAM)
        val filtered = listOf(hk, clannad, san11, sekiro)

        val ordered = orderCatalogForDisplay(
            filtered = filtered,
            bestMatch = PresetMatch(sekiro, 1000, MatchReason.STEAM_APP_ID),
            query = "",
            selectedCategory = null
        )

        assertEquals(listOf("sekiro", "hollow_knight", "clannad", "san11_pk"), ordered.map { it.id })
        assertEquals(ordered.size, ordered.map { it.id }.toSet().size)
    }

    @Test
    fun pinsOnlyWithinMatchingCategoryAndNeverHijacksOtherCategoryTabs() {
        val clannad = stubPreset("clannad", PresetCategory.GALGAME_VN)
        val steins = stubPreset("steins_gate", PresetCategory.GALGAME_VN)
        val witcher = stubPreset("witcher_3", PresetCategory.POPULAR_3D_STEAM)
        val sekiro = stubPreset("sekiro", PresetCategory.POPULAR_3D_STEAM)
        val match = PresetMatch(sekiro, 920, MatchReason.EXE_NAME)

        // Matching category tab: pins Sekiro to index 0 and deduplicates
        val sameCat = orderCatalogForDisplay(
            filtered = listOf(witcher, sekiro),
            bestMatch = match,
            query = "",
            selectedCategory = PresetCategory.POPULAR_3D_STEAM
        )
        assertEquals(listOf("sekiro", "witcher_3"), sameCat.map { it.id })

        // Unrelated category tab: must NOT inject Sekiro into Galgames
        val otherCat = orderCatalogForDisplay(
            filtered = listOf(clannad, steins),
            bestMatch = match,
            query = "",
            selectedCategory = PresetCategory.GALGAME_VN
        )
        assertEquals(listOf("clannad", "steins_gate"), otherCat.map { it.id })
        assertFalse(otherCat.any { it.id == "sekiro" })
    }

    @Test
    fun preservesNaturalSearchOrderWhenQueryIsNonBlankAndPinsOnWhitespaceOnlyQuery() {
        val hk = stubPreset("hollow_knight", PresetCategory.INDIE_LIGHT)
        val silksong = stubPreset("hollow_knight_silksong", PresetCategory.INDIE_LIGHT)
        val sekiro = stubPreset("sekiro", PresetCategory.POPULAR_3D_STEAM)
        val match = PresetMatch(sekiro, 1000, MatchReason.STEAM_APP_ID)

        val searchOrdered = orderCatalogForDisplay(
            filtered = listOf(hk, silksong),
            bestMatch = match,
            query = "空洞",
            selectedCategory = null
        )
        assertEquals(listOf("hollow_knight", "hollow_knight_silksong"), searchOrdered.map { it.id })

        // Even if matched preset is part of search results, search order is preserved without hijacking
        val searchWithMatch = orderCatalogForDisplay(
            filtered = listOf(hk, sekiro),
            bestMatch = match,
            query = "action",
            selectedCategory = null
        )
        assertEquals(listOf("hollow_knight", "sekiro"), searchWithMatch.map { it.id })

        // Whitespace-only query behaves like blank query and pins matched preset at index 0
        val blankSpace = orderCatalogForDisplay(
            filtered = listOf(hk, sekiro),
            bestMatch = match,
            query = "   ",
            selectedCategory = null
        )
        assertEquals(listOf("sekiro", "hollow_knight"), blankSpace.map { it.id })
    }

    @Test
    fun handlesNullMatchMissingFromFilteredRefreshedCopyAndDefensiveDeduplication() {
        val hk = stubPreset("hollow_knight", PresetCategory.INDIE_LIGHT)
        val sekiroOld = stubPreset("sekiro", PresetCategory.POPULAR_3D_STEAM, tip = "old")
        val sekiroFresh = stubPreset("sekiro", PresetCategory.POPULAR_3D_STEAM, tip = "fresh")

        // Null match preserves order & deduplicates duplicate IDs for Compose key safety
        val noMatch = orderCatalogForDisplay(
            filtered = listOf(hk, hk, sekiroFresh),
            bestMatch = null,
            query = "",
            selectedCategory = null
        )
        assertEquals(listOf("hollow_knight", "sekiro"), noMatch.map { it.id })

        // Prefers fresher filtered entry for same ID (e.g., after remote catalog refresh)
        val refreshed = orderCatalogForDisplay(
            filtered = listOf(hk, sekiroFresh),
            bestMatch = PresetMatch(sekiroOld, 1000, MatchReason.STEAM_APP_ID),
            query = "",
            selectedCategory = null
        )
        assertEquals("sekiro", refreshed.first().id)
        assertEquals("fresh", refreshed.first().tipCn)

        // Matched preset absent from filtered (e.g., cached remote match) still pins safely at index 0
        val absent = orderCatalogForDisplay(
            filtered = listOf(hk),
            bestMatch = PresetMatch(sekiroOld, 1000, MatchReason.STEAM_APP_ID),
            query = "",
            selectedCategory = null
        )
        assertEquals(listOf("sekiro", "hollow_knight"), absent.map { it.id })
        assertTrue(absent.map { it.id }.toSet().size == absent.size)
    }
}

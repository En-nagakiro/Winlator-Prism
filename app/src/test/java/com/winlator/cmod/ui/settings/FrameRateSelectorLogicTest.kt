package com.winlator.cmod.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameRateSelectorLogicTest {
    @Test
    fun resolvesPresetsAndCustomValuesAccurately() {
        assertEquals("0", resolveFrameRatePresetMode(""))
        assertEquals("0", resolveFrameRatePresetMode("0"))
        assertEquals("0", resolveFrameRatePresetMode("off"))
        assertEquals("30", resolveFrameRatePresetMode("30"))
        assertEquals("60", resolveFrameRatePresetMode(" 60 "))
        assertEquals("custom", resolveFrameRatePresetMode("45"))
        assertEquals("custom", resolveFrameRatePresetMode("90"))
        assertEquals("custom", resolveFrameRatePresetMode("120"))
    }

    @Test
    fun sanitizesAndNormalizesCustomFrameRateInput() {
        assertEquals("144", sanitizeCustomFrameRateInput("144 fps"))
        assertEquals("1234", sanitizeCustomFrameRateInput("123456"))
        assertEquals("", sanitizeCustomFrameRateInput("abc"))

        assertEquals("0", normalizedFrameRateValue(""))
        assertEquals("0", normalizedFrameRateValue("000"))
        assertEquals("90", normalizedFrameRateValue("090"))
        assertEquals("120", normalizedFrameRateValue("120"))
    }

    @Test
    fun keepsCustomOpenOnSelfEditsAndSyncsOnExternalReset() {
        // User opens Custom and clears the field -> emits "0", must stay open
        val cleared = FrameRateUiState(customOpen = true, customDraft = "", lastEmitted = "0")
        val afterClear = reconcileFrameRateExternalUpdate(cleared, "0")
        assertTrue(afterClear.customOpen)
        assertEquals("", afterClear.customDraft)

        // User types "60" inside Custom -> emits "60", must NOT snap-close
        val typed60 = FrameRateUiState(customOpen = true, customDraft = "60", lastEmitted = "60")
        val afterType60 = reconcileFrameRateExternalUpdate(typed60, "60")
        assertTrue(afterType60.customOpen)
        assertEquals("60", afterType60.customDraft)

        // External preset resets FPS from "90" -> "60": MUST close Custom and sync state
        val custom90 = initialFrameRateUiState("90")
        assertTrue(custom90.customOpen)
        val afterExternal60 = reconcileFrameRateExternalUpdate(custom90, "60")
        assertFalse(afterExternal60.customOpen)
        assertEquals("60", afterExternal60.customDraft)
        assertEquals("60", afterExternal60.lastEmitted)

        // External update to "144": opens Custom and updates draft
        val afterExternal144 = reconcileFrameRateExternalUpdate(afterExternal60, "144")
        assertTrue(afterExternal144.customOpen)
        assertEquals("144", afterExternal144.customDraft)
    }
}

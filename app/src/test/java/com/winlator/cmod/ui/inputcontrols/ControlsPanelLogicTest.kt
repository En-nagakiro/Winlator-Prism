package com.winlator.cmod.ui.inputcontrols

import com.winlator.cmod.inputcontrols.ControlsProfile
import com.winlator.cmod.inputcontrols.PrismControlsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ControlsPanelLogicTest {
    @Test
    fun previewAlphaRespectsOpacityAndIdleFadeMultiplier() {
        val full = effectivePreviewAlpha(opacityPercent = 100, idleFadeEnabled = true, simulateIdle = false)
        assertEquals(1.0f, full, 0.001f)

        val dimmed = effectivePreviewAlpha(opacityPercent = 100, idleFadeEnabled = true, simulateIdle = true)
        assertEquals(PrismControlsConfig.IDLE_FADE_MIN_MULTIPLIER, dimmed, 0.001f)

        // When idle fade is disabled, simulateIdle must have no effect
        val notDimmed = effectivePreviewAlpha(opacityPercent = 80, idleFadeEnabled = false, simulateIdle = true)
        assertEquals(0.80f, notDimmed, 0.001f)
    }

    @Test
    fun previewAlphaClampsBoundaryValuesSafely() {
        val zero = effectivePreviewAlpha(opacityPercent = 0, idleFadeEnabled = true, simulateIdle = true)
        assertTrue(zero >= 0.06f)

        val negative = effectivePreviewAlpha(opacityPercent = -50, idleFadeEnabled = false, simulateIdle = false)
        assertEquals(0.08f, negative, 0.001f)

        val overflow = effectivePreviewAlpha(opacityPercent = 250, idleFadeEnabled = false, simulateIdle = false)
        assertEquals(1.0f, overflow, 0.001f)
    }

    @Test
    fun profileElementCountCacheInvalidatesEvenWhenMtimeMatches() {
        val context = RuntimeEnvironment.getApplication()
        val profile = ControlsProfile(context, 9991)
        val file = ControlsProfile.getProfileFile(context, 9991)
        file.parentFile?.mkdirs()
        try {
            file.writeText("""{"id":9991,"name":"Test","elements":[{"type":"BUTTON"}]}""")
            val fixedMtime = 1_700_000_000_000L
            file.setLastModified(fixedMtime)
            assertEquals(1, profile.elementCount)

            // Simulate a same-second save where mtime is identical but file size changed
            file.writeText("""{"id":9991,"name":"Test","elements":[{"type":"BUTTON"},{"type":"D_PAD"},{"type":"STICK"}]}""")
            file.setLastModified(fixedMtime)
            assertEquals(3, profile.elementCount)
        } finally {
            file.delete()
        }
    }
}

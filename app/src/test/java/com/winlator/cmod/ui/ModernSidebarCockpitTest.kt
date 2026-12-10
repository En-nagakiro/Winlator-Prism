package com.winlator.cmod.ui

import com.winlator.cmod.R
import com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModernSidebarCockpitTest {

    @Test
    fun resolveSidebarHeaderModeMatchesAdaptiveTabPolicy() {
        // First default tab (mouse/input) shows the full cockpit + 2x2 quick tiles immediately on open
        assertEquals(SidebarHeaderMode.FULL_COCKPIT, resolveSidebarHeaderMode(R.id.LLSubInput))

        // Remaining settings tabs show the slim ~38dp live telemetry strip
        assertEquals(SidebarHeaderMode.SLIM_TELEMETRY, resolveSidebarHeaderMode(R.id.LLSubGraphics))
        assertEquals(SidebarHeaderMode.SLIM_TELEMETRY, resolveSidebarHeaderMode(R.id.LLSubScreen))
        assertEquals(SidebarHeaderMode.SLIM_TELEMETRY, resolveSidebarHeaderMode(R.id.LLSubFPS))

        // Task Manager and custom overlay tabs (e.g., Steam Friends -310) hide the header
        assertEquals(SidebarHeaderMode.NONE, resolveSidebarHeaderMode(R.id.LLSubTaskManager))
        assertEquals(SidebarHeaderMode.NONE, resolveSidebarHeaderMode(-310))
        assertEquals(SidebarHeaderMode.NONE, resolveSidebarHeaderMode(0))
    }

    @Test
    fun cameraSensitivityNormalizesClampsSnapsAndFormatsCleanly() {
        // Bounds clamping
        assertEquals(0.3f, normalizeCameraSensitivity(-2f), 0.0001f)
        assertEquals(0.3f, normalizeCameraSensitivity(0f), 0.0001f)
        assertEquals(0.3f, normalizeCameraSensitivity(0.29f), 0.0001f)
        assertEquals(2.5f, normalizeCameraSensitivity(2.51f), 0.0001f)
        assertEquals(2.5f, normalizeCameraSensitivity(9.9f), 0.0001f)

        // Non-finite fallback to 1.0x
        assertEquals(1.0f, normalizeCameraSensitivity(Float.NaN), 0.0001f)
        assertEquals(1.0f, normalizeCameraSensitivity(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(1.0f, normalizeCameraSensitivity(Float.NEGATIVE_INFINITY), 0.0001f)

        // 0.1 step snapping & US-locale formatting
        assertEquals(1.0f, normalizeCameraSensitivity(1.04f), 0.0001f)
        assertEquals(1.1f, normalizeCameraSensitivity(1.06f), 0.0001f)
        assertEquals(1.8f, normalizeCameraSensitivity(1.76f), 0.0001f)
        assertEquals("0.3×", formatCameraSensitivity(0.1f))
        assertEquals("1.0×", formatCameraSensitivity(1.0f))
        assertEquals("1.4×", formatCameraSensitivity(1.42f))
        assertEquals("2.5×", formatCameraSensitivity(3.0f))

        // Default check for reset chip visibility
        assertTrue(isDefaultCameraSensitivity(1.0f))
        assertTrue(isDefaultCameraSensitivity(1.04f))
        assertFalse(isDefaultCameraSensitivity(0.9f))
        assertFalse(isDefaultCameraSensitivity(1.1f))
        assertFalse(isDefaultCameraSensitivity(0.3f))
        assertFalse(isDefaultCameraSensitivity(2.5f))
    }

    @Test
    fun slimTelemetryFormattingHandlesLiveWfgAndWaitingStates() {
        val waiting = PrismLiveTelemetrySnapshot()
        assertEquals("-- FPS", formatCockpitFpsHeadline(waiting))
        assertEquals("--W · --°C", formatCockpitSlimPowerTemp(waiting))

        val native60 = PrismLiveTelemetrySnapshot(
            currentNativeFps = 59.8f,
            currentOutputFps = 59.8f,
            powerW = 4.24f,
            tempC = 39.2f,
            fgActive = false
        )
        assertEquals("60 FPS", formatCockpitFpsHeadline(native60))
        assertEquals("4.2W · 39°C", formatCockpitSlimPowerTemp(native60))

        val wfg120 = PrismLiveTelemetrySnapshot(
            currentNativeFps = 60.0f,
            currentOutputFps = 119.6f,
            powerW = 6.8f,
            tempC = 43.7f,
            fgActive = true,
            fgEngine = "WFG",
            fgMultiplier = 2
        )
        assertEquals("120 FPS", formatCockpitFpsHeadline(wfg120))
        assertEquals("6.8W · 44°C", formatCockpitSlimPowerTemp(wfg120))
    }
}

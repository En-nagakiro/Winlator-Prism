package com.winlator.cmod.ui

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.winlator.cmod.R
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SidebarFpsPlacementTest {
    @Test
    fun fpsLimiterControlIsPlacedInScreenPanelInsteadOfRenderingPanel() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.AppTheme)
        val root = LayoutInflater.from(context).inflate(R.layout.xserver_display_activity, null) as ViewGroup

        val fps = root.findViewById<View>(R.id.fps_limiter_control)
        assertNotNull("FPS limiter control must be present in the inflated sidebar", fps)
        assertTrue("Expected native FpsLimiterControl", fps is FpsLimiterControl)
        assertNull("Legacy FPS spinner row should be replaced", root.findViewById<View>(R.id.SPNativeFPS))

        var parent: View? = fps?.parent as? View
        var inScreen = false
        var inGraphics = false
        while (parent != null) {
            if (parent.id == R.id.LLSubScreen) inScreen = true
            if (parent.id == R.id.LLSubGraphics) inGraphics = true
            parent = parent.parent as? View
        }
        assertTrue("FPS limiter must live under the Screen/设置 panel (LLSubScreen)", inScreen)
        assertTrue("FPS limiter must no longer live under LLSubGraphics", !inGraphics)
    }
}

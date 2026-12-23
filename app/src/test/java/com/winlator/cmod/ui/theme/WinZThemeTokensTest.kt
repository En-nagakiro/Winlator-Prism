package com.winlator.cmod.ui.theme

import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WinZThemeTokensTest {

    @Test
    fun themeIdsPreserveLegacyAndSupportTitanium() {
        assertEquals(WinlatorThemeType.AUTO, WinlatorThemeType.fromId("auto"))
        assertEquals(WinlatorThemeType.AUTO, WinlatorThemeType.fromId(null))
        assertEquals(WinlatorThemeType.AUTO, WinlatorThemeType.fromId("unknown_id"))
        assertEquals(WinlatorThemeType.TITANIUM_LIGHT, WinlatorThemeType.fromId("titanium_light"))
        assertEquals(WinlatorThemeType.TITANIUM_DARK, WinlatorThemeType.fromId("titanium_dark"))
        assertEquals(WinlatorThemeType.WHITE, WinlatorThemeType.fromId("white"))
        assertEquals(WinlatorThemeType.BLACK, WinlatorThemeType.fromId("black"))
        assertEquals(WinlatorThemeType.AMOLED, WinlatorThemeType.fromId("amoled"))
        assertEquals(WinlatorThemeType.BLUE, WinlatorThemeType.fromId("blue"))
        assertEquals(WinlatorThemeType.RED, WinlatorThemeType.fromId("red"))
        assertEquals(WinlatorThemeType.PURPLE, WinlatorThemeType.fromId("purple"))
    }

    @Test
    fun fixedLightAndSystemResolutionCoverAllThemes() {
        assertNull(WinlatorThemeType.AUTO.fixedLight)
        assertTrue(WinlatorThemeType.AUTO.isLightFor(systemDark = false))
        assertFalse(WinlatorThemeType.AUTO.isLightFor(systemDark = true))

        assertEquals(true, WinlatorThemeType.TITANIUM_LIGHT.fixedLight)
        assertTrue(WinlatorThemeType.TITANIUM_LIGHT.isLightFor(systemDark = true))
        assertEquals(true, WinlatorThemeType.WHITE.fixedLight)
        assertTrue(WinlatorThemeType.WHITE.isLightFor(systemDark = true))

        listOf(
            WinlatorThemeType.TITANIUM_DARK,
            WinlatorThemeType.BLACK,
            WinlatorThemeType.AMOLED,
            WinlatorThemeType.BLUE,
            WinlatorThemeType.RED,
            WinlatorThemeType.PURPLE
        ).forEach { darkTheme ->
            assertEquals(false, darkTheme.fixedLight)
            assertFalse(darkTheme.isLightFor(systemDark = false))
            assertFalse(darkTheme.isLightFor(systemDark = true))
        }
    }

    @Test
    fun autoResolvesToProTitaniumAndPreservesLegacyPalettes() {
        val autoLight = winlatorColorScheme(WinlatorThemeType.AUTO, systemDark = false)
        assertEquals(Color(0xFFF5F5F7), autoLight.background)
        assertEquals(Color(0xFFFFFFFF), autoLight.surface)
        assertEquals(Color(0xFFE8E8ED), autoLight.surfaceVariant)
        assertEquals(Color(0xFF1D1D1F), autoLight.primary)
        assertEquals(Color(0xFFFFFFFF), autoLight.onPrimary)
        assertEquals(Color(0xFFD70015), autoLight.error)

        val autoDark = winlatorColorScheme(WinlatorThemeType.AUTO, systemDark = true)
        assertEquals(Color(0xFF000000), autoDark.background)
        assertEquals(Color(0xFF141416), autoDark.surface)
        assertEquals(Color(0xFF1E1E22), autoDark.surfaceVariant)
        assertEquals(Color(0xFFF5F5F7), autoDark.primary)
        assertEquals(Color(0xFF000000), autoDark.onPrimary)
        assertEquals(Color(0xFFFF453A), autoDark.error)

        assertEquals(autoLight, winlatorColorScheme(WinlatorThemeType.TITANIUM_LIGHT, systemDark = true))
        assertEquals(autoDark, winlatorColorScheme(WinlatorThemeType.TITANIUM_DARK, systemDark = false))

        // Legacy Ivory / Charcoal palettes must remain untouched
        val legacyWhite = winlatorColorScheme(WinlatorThemeType.WHITE, systemDark = true)
        assertEquals(Color(0xFFF6F3EC), legacyWhite.background)
        assertEquals(Color(0xFF8C6D46), legacyWhite.primary)

        val legacyBlack = winlatorColorScheme(WinlatorThemeType.BLACK, systemDark = false)
        assertEquals(Color(0xFF0F0F0D), legacyBlack.background)
        assertEquals(Color(0xFFD4BA8B), legacyBlack.primary)
    }

    @Test
    fun visualTokensDifferentiateProTitaniumAndLegacyThemes() {
        val proLight = prismVisualTokens(WinlatorThemeType.TITANIUM_LIGHT, systemDark = true)
        assertTrue(proLight.isProTitanium)
        assertTrue(proLight.isLight)
        assertEquals(2.dp, proLight.cardShadowElevation)
        assertEquals(Color(0xFF1D1D1F), proLight.switchCheckedTrack)
        assertEquals(Color(0xFFFFFFFF), proLight.switchCheckedThumb)
        assertEquals(Color(0xFF34C759), proLight.statusGreen)
        assertEquals(3, proLight.prismSpectralColors.size)

        val proDark = prismVisualTokens(WinlatorThemeType.TITANIUM_DARK, systemDark = false)
        assertTrue(proDark.isProTitanium)
        assertFalse(proDark.isLight)
        assertEquals(0.dp, proDark.cardShadowElevation)
        assertEquals(Color(0xFFF5F5F7), proDark.switchCheckedTrack)
        assertEquals(Color(0xFF000000), proDark.switchCheckedThumb)
        assertEquals(Color(0xFF30D158), proDark.statusGreen)

        val legacyCharcoal = prismVisualTokens(WinlatorThemeType.BLACK, systemDark = true)
        assertFalse(legacyCharcoal.isProTitanium)
        assertFalse(legacyCharcoal.isLight)
        assertEquals(Color(0xFFD4BA8B), legacyCharcoal.switchCheckedTrack)
    }

    @Test
    fun legacyThemeBridgeUsesFixedLightCorrectly() {
        val context = RuntimeEnvironment.getApplication()
        val prev = WinlatorThemeManager.currentTheme(context)
        try {
            // Simulate system night mode active; fixedLight themes must still report light
            context.resources.configuration.uiMode =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    Configuration.UI_MODE_NIGHT_YES

            WinlatorThemeManager.setTheme(context, WinlatorThemeType.TITANIUM_LIGHT)
            assertTrue(WinlatorThemeManager.isLightTheme(context))
            assertTrue(WinlatorLegacyTheme.isLight(context))
            assertTrue(WinlatorLegacyTheme.isProTitanium(context))

            WinlatorThemeManager.setTheme(context, WinlatorThemeType.TITANIUM_DARK)
            assertFalse(WinlatorThemeManager.isLightTheme(context))
            assertFalse(WinlatorLegacyTheme.isLight(context))
            assertTrue(WinlatorLegacyTheme.isProTitanium(context))

            WinlatorThemeManager.setTheme(context, WinlatorThemeType.WHITE)
            assertTrue(WinlatorThemeManager.isLightTheme(context))
            assertTrue(WinlatorLegacyTheme.isLight(context))
            assertFalse(WinlatorLegacyTheme.isProTitanium(context))
        } finally {
            WinlatorThemeManager.setTheme(context, prev)
        }
    }

    @Test
    fun autoThemeFollowsSystemNightConfiguration() {
        val context = RuntimeEnvironment.getApplication()
        val prev = WinlatorThemeManager.currentTheme(context)
        val originalUiMode = context.resources.configuration.uiMode
        try {
            WinlatorThemeManager.setTheme(context, WinlatorThemeType.AUTO)
            context.resources.configuration.uiMode =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    Configuration.UI_MODE_NIGHT_NO
            assertTrue(WinlatorThemeManager.isLightTheme(context))
            assertFalse(WinlatorThemeManager.isDarkBaseTheme(context))

            context.resources.configuration.uiMode =
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    Configuration.UI_MODE_NIGHT_YES
            assertFalse(WinlatorThemeManager.isLightTheme(context))
            assertTrue(WinlatorThemeManager.isDarkBaseTheme(context))
        } finally {
            context.resources.configuration.uiMode = originalUiMode
            WinlatorThemeManager.setTheme(context, prev)
        }
    }

    @Test
    fun themePreviewCoversEveryEnumValue() {
        WinlatorThemeType.values().forEach { theme ->
            val preview = winlatorThemePreview(theme)
            assertTrue("accent should be visible for $theme", preview.accent.alpha > 0f)
        }
    }

    @Test
    fun ingameSidebarOverlayResolvesTitaniumAndLegacyThemes() {
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_TitaniumLight, IngameSidebarThemeLayout.resolveOverlayStyle("auto", false))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_TitaniumDark, IngameSidebarThemeLayout.resolveOverlayStyle("auto", true))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_TitaniumLight, IngameSidebarThemeLayout.resolveOverlayStyle("titanium_light", true))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_TitaniumDark, IngameSidebarThemeLayout.resolveOverlayStyle("titanium_dark", false))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_White, IngameSidebarThemeLayout.resolveOverlayStyle("white", true))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_Black, IngameSidebarThemeLayout.resolveOverlayStyle("black", false))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_Amoled, IngameSidebarThemeLayout.resolveOverlayStyle("amoled", false))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_Blue, IngameSidebarThemeLayout.resolveOverlayStyle("blue", false))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_Red, IngameSidebarThemeLayout.resolveOverlayStyle("red", false))
        assertEquals(com.winlator.cmod.R.style.IngameSidebarTheme_Purple, IngameSidebarThemeLayout.resolveOverlayStyle("purple", false))
    }

    @Test
    fun shellControllerBumpsSlotVersionOnSameLambdaInstanceAndRestoresOwnerStack() {
        val controller = com.winlator.cmod.ui.PrismShellController()
        val libraryOwner = controller.registerOwner()
        val sharedLambda: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}

        assertTrue(controller.bind(libraryOwner, com.winlator.cmod.R.id.main_menu_shortcuts, actions = sharedLambda, slotKey = listOf(false)))
        val v1 = controller.slotVersion.longValue
        // Re-binding with the EXACT same ComposableLambda instance but a new slotKey (grid=true) must bump slotVersion
        assertTrue(controller.bind(libraryOwner, com.winlator.cmod.R.id.main_menu_shortcuts, actions = sharedLambda, slotKey = listOf(true)))
        val v2 = controller.slotVersion.longValue
        assertTrue("slotVersion must increment when slotKey flips false->true", v2 > v1)

        // Flipping back true->false with the same lambda reference must bump again
        assertTrue(controller.bind(libraryOwner, com.winlator.cmod.R.id.main_menu_shortcuts, actions = sharedLambda, slotKey = listOf(false)))
        val v3 = controller.slotVersion.longValue
        assertTrue("slotVersion must increment when slotKey flips true->false", v3 > v2)

        // Unchanged slotKey should NOT churn slotVersion
        assertTrue(controller.bind(libraryOwner, com.winlator.cmod.R.id.main_menu_shortcuts, actions = sharedLambda, slotKey = listOf(false)))
        assertEquals(v3, controller.slotVersion.longValue)

        // Secondary owner push + unbind must restore libraryOwner so it never gets locked out
        val detailOwner = controller.registerOwner()
        assertFalse(controller.bind(libraryOwner, com.winlator.cmod.R.id.main_menu_shortcuts, actions = sharedLambda, slotKey = listOf(true)))
        controller.unbind(detailOwner)
        assertTrue(controller.bind(libraryOwner, com.winlator.cmod.R.id.main_menu_shortcuts, actions = sharedLambda, slotKey = listOf(true)))
    }
}

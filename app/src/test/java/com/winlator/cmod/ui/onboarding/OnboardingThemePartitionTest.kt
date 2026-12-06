package com.winlator.cmod.ui.onboarding

import com.winlator.cmod.ui.theme.WinlatorThemeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingThemePartitionTest {

    @Test
    fun flagshipAndExtraThemesPartitionAllThemesWithoutLoss() {
        assertEquals(
            listOf(
                WinlatorThemeType.AUTO,
                WinlatorThemeType.TITANIUM_LIGHT,
                WinlatorThemeType.TITANIUM_DARK
            ),
            FlagshipThemes
        )
        assertEquals(
            listOf(
                WinlatorThemeType.WHITE,
                WinlatorThemeType.BLACK,
                WinlatorThemeType.AMOLED,
                WinlatorThemeType.BLUE,
                WinlatorThemeType.RED,
                WinlatorThemeType.PURPLE
            ),
            ExtraThemes
        )
        val combined = FlagshipThemes + ExtraThemes
        assertEquals(WinlatorThemeType.values().size, combined.size)
        assertEquals(WinlatorThemeType.values().toSet(), combined.toSet())
        assertTrue((FlagshipThemes.toSet() intersect ExtraThemes.toSet()).isEmpty())
    }
}

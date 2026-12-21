package com.winlator.cmod.ui.settings

import com.winlator.cmod.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceHardwareLabelsTest {
    @Test
    fun mapsKnownSocCodesCaseInsensitivelyAndStripsSuffixes() {
        assertEquals(R.string.prism_soc_snapdragon_8_gen_2, resolveSocDisplayNameRes("SM8550"))
        assertEquals(R.string.prism_soc_snapdragon_8_gen_2, resolveSocDisplayNameRes(" sm8550-ab "))
        assertEquals(R.string.prism_soc_dimensity_9300, resolveSocDisplayNameRes("MT6989"))
    }

    @Test
    fun mapsLatestFlagshipAndCrossVendorSocCodes() {
        assertEquals(R.string.prism_soc_snapdragon_8_elite_gen_6, resolveSocDisplayNameRes("SM8950"))
        assertEquals(R.string.prism_soc_snapdragon_8_elite_extreme_gen_6, resolveSocDisplayNameRes(" sm8975-ab "))
        assertEquals(R.string.prism_soc_exynos_2600, resolveSocDisplayNameRes("s5e9965"))
        assertEquals(R.string.prism_soc_dimensity_9600_pro, resolveSocDisplayNameRes("MT6995"))
        assertEquals(R.string.prism_soc_dimensity_9600m, resolveSocDisplayNameRes("MT6994"))
        assertEquals(R.string.prism_soc_dimensity_9500, resolveSocDisplayNameRes("MT6993"))
        assertEquals(R.string.prism_soc_tensor_g6, resolveSocDisplayNameRes("Tensor G6"))
    }

    @Test
    fun hidesUnknownOrMissingSocCodes() {
        assertNull(resolveSocDisplayNameRes(null))
        assertNull(resolveSocDisplayNameRes(""))
        assertNull(resolveSocDisplayNameRes("unknown"))
        assertNull(resolveSocDisplayNameRes("SM0000"))
    }
}

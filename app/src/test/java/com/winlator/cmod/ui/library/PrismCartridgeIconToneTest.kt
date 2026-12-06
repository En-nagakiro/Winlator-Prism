package com.winlator.cmod.ui.library

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PrismCartridgeIconToneTest {

    @Test
    fun classifiesDarkAndLightMonochromeSilhouettesWithoutAffectingColorfulOrOpaqueIcons() {
        assertEquals(CartridgeIconTone.NORMAL, classifyCartridgeIconTone(null))

        // Black silhouette on transparent background (e.g. default fallback icon) -> DARK_MONOCHROME_SILHOUETTE
        val darkSilhouette = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (y in 8 until 24) {
                for (x in 8 until 24) {
                    setPixel(x, y, Color.argb(255, 18, 18, 20))
                }
            }
        }
        assertEquals(CartridgeIconTone.DARK_MONOCHROME_SILHOUETTE, classifyCartridgeIconTone(darkSilhouette))

        // White silhouette on transparent background -> LIGHT_MONOCHROME_SILHOUETTE
        val lightSilhouette = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (y in 8 until 24) {
                for (x in 8 until 24) {
                    setPixel(x, y, Color.argb(255, 245, 245, 247))
                }
            }
        }
        assertEquals(CartridgeIconTone.LIGHT_MONOCHROME_SILHOUETTE, classifyCartridgeIconTone(lightSilhouette))

        // Colorful icon -> NORMAL (never tinted)
        val colorfulIcon = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (y in 6 until 26) {
                for (x in 6 until 26) {
                    setPixel(x, y, Color.argb(255, 210, 50, 40))
                }
            }
        }
        assertEquals(CartridgeIconTone.NORMAL, classifyCartridgeIconTone(colorfulIcon))

        // Two-tone black+white opaque emblem on transparent -> NORMAL (keeps internal contrast)
        val twoTone = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (y in 6 until 26) {
                for (x in 6 until 26) {
                    setPixel(x, y, if (x < 16) Color.BLACK else Color.WHITE)
                }
            }
        }
        assertEquals(CartridgeIconTone.NORMAL, classifyCartridgeIconTone(twoTone))

        // Fully opaque dark square (no transparent cutout) -> NORMAL
        val opaqueDark = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(20, 20, 22))
        }
        assertEquals(CartridgeIconTone.NORMAL, classifyCartridgeIconTone(opaqueDark))

        darkSilhouette.recycle()
        assertEquals(CartridgeIconTone.NORMAL, classifyCartridgeIconTone(darkSilhouette))
        lightSilhouette.recycle()
        colorfulIcon.recycle()
        twoTone.recycle()
        opaqueDark.recycle()
    }
}

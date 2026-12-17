package com.winlator.cmod.core

import com.winlator.cmod.container.Container
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.fexcore.FEXCorePresetManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class PrismRelaunchAndPerfFixesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultShaderCacheSizeIsRaisedTo1G() {
        val env = EnvVars(Container.DEFAULT_ENV_VARS)
        assertEquals("1G", env.get("MESA_SHADER_CACHE_MAX_SIZE"))
    }

    @Test
    fun fexSmallTscScaleAppliesOnlyToPerformanceAndExtremePresets() {
        assertEquals("", FEXCorePresetManager.getEnvVars(null, FEXCorePreset.STABILITY).get("FEX_SMALLTSCSCALE"))
        assertEquals("", FEXCorePresetManager.getEnvVars(null, FEXCorePreset.COMPATIBILITY).get("FEX_SMALLTSCSCALE"))
        assertEquals("", FEXCorePresetManager.getEnvVars(null, FEXCorePreset.INTERMEDIATE).get("FEX_SMALLTSCSCALE"))
        assertEquals("1", FEXCorePresetManager.getEnvVars(null, FEXCorePreset.PERFORMANCE).get("FEX_SMALLTSCSCALE"))
        assertEquals("1", FEXCorePresetManager.getEnvVars(null, FEXCorePreset.EXTREME).get("FEX_SMALLTSCSCALE"))
    }

    @Test
    fun audioPatchStampSkipsRepeatedScansAndInvalidatesOnChange() {
        WineAudioCompatPatcher.resetStampCacheForTesting()
        val dir = tempFolder.newFolder("audio-stamp")
        val dll = File(dir, "quartz.dll").apply { writeBytes(ByteArray(8192) { 0x11 }) }
        val stamp = File(dir, "stamps.txt")
        val calls = AtomicInteger(0)

        assertTrue(WineAudioCompatPatcher.patchFileWithStamp(dll, "quartz_v1", stamp) {
            calls.incrementAndGet()
            true
        })
        assertEquals(1, calls.get())

        // Second call with unchanged file size & timestamp must skip reading/patching completely.
        assertFalse(WineAudioCompatPatcher.patchFileWithStamp(dll, "quartz_v1", stamp) {
            calls.incrementAndGet()
            true
        })
        assertEquals(1, calls.get())

        // Persisted stamp survives a fresh JVM (cleared memory cache).
        WineAudioCompatPatcher.resetStampCacheForTesting()
        assertFalse(WineAudioCompatPatcher.patchFileWithStamp(dll, "quartz_v1", stamp) {
            calls.incrementAndGet()
            true
        })
        assertEquals(1, calls.get())

        // Updating the DLL size invalidates the stamp and triggers a re-check.
        dll.writeBytes(ByteArray(9000) { 0x22 })
        assertTrue(WineAudioCompatPatcher.patchFileWithStamp(dll, "quartz_v1", stamp) {
            calls.incrementAndGet()
            true
        })
        assertEquals(2, calls.get())
    }
}

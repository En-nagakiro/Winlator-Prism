package com.winlator.cmod.xenvironment.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PulseAudioStagingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun shouldCopyLibrariesSkipsWhenStampAndAllBinariesPresent() {
        val dir = tempFolder.newFolder("pulseaudio-gn")
        val stamp = "600:1700000000000:12345678"

        assertTrue(PulseAudioComponent.shouldCopyLibraries(dir, stamp, PulseAudioComponent.LIBRARY_NAMES))

        for (lib in PulseAudioComponent.LIBRARY_NAMES) {
            File(dir, lib).writeBytes(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))
        }
        PulseAudioComponent.writeLibrariesStamp(dir, stamp)

        assertFalse(PulseAudioComponent.shouldCopyLibraries(dir, stamp, PulseAudioComponent.LIBRARY_NAMES))
        // APK update invalidates stamp.
        assertTrue(PulseAudioComponent.shouldCopyLibraries(dir, "601:1700000009999:12345678", PulseAudioComponent.LIBRARY_NAMES))
        // Missing or zero-byte library invalidates staging.
        File(dir, PulseAudioComponent.LIBRARY_NAMES[1]).writeBytes(ByteArray(0))
        assertTrue(PulseAudioComponent.shouldCopyLibraries(dir, stamp, PulseAudioComponent.LIBRARY_NAMES))
    }
}

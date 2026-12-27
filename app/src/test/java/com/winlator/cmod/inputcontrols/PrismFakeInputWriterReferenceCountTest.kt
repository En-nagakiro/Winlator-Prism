package com.winlator.cmod.inputcontrols

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrismFakeInputWriterReferenceCountTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun oldWriterDestroyDoesNotDeleteOrTruncateNewSessionEventFile() {
        val dir = tempFolder.newFolder("dev_input_overlap")
        val event0 = File(dir, "event0")

        val oldWriter = FakeInputWriter(dir.absolutePath, 0)
        assertTrue(oldWriter.open())
        val oldState = GamepadState()
        oldState.triggerL = 1.0f
        oldWriter.writeGamepadState(oldState)
        val sizeBeforeNewSession = event0.length()
        assertTrue(sizeBeforeNewSession > 216L)

        // Old session is still registered; booting a new session must not truncate its event0.
        assertTrue(FakeInputWriter.prepareNeutralEventFile(event0))
        assertEquals(sizeBeforeNewSession, event0.length())

        val newWriter = FakeInputWriter(dir.absolutePath, 0)
        assertTrue(newWriter.open())
        val newState = GamepadState()
        newState.triggerR = 1.0f
        newWriter.writeGamepadState(newState)
        val sizeWithNewSession = event0.length()
        assertTrue(sizeWithNewSession > sizeBeforeNewSession)

        // Closing only the old writer must keep the shared path active for the new writer.
        oldWriter.close();
        assertTrue(FakeInputWriter.prepareNeutralEventFile(event0))
        assertEquals(sizeWithNewSession, event0.length())

        oldWriter.destroy()
        assertTrue("Destroying the old session must not delete event0 owned by the new writer",
            event0.exists())
        assertTrue(FakeInputWriter.prepareNeutralEventFile(event0))
        assertEquals(sizeWithNewSession, event0.length())

        newWriter.destroy()
        assertFalse("The last writer destroying event0 must delete it", event0.exists())
    }

    @Test
    fun overlappingOpenWritersDecrementReferenceCountOnlyOnceEach() {
        val dir = tempFolder.newFolder("dev_input_overlap_two")
        val event0 = File(dir, "event0")

        val first = FakeInputWriter(dir.absolutePath, 0)
        val second = FakeInputWriter(dir.absolutePath, 0)
        assertTrue(first.open())
        assertTrue(second.open())
        assertTrue(first.open()) // idempotent open must not increment twice

        first.destroy()
        assertTrue(event0.exists())
        assertTrue(FakeInputWriter.prepareNeutralEventFile(event0))
        assertTrue(event0.exists())

        second.destroy()
        assertFalse(event0.exists())
    }
}

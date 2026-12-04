package com.winlator.cmod.xserver

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.winlator.cmod.core.PrismCrashRecovery
import com.winlator.cmod.xconnector.XInputStream
import com.winlator.cmod.xconnector.XOutputStream
import com.winlator.cmod.xconnector.XStreamLock
import com.winlator.cmod.xserver.errors.BadValue
import com.winlator.cmod.xserver.events.Event
import com.winlator.cmod.xserver.requests.KeyboardRequests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    shadows = [
        UnicodeKeysymInjectionTest.DrawableShadow::class,
        UnicodeKeysymInjectionTest.InputStreamShadow::class,
        UnicodeKeysymInjectionTest.OutputStreamShadow::class
    ]
)
class UnicodeKeysymInjectionTest {

    @Implements(value = Drawable::class, isInAndroidSdk = false)
    class DrawableShadow {
        @Implementation
        fun allocate(width: Int, height: Int, format: Int): Long = 1L

        companion object {
            @JvmStatic
            @Implementation
            fun __staticInitializer__() {}
        }
    }

    @Implements(value = XInputStream::class, isInAndroidSdk = false)
    class InputStreamShadow {
        @Implementation
        fun nativeAllocate(fd: Int, capacity: Int): Long = 1L

        companion object {
            @JvmStatic
            @Implementation
            fun __staticInitializer__() {}
        }
    }

    @Implements(value = XOutputStream::class, isInAndroidSdk = false)
    class OutputStreamShadow {
        @Implementation
        fun nativeAllocate(fd: Int, capacity: Int): Long = 1L

        companion object {
            @JvmStatic
            @Implementation
            fun __staticInitializer__() {}
        }
    }

    private data class Received(val type: String, val keycode: Int)

    private class RecordingOutput(capacity: Int = 64 * 1024) : XOutputStream(-1, capacity) {
        val buffer: ByteBuffer = ByteBuffer.allocate(capacity).order(ByteOrder.LITTLE_ENDIAN)

        override fun lock(): XStreamLock = XStreamLock {}
        override fun writeByte(value: Byte) { buffer.put(value) }
        override fun writeShort(value: Short) { buffer.putShort(value) }
        override fun writeInt(value: Int) { buffer.putInt(value) }
        override fun writeLong(value: Long) { buffer.putLong(value) }
        override fun writePad(length: Int) { repeat(length) { buffer.put(0) } }
    }

    private class RequestInput(vararg bytes: Int) : XInputStream(-1, 64) {
        private val data = ByteBuffer.wrap(ByteArray(bytes.size) { bytes[it].toByte() })

        override fun readByte(): Byte = data.get()
        override fun readUnsignedByte(): Int = data.get().toInt() and 0xff
        override fun skip(length: Int) { data.position(data.position() + length) }
    }

    private class TestClient(server: XServer, output: XOutputStream) : XClient(1L, -1, server) {
        init {
            this.outputStream = output
        }
    }

    private class Harness {
        val server = XServer(ScreenInfo(640, 480), "egl", null)
        val output = RecordingOutput()
        val client = TestClient(server, output)

        init {
            val window = server.windowManager.createWindow(
                42, server.windowManager.rootWindow, 0, 0, 200, 200,
                WindowAttributes.WindowClass.INPUT_ONLY, null, 0, client
            )
            client.setEventListenerForWindow(window, Bitmask(Event.KEY_PRESS or Event.KEY_RELEASE))
            server.windowManager.mapWindow(window)
            server.windowManager.setFocus(window, WindowManager.FocusRevertTo.NONE)
            server.pointer.setPosition(10, 10)
        }

        fun take(): List<Received> {
            val buf = output.buffer
            val events = (0 until buf.position() / 32).map { i ->
                when (val code = buf.get(i * 32).toInt()) {
                    34 -> Received("MappingNotify", buf.get(i * 32 + 5).toInt() and 0xff)
                    2 -> Received("KeyPress", buf.get(i * 32 + 1).toInt() and 0xff)
                    3 -> Received("KeyRelease", buf.get(i * 32 + 1).toInt() and 0xff)
                    else -> Received("event $code", buf.get(i * 32 + 1).toInt() and 0xff)
                }
            }
            buf.clear()
            return events
        }

        fun keysyms(keycode: Int): List<Int> {
            val idx = (keycode - Keyboard.MIN_KEYCODE) * Keyboard.KEYSYMS_PER_KEYCODE
            return listOf(server.keyboard.keysyms[idx], server.keyboard.keysyms[idx + 1])
        }
    }

    private val keymapKeycodes = XKeycode.values().map { it.id.toInt() and 0xff }.toSet() + setOf(133, 134)
    private val spareKeycodeCount = (Keyboard.MIN_KEYCODE..Keyboard.MAX_KEYCODE).count { it !in keymapKeycodes }

    private fun Harness.typeRemapped(codePoint: Int, expectedKeysym: Int): Int {
        assertTrue(server.injectCharacter(codePoint))
        val events = take()
        val keycode = events.first().keycode
        assertEquals(
            listOf(
                Received("MappingNotify", keycode),
                Received("KeyPress", keycode),
                Received("KeyRelease", keycode)
            ),
            events
        )
        assertFalse("must be a spare keycode", keycode in keymapKeycodes)
        assertEquals(listOf(expectedKeysym, expectedKeysym), keysyms(keycode))
        return keycode
    }

    @Test
    fun getKeyboardMappingRepliesWithBothKeysymsAndCoversFullRange() {
        val h = Harness()
        KeyboardRequests.getKeyboardMapping(
            h.client,
            RequestInput(XKeycode.KEY_A.id.toInt(), 2, 0, 0),
            h.output
        )
        assertEquals(2, h.output.buffer.get(1).toInt())
        assertEquals(4, h.output.buffer.getInt(4))
        assertEquals(
            listOf('a', 'A', 's', 'S').map { it.code },
            (0 until 4).map { h.output.buffer.getInt(32 + 4 * it) }
        )
        assertEquals(32 + 4 * 4, h.output.buffer.position())

        h.output.buffer.clear()
        h.server.keyboard.setKeysyms(200.toByte(), 0x01004e2d, 0x01004e2d)
        KeyboardRequests.getKeyboardMapping(
            h.client,
            RequestInput(Keyboard.MIN_KEYCODE.toInt(), Keyboard.KEYS_COUNT.toInt(), 0, 0),
            h.output
        )
        assertEquals(Keyboard.KEYS_COUNT * 2, h.output.buffer.getInt(4))
        assertEquals(0x01004e2d, h.output.buffer.getInt(32 + 4 * ((200 - 8) * 2)))
        assertEquals(0x01004e2d, h.output.buffer.getInt(32 + 4 * ((200 - 8) * 2 + 1)))
        assertEquals(0, h.output.buffer.getInt(32 + 4 * ((255 - 8) * 2 + 1)))
    }

    @Test(expected = BadValue::class)
    fun getKeyboardMappingRejectsKeycodesPastMax() {
        val h = Harness()
        KeyboardRequests.getKeyboardMapping(h.client, RequestInput(250, 10, 0, 0), h.output)
    }

    @Test
    fun injectCharacterTypesCjkCyrillicLatin1AndSupplementaryEmoji() {
        val h = Harness()
        h.typeRemapped('п'.code, 0x0100043f)
        h.typeRemapped('中'.code, 0x01004e2d)
        h.typeRemapped(0x1f600, 0x0101f600)
        h.typeRemapped('é'.code, 0xe9)
        h.typeRemapped('ß'.code, 0xdf)
    }

    @Test
    fun injectCharacterReusesSpareKeycodeAndEvictsLruWithoutUsingMod4() {
        val h = Harness()
        val keycode = h.typeRemapped('中'.code, 0x01004e2d)
        assertTrue(h.server.injectCharacter('中'.code))
        assertEquals(
            listOf(Received("KeyPress", keycode), Received("KeyRelease", keycode)),
            h.take()
        )

        val h2 = Harness()
        val keycodes = (0 until spareKeycodeCount).map { h2.typeRemapped(0x4e00 + it, 0x01004e00 + it) }
        assertEquals(spareKeycodeCount, keycodes.toSet().size)
        assertTrue("keycodes above 127 are used", keycodes.any { it > 135 })
        assertFalse("Mod4 Super_L (133) must not be lent", 133 in keycodes)
        assertFalse("Mod4 Super_R (134) must not be lent", 134 in keycodes)

        assertTrue(h2.server.injectCharacter(0x4e00))
        h2.take()
        val evicted = h2.typeRemapped('п'.code, 0x0100043f)
        assertEquals(keycodes[1], evicted)
    }

    @Test
    fun injectCharacterUsesKeymapForAsciiShiftEnterAndRejectsControlChars() {
        val h = Harness()
        val a = XKeycode.KEY_A.id.toInt()
        val shift = XKeycode.KEY_SHIFT_L.id.toInt()
        val enter = XKeycode.KEY_ENTER.id.toInt()

        assertTrue(h.server.injectCharacter('a'.code))
        assertEquals(listOf(Received("KeyPress", a), Received("KeyRelease", a)), h.take())

        assertTrue(h.server.injectCharacter('A'.code))
        assertEquals(
            listOf(
                Received("KeyPress", shift), Received("KeyPress", a),
                Received("KeyRelease", a), Received("KeyRelease", shift)
            ),
            h.take()
        )

        assertTrue(h.server.injectCharacter('\n'.code))
        assertEquals(listOf(Received("KeyPress", enter), Received("KeyRelease", enter)), h.take())

        assertFalse(h.server.injectCharacter(0x07))
        assertFalse(h.server.injectCharacter(0xD800))
        assertEquals(emptyList<Received>(), h.take())
    }

    @Test
    fun keyboardOnKeyEventHandlesActionMultipleSoftKeyboardBursts() {
        val h = Harness()
        @Suppress("DEPRECATION")
        val textEvent = KeyEvent(SystemClock.uptimeMillis(), "hi 中", KeyCharacterMap.VIRTUAL_KEYBOARD, 0)
        assertTrue(h.server.keyboard.onKeyEvent(textEvent))

        val events = h.take()
        val kc = events.last().keycode
        assertNotEquals(XKeycode.KEY_SPACE.id.toInt(), kc)
        assertEquals(listOf(0x01004e2d, 0x01004e2d), h.keysyms(kc))
    }

    @Test
    fun deadKeysAndControlKeysymsDoNotCorruptPhysicalKeymap() {
        val h = Harness()
        val keyA = XKeycode.KEY_A.id.toInt()
        val original = h.keysyms(keyA)

        // Combining accent (dead key) and ISO control code must not overwrite KEY_A or emit MappingNotify.
        h.server.injectKeyPress(XKeycode.KEY_A, KeyCharacterMap.COMBINING_ACCENT or 0xB4)
        h.server.injectKeyRelease(XKeycode.KEY_A)
        h.server.injectKeyPress(XKeycode.KEY_A, 0x03)
        h.server.injectKeyRelease(XKeycode.KEY_A)

        val events = h.take()
        assertFalse("dead/control keysyms must not broadcast MappingNotify", events.any { it.type == "MappingNotify" })
        assertEquals(original, h.keysyms(keyA))
    }

    @Test
    fun nonLatin1PhysicalKeyEventRoutesThroughUnicodeSpareKeycodeWithoutClobberingPhysicalKey() {
        val h = Harness()
        val keyE = XKeycode.KEY_E.id.toInt()
        val originalE = h.keysyms(keyE)

        val euroDown = object : KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_E) {
            override fun getUnicodeChar(): Int = 0x20AC // '€'
        }
        assertTrue(h.server.keyboard.onKeyEvent(euroDown))

        val events = h.take()
        assertEquals(3, events.size)
        assertEquals("MappingNotify", events[0].type)
        assertEquals("KeyPress", events[1].type)
        assertEquals("KeyRelease", events[2].type)
        val spare = events[0].keycode
        assertNotEquals("must not overwrite physical KEY_E", keyE, spare)
        assertEquals(listOf(0x010020AC, 0x010020AC), h.keysyms(spare))
        assertEquals("physical KEY_E must remain intact", originalE, h.keysyms(keyE))
    }

    @Test
    fun crashRecoveryDetectsEventfdTooManyOpenFiles() {
        val hints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "C:\\Games\\Sekiro\\sekiro.exe",
            exeDir = null,
            recentLogText = "0128:err:esync:create_eventfd eventfd: Too many open files\n"
        )
        assertTrue(
            "expected ESYNC FD exhaustion hint, got: $hints",
            hints.any { it.message.contains("eventfd: Too many open files") && it.message.contains("WINEESYNC=0") }
        )
    }
}

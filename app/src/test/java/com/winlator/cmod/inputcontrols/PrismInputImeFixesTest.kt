package com.winlator.cmod.inputcontrols

import android.content.ClipData
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.display.AndroidKeyMapper
import com.winlator.cmod.display.NativeDisplayInputSink
import com.winlator.cmod.widget.NativeX11View
import com.winlator.cmod.widget.PrismImeBridgeView
import com.winlator.cmod.xserver.ScreenInfo
import com.winlator.cmod.xserver.XKeycode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    shadows = [
        PrismInputImeFixesTest.NativeX11ViewShadow::class
    ]
)
class PrismInputImeFixesTest {

    @Implements(value = NativeX11View::class, isInAndroidSdk = false)
    class NativeX11ViewShadow {
        companion object {
            @JvmStatic
            @Implementation
            fun __staticInitializer__() {}
        }
    }

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    // --- B6 / Ludashi #786: Resting triggers = 0 & independent L2 + R2 ---

    @Test
    fun restingTriggersStartAtZeroIncludingBipolarBootSample() {
        val controller = ExternalController()
        assertEquals(0.0f, controller.state.triggerL, 0.0001f)
        assertEquals(0.0f, controller.state.triggerR, 0.0001f)

        // Before any resting -1.0f sample arrives on a bipolar [-1, 1] axis, raw 0.0f must remain 0.0f (not 0.5f).
        assertEquals(0.0f, ExternalController.normalizeTriggerAxis(0.0f, -1.0f, 1.0f, 0.0f, false), 0.0001f)
        assertEquals(0.0f, ExternalController.normalizeTriggerAxis(-1.0f, -1.0f, 1.0f, 0.0f, false), 0.0001f)

        // Once resting negative samples are observed, bipolar [-1, 1] maps smoothly to [0, 1].
        assertEquals(0.0f, ExternalController.normalizeTriggerAxis(-1.0f, -1.0f, 1.0f, 0.0f, true), 0.0001f)
        assertEquals(0.5f, ExternalController.normalizeTriggerAxis(0.0f, -1.0f, 1.0f, 0.0f, true), 0.0001f)
        assertEquals(1.0f, ExternalController.normalizeTriggerAxis(1.0f, -1.0f, 1.0f, 0.0f, true), 0.0001f)

        val bipolarDevice = InputDeviceBuilderCompat.gamepadWithRanges(
            id = 11,
            name = "Generic DInput Controller",
            vendorId = 0x1234,
            productId = 0x5678,
            lMin = -1.0f,
            rMin = -1.0f
        )

        val bootZero = joystickMotionEvent(
            bipolarDevice,
            mapOf(MotionEvent.AXIS_LTRIGGER to 0.0f, MotionEvent.AXIS_RTRIGGER to 0.0f)
        )
        assertTrue(controller.updateStateFromMotionEvent(bootZero))
        assertEquals(0.0f, controller.state.triggerL, 0.0001f)
        assertEquals(0.0f, controller.state.triggerR, 0.0001f)
        assertFalse(controller.state.isPressed(ExternalController.IDX_BUTTON_L2.toInt()))
        assertFalse(controller.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
        bootZero.recycle()

        val restingNeg = joystickMotionEvent(
            bipolarDevice,
            mapOf(MotionEvent.AXIS_LTRIGGER to -1.0f, MotionEvent.AXIS_RTRIGGER to -1.0f)
        )
        controller.updateStateFromMotionEvent(restingNeg)
        assertEquals(0.0f, controller.state.triggerL, 0.0001f)
        assertEquals(0.0f, controller.state.triggerR, 0.0001f)
        restingNeg.recycle()

        val halfPulled = joystickMotionEvent(
            bipolarDevice,
            mapOf(MotionEvent.AXIS_LTRIGGER to 0.0f, MotionEvent.AXIS_RTRIGGER to 1.0f)
        )
        controller.updateStateFromMotionEvent(halfPulled)
        assertEquals(0.5f, controller.state.triggerL, 0.0001f)
        assertEquals(1.0f, controller.state.triggerR, 0.0001f)
        halfPulled.recycle()
    }

    @Test
    fun independentL2AndR2TriggersNeverCancelEachOther() {
        val controller = ExternalController()
        val xboxDevice = InputDeviceBuilderCompat.gamepadWithRanges(
            id = 12,
            name = "Xbox Wireless Controller",
            vendorId = 0x045E,
            productId = 0x0B13,
            lMin = 0.0f,
            rMin = 0.0f
        )

        // Hold both L2 (AXIS_LTRIGGER / AXIS_BRAKE) and R2 (AXIS_RTRIGGER / AXIS_GAS) simultaneously.
        val bothPressed = joystickMotionEvent(
            xboxDevice,
            mapOf(
                MotionEvent.AXIS_LTRIGGER to 1.0f,
                MotionEvent.AXIS_RTRIGGER to 1.0f,
                MotionEvent.AXIS_Z to 0.0f
            )
        )
        assertTrue(controller.updateStateFromMotionEvent(bothPressed))
        assertEquals(1.0f, controller.state.triggerL, 0.0001f)
        assertEquals(1.0f, controller.state.triggerR, 0.0001f)
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_L2.toInt()))
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
        bothPressed.recycle()

        // Release L2 while keeping R2 pressed via AXIS_GAS.
        val onlyR2 = joystickMotionEvent(
            xboxDevice,
            mapOf(
                MotionEvent.AXIS_LTRIGGER to 0.0f,
                MotionEvent.AXIS_BRAKE to 0.0f,
                MotionEvent.AXIS_RTRIGGER to 0.0f,
                MotionEvent.AXIS_GAS to 0.85f
            )
        )
        assertTrue(controller.updateStateFromMotionEvent(onlyR2))
        assertEquals(0.0f, controller.state.triggerL, 0.0001f)
        assertEquals(0.85f, controller.state.triggerR, 0.0001f)
        assertFalse(controller.state.isPressed(ExternalController.IDX_BUTTON_L2.toInt()))
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
        onlyR2.recycle()
    }

    @Test
    fun digitalJoyConTriggersStayPressedAcrossStickMotion() {
        val controller = ExternalController()
        val joyCon = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(13)
            .setName("Nintendo Switch Combined Joy-Cons")
            .setVendorId(0x057E)
            .setProductId(0x2008)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)
            .addMotionRange(MotionEvent.AXIS_X, InputDevice.SOURCE_JOYSTICK, -1.0f, 1.0f, 0.05f, 0.0f, 0.0f)
            .addMotionRange(MotionEvent.AXIS_Y, InputDevice.SOURCE_JOYSTICK, -1.0f, 1.0f, 0.05f, 0.0f, 0.0f)
            .build()

        val l2Down = keyEventForDevice(joyCon, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_L2)
        val r2Down = keyEventForDevice(joyCon, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R2)
        assertTrue(controller.updateStateFromKeyEvent(l2Down))
        assertTrue(controller.updateStateFromKeyEvent(r2Down))
        assertEquals(1.0f, controller.state.triggerL, 0.0001f)
        assertEquals(1.0f, controller.state.triggerR, 0.0001f)

        // Stick motion must not clear held digital L2/R2 triggers on Switch controllers.
        val stickMove = joystickMotionEvent(joyCon, mapOf(MotionEvent.AXIS_X to 0.7f))
        controller.updateStateFromMotionEvent(stickMove)
        assertEquals(1.0f, controller.state.triggerL, 0.0001f)
        assertEquals(1.0f, controller.state.triggerR, 0.0001f)
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_L2.toInt()))
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2.toInt()))
        stickMove.recycle()

        val l2Up = keyEventForDevice(joyCon, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_L2)
        assertTrue(controller.updateStateFromKeyEvent(l2Up))
        assertEquals(0.0f, controller.state.triggerL, 0.0001f)
        assertEquals(1.0f, controller.state.triggerR, 0.0001f)
    }

    // --- B6 / Ludashi #795: Physical controller detection ---

    @Test
    fun controllerDetectionAcceptsJoyConAndXboxAndRejectsKeyboardsAndXiaomi() {
        val joyConLeft = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(21)
            .setName("Joy-Con (L)")
            .setVendorId(0x057E)
            .setProductId(0x2006)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD)
            .setKeyboardType(InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC)
            .build()
        val joyConCombined = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(22)
            .setName("Nintendo Switch Combined Joy-Cons")
            .setVendorId(0x057E)
            .setProductId(0x2008)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)
            .build()
        val xboxSeriesUsb = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(23)
            .setName("Microsoft X-Box Series X|S Controller")
            .setVendorId(0x045E)
            .setProductId(0x0B12)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_JOYSTICK)
            .build()
        val xboxBt = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(24)
            .setName("Xbox Wireless Controller")
            .setVendorId(0x045E)
            .setProductId(0x02FD)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)
            .build()
        val usbKeyboardWithJoystickBit = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(25)
            .setName("Keychron K2 Mechanical Keyboard")
            .setVendorId(0x3434)
            .setProductId(0x0101)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_JOYSTICK)
            .setKeyboardType(InputDevice.KEYBOARD_TYPE_ALPHABETIC)
            .build()
        val microsoftMouse = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(26)
            .setName("Microsoft Bluetooth Mouse")
            .setVendorId(0x045E)
            .setProductId(0x0916)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_MOUSE or InputDevice.SOURCE_JOYSTICK)
            .build()
        val xiaomiUinput = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(27)
            .setName("uinput-xiaomi")
            .setExternal(false)
            .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)
            .build()

        assertTrue(ExternalController.isGameController(joyConLeft))
        assertTrue(ExternalController.isGameController(joyConCombined))
        assertTrue(ExternalController.isGameController(xboxSeriesUsb))
        assertTrue(ExternalController.isGameController(xboxBt))

        assertFalse(ExternalController.isGameController(usbKeyboardWithJoystickBit))
        assertFalse(ExternalController.isGameController(microsoftMouse))
        assertFalse(ExternalController.isGameController(xiaomiUinput))
    }

    @Test
    fun fakeInputWriterInitializesNeutralZeroAndWritesIndependentTriggers() {
        val dir = tempFolder.newFolder("dev_input")
        val writer = FakeInputWriter(dir.absolutePath, 0)
        assertTrue(writer.open())

        val eventFile = File(dir, "event0")
        val initialEvents = readEvdevEvents(eventFile)
        assertTrue(initialEvents.any { it.type == FakeInputWriter.EV_ABS && it.code == FakeInputWriter.ABS_BRAKE && it.value == 0 })
        assertTrue(initialEvents.any { it.type == FakeInputWriter.EV_ABS && it.code == FakeInputWriter.ABS_GAS && it.value == 0 })

        val state = GamepadState()
        state.triggerL = 1.0f
        state.triggerR = 1.0f
        writer.writeGamepadState(state)

        val allEvents = readEvdevEvents(eventFile)
        val delta = allEvents.drop(initialEvents.size)
        assertTrue(delta.any { it.type == FakeInputWriter.EV_ABS && it.code == FakeInputWriter.ABS_BRAKE && it.value == 255 })
        assertTrue(delta.any { it.type == FakeInputWriter.EV_ABS && it.code == FakeInputWriter.ABS_GAS && it.value == 255 })
        assertTrue(delta.last().type == FakeInputWriter.EV_SYN && delta.last().code == FakeInputWriter.SYN_REPORT)

        assertEquals(0, FakeInputWriter.triggerToEvdev(-0.5f))
        assertEquals(0, FakeInputWriter.triggerToEvdev(Float.NaN))
        assertEquals(255, FakeInputWriter.triggerToEvdev(1.5f))

        writer.close()
    }

    @Test
    fun prepareNeutralEventFileTruncatesStaleBytesAndRespectsActiveWriter() {
        val dir = tempFolder.newFolder("dev_input_boot")
        val event0 = File(dir, "event0")
        // Seed with stale garbage bytes from an unclean previous container shutdown.
        event0.writeBytes(ByteArray(512) { 0x5A })

        assertTrue(FakeInputWriter.prepareNeutralEventFile(event0))
        val neutralEvents = readEvdevEvents(event0)
        assertEquals(9, neutralEvents.size)
        assertEquals(216L, event0.length())
        assertTrue(neutralEvents.any { it.type == FakeInputWriter.EV_ABS && it.code == FakeInputWriter.ABS_BRAKE && it.value == 0 })
        assertTrue(neutralEvents.any { it.type == FakeInputWriter.EV_ABS && it.code == FakeInputWriter.ABS_GAS && it.value == 0 })
        assertTrue(neutralEvents.last().type == FakeInputWriter.EV_SYN && neutralEvents.last().code == FakeInputWriter.SYN_REPORT)

        // When a FakeInputWriter is actively open on event0, prepareNeutralEventFile must not truncate under it.
        val writer = FakeInputWriter(dir.absolutePath, 0)
        assertTrue(writer.open())
        val state = GamepadState()
        state.triggerR = 1.0f
        writer.writeGamepadState(state)
        val sizeWithInput = event0.length()
        assertTrue(sizeWithInput > 216L)

        assertTrue(FakeInputWriter.prepareNeutralEventFile(event0))
        assertEquals(sizeWithInput, event0.length())
        writer.close()
    }

    // --- P1 B7: Native Android Chinese IME Bridge ---

    @Test
    fun imeBridgeExposesValidTextEditorAndInputConnection() {
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val imeView = PrismImeBridgeView(context, inputSink, true)

        assertTrue(imeView.onCheckIsTextEditor())
        val editorInfo = EditorInfo()
        val conn = imeView.onCreateInputConnection(editorInfo)
        assertNotNull(conn)
        assertEquals(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
            editorInfo.inputType
        )
        assertEquals(0, editorInfo.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertTrue((editorInfo.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0)
        assertTrue((editorInfo.imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN) != 0)

        val tap = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        assertFalse(imeView.onTouchEvent(tap))
        tap.recycle()
        imeView.release()
    }

    @Test
    fun imeBridgeRoutesAsciiToX11KeycodesWithShift() {
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val events = mutableListOf<KeyRecord>()
        inputSink.keyMapper.addOnKeyListener(recordingKeyListener(events))

        val fakeClipboard = FakeClipboardBridge("keep-me")
        val imeView = PrismImeBridgeView(context, inputSink, true).apply {
            setClipboardBridge(fakeClipboard)
            setPasteTimingsForTest(0L, 0L, 0L, 50L)
        }

        assertEquals(PrismImeBridgeView.CommitRoute.ASCII_KEYS, PrismImeBridgeView.classifyRoute("Ab!1\n", true))
        val conn = imeView.onCreateInputConnection(EditorInfo())
        assertTrue(conn.commitText("Ab!\n", 1))

        // Clipboard must stay untouched for pure ASCII commits.
        assertEquals(0, fakeClipboard.writeCount)
        assertEquals("keep-me", fakeClipboard.currentText)

        // Verify expected shifted & unshifted key presses in order.
        val pressedKeycodes = events.filter { it.pressed }.map { it.keycode }
        assertEquals(
            listOf(
                XKeycode.KEY_SHIFT_L.id, XKeycode.KEY_A.id,
                XKeycode.KEY_B.id,
                XKeycode.KEY_SHIFT_L.id, XKeycode.KEY_1.id,
                XKeycode.KEY_ENTER.id
            ),
            pressedKeycodes
        )
        imeView.release()
    }

    @Test
    fun imeBridgeDefaultsChineseCjkToNativeX11UnicodeKeySymEvenWithClipboardEnabled() {
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val events = mutableListOf<KeyRecord>()
        inputSink.keyMapper.addOnKeyListener(recordingKeyListener(events))

        val fakeClipboard = FakeClipboardBridge("original-user-clip")
        val imeView = PrismImeBridgeView(context, inputSink, true).apply {
            setClipboardBridge(fakeClipboard)
        }

        val conn = imeView.onCreateInputConnection(EditorInfo())
        conn.setComposingText("nihao", 1)
        assertTrue(conn.commitText("你好世界", 1))

        // Must NOT touch Android clipboard or send Ctrl+V (games listen to WM_CHAR, not Ctrl+V).
        assertEquals(0, fakeClipboard.writeCount)
        assertEquals("original-user-clip", fakeClipboard.currentText)

        val presses = events.filter { it.pressed }
        assertEquals(4, presses.size)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '你'.code, presses[0].keysym)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '好'.code, presses[1].keysym)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '世'.code, presses[2].keysym)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '界'.code, presses[3].keysym)

        // Android 14+ (API 34) InputConnection.replaceText must also commit Chinese via X11 Unicode KeySym.
        events.clear()
        assertTrue(conn.replaceText(0, 5, "中文", 1, null))
        val replacePresses = events.filter { it.pressed }
        assertEquals(2, replacePresses.size)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '中'.code, replacePresses[0].keysym)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '文'.code, replacePresses[1].keysym)

        // TouchpadView must delegate InputConnection while IME is active instead of detaching Chinese IME.
        val touchpad = com.winlator.cmod.widget.TouchpadView(context, inputSink, android.os.Handler(Looper.getMainLooper()), {})
        touchpad.setImeBridgeView(imeView)
        assertFalse(touchpad.onCheckIsTextEditor())
        imeView.openIme()
        assertTrue(touchpad.onCheckIsTextEditor())
        val delegatedConn = touchpad.onCreateInputConnection(EditorInfo())
        assertNotNull(delegatedConn)
        events.clear()
        assertTrue(delegatedConn!!.commitText("游戏", 1))
        assertEquals(2, events.count { it.pressed })

        imeView.release()
    }

    @Test
    fun imeBridgeRoutesChineseCjkToClipboardPasteWhenExplicitlyEnabledAndRestoresPreviousClip() {
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val events = mutableListOf<KeyRecord>()
        inputSink.keyMapper.addOnKeyListener(recordingKeyListener(events))

        val fakeClipboard = FakeClipboardBridge("original-user-clip")
        val imeView = PrismImeBridgeView(context, inputSink, true).apply {
            setPreferClipboardPasteForCjk(true)
            setClipboardBridge(fakeClipboard)
            setPasteTimingsForTest(0L, 0L, 0L, 100L)
        }

        assertEquals(PrismImeBridgeView.CommitRoute.CLIPBOARD_PASTE, PrismImeBridgeView.classifyRoute("你好世界", true))
        val conn = imeView.onCreateInputConnection(EditorInfo())
        conn.setComposingText("nihao", 1)
        assertTrue(conn.commitText("你好世界", 1))

        assertEquals(1, fakeClipboard.writeCount)
        assertEquals("你好世界", fakeClipboard.currentText)
        assertEquals(PrismImeBridgeView.CLIP_LABEL, fakeClipboard.currentLabel)

        // Verify synthetic Ctrl+V down & up were injected into XServer.
        val pressed = events.filter { it.pressed }.map { it.keycode }
        val released = events.filter { !it.pressed }.map { it.keycode }
        assertEquals(listOf(XKeycode.KEY_CTRL_L.id, XKeycode.KEY_V.id), pressed)
        assertEquals(listOf(XKeycode.KEY_V.id, XKeycode.KEY_CTRL_L.id), released)

        // After restore delay, previous clipboard clip is restored cleanly.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(150L, TimeUnit.MILLISECONDS)
        assertEquals("original-user-clip", fakeClipboard.currentText)

        // If user/Wine writes a different clipboard entry before restore fires, do not overwrite it.
        events.clear()
        assertTrue(conn.commitText("中文测试", 1))
        fakeClipboard.simulateExternalCopy("copied-in-wine")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(150L, TimeUnit.MILLISECONDS)
        assertEquals("copied-in-wine", fakeClipboard.currentText)

        imeView.release()
    }

    @Test
    fun imeBridgeFallsBackToX11UnicodeKeySymWhenClipboardDisabled() {
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val events = mutableListOf<KeyRecord>()
        inputSink.keyMapper.addOnKeyListener(recordingKeyListener(events))

        val imeView = PrismImeBridgeView(context, inputSink, false)
        assertEquals(PrismImeBridgeView.CommitRoute.X11_KEYSYM_FALLBACK, PrismImeBridgeView.classifyRoute("中", false))
        assertEquals(PrismImeBridgeView.CommitRoute.X11_KEYSYM_FALLBACK, imeView.commitText("你好😀"))

        val presses = events.filter { it.pressed }
        assertEquals(3, presses.size)
        val keymapKeycodes = XKeycode.values().map { it.id.toInt() and 0xff }.toSet()
        for (press in presses) {
            val unsignedKc = press.keycode.toInt() and 0xff
            assertTrue("spare keycode must be in MIN..MAX", unsignedKc in AndroidKeyMapper.MIN_KEYCODE..AndroidKeyMapper.MAX_KEYCODE)
            assertFalse("spare keycode must not collide with physical keymap", unsignedKc in keymapKeycodes)
        }
        assertEquals("distinct characters in a burst must get distinct spare keycodes", 3, presses.map { it.keycode }.toSet().size)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '你'.code, presses[0].keysym)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or '好'.code, presses[1].keysym)
        assertEquals(PrismImeBridgeView.X11_UNICODE_KEYSYM_BASE or 0x1F600, presses[2].keysym)
        imeView.release()
    }

    @Test
    fun imeBridgeForwardsDeleteEnterAndNeverSwallowsGamepadOrSidebarKeys() {
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val events = mutableListOf<KeyRecord>()
        inputSink.keyMapper.addOnKeyListener(recordingKeyListener(events))

        val imeView = PrismImeBridgeView(context, inputSink, true)
        val conn = imeView.onCreateInputConnection(EditorInfo())

        // Deleting while composing trims composing buffer first without sending Backspace to Wine.
        conn.setComposingText("ni", 1)
        assertTrue(conn.deleteSurroundingText(1, 0))
        assertTrue(events.isEmpty())

        // Deleting past remaining composing buffer forwards remaining count as KEY_BKSP.
        assertTrue(conn.deleteSurroundingText(2, 0))
        assertEquals(listOf(XKeycode.KEY_BKSP.id), events.filter { it.pressed }.map { it.keycode })

        events.clear()
        assertTrue(conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
        assertTrue(conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)))
        assertEquals(listOf(XKeycode.KEY_ENTER.id), events.filter { it.pressed }.map { it.keycode })

        // Gamepad & sidebar keys must never be swallowed by the IME bridge.
        events.clear()
        val xbox = org.robolectric.shadows.InputDeviceBuilder.newBuilder()
            .setId(31)
            .setName("Xbox Wireless Controller")
            .setVendorId(0x045E)
            .setProductId(0x0B13)
            .setExternal(true)
            .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)
            .build()
        val gamepadA = keyEventForDevice(xbox, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        val guideKey = keyEventForDevice(xbox, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_MODE)
        val backKey = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)

        assertFalse(conn.sendKeyEvent(gamepadA))
        assertFalse(conn.sendKeyEvent(guideKey))
        assertFalse(conn.sendKeyEvent(backKey))
        assertTrue(events.isEmpty())

        // Hybrid BT keyboard reporting SOURCE_KEYBOARD | SOURCE_GAMEPAD must NOT be ignored for typing keys.
        val hybridKeyA = KeyEvent(
            100L, 100L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0, 0, -1, 0, 0,
            InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_GAMEPAD
        )
        assertFalse(PrismImeBridgeView.shouldIgnoreKeyEvent(hybridKeyA))
        assertTrue(PrismImeBridgeView.shouldIgnoreKeyEvent(gamepadA))

        imeView.release()
    }

    // --- B6 / Ludashi #793: X++ top-bar cursor mapping ---

    @Test
    fun nativeX11PointerMappingReachesTopEdgeYZeroWithoutClipping() {
        // Aspect-fit 16:9 guest (1280x720) on wider 2400x1080 display (horizontal pillarbox, vertical fits 0..1080).
        val topFit = NativeX11View.mapSurfacePointToScreen(1200f, 0f, 2400, 1080, 1280, 720, false)
        assertEquals(640, topFit[0])
        assertEquals(0, topFit[1])

        // Fullscreen stretched 1280x720 on 2400x1080 display: top-left & bottom-right corners map cleanly.
        val topLeftStretch = NativeX11View.mapSurfacePointToScreen(0f, 0f, 2400, 1080, 1280, 720, true)
        assertEquals(0, topLeftStretch[0])
        assertEquals(0, topLeftStretch[1])

        val bottomRightStretch = NativeX11View.mapSurfacePointToScreen(2400f, 1080f, 2400, 1080, 1280, 720, true)
        assertEquals(1279, bottomRightStretch[0])
        assertEquals(719, bottomRightStretch[1])

        // Negative/overshoot values clamp safely into [0, screen - 1].
        assertEquals(0, NativeX11View.clampPointerX(-50, 1280))
        assertEquals(0, NativeX11View.clampPointerY(-24, 720))
        assertEquals(1279, NativeX11View.clampPointerX(2000, 1280))
        assertEquals(719, NativeX11View.clampPointerY(999, 720))
    }

    @Test
    fun touchpadDirectTouchCompensatesTopBarOriginDeltaInAspectFitAndFullscreen() {
        val out = IntArray(2)
        // Case 1: Status bar / cutout offsets renderer view down by 80px relative to TouchpadView.
        // Tapping the top edge of the rendered surface (rawY = 80) must land on guest Y = 0.
        com.winlator.cmod.widget.TouchpadView.mapTouchPointToScreen(
            1200f, 80f,
            0, 0,
            0, 80,
            2400, 1080,
            1280, 720,
            false, out
        )
        assertEquals(640, out[0])
        assertEquals(0, out[1])

        // Bottom edge of renderer surface (rawY = 80 + 1080) maps cleanly to guest Y = 719.
        com.winlator.cmod.widget.TouchpadView.mapTouchPointToScreen(
            1200f, 1160f,
            0, 0,
            0, 80,
            2400, 1080,
            1280, 720,
            false, out
        )
        assertEquals(640, out[0])
        assertEquals(719, out[1])

        // Fullscreen stretched mode with horizontal cutout delta (+60px on renderer X) and top bar (+80px on renderer Y).
        com.winlator.cmod.widget.TouchpadView.mapTouchPointToScreen(
            60f, 80f,
            0, 0,
            60, 80,
            2340, 1000,
            1280, 720,
            true, out
        )
        assertEquals(0, out[0])
        assertEquals(0, out[1])

        // Case 2: Live TouchpadView direct-touch ACTION_DOWN with non-zero renderer origin delta.
        val context = RuntimeEnvironment.getApplication()
        val inputSink = NativeDisplayInputSink(ScreenInfo(1280, 720))
        val container = android.widget.FrameLayout(context)
        val stubRenderer = object : com.winlator.cmod.widget.XServerRendererView(context, inputSink) {
            override fun onPause() {}
            override fun onResume() {}
            override fun onDestroy() {}
            override fun toggleFullscreen() {}
            override fun isFullscreen(): Boolean = false
            override fun setCursorVisible(visible: Boolean) {}
            override fun setScreenOffsetYRelativeToCursor(relative: Boolean) {}
            override fun setMagnifierZoom(zoom: Float) {}
            override fun getMagnifierZoom(): Float = 1f
            override fun setUnviewableWMClasses(vararg classes: String) {}
            override fun onPointerMove(x: Short, y: Short) {}
            override fun requestRender() {}
            override fun queueEvent(action: Runnable) {}
            override fun onSurfaceChanged(width: Int, height: Int) {}
            override fun forceCleanup() {}
            override fun setPipMode(pipMode: Boolean) {}
            override fun setFrameRating(frameRating: Any) {}
            override fun setFpsLimit(fps: Int) {}
            override fun getFpsLimit(): Int = 0
        }
        inputSink.rendererView = stubRenderer
        val touchpad = com.winlator.cmod.widget.TouchpadView(context, inputSink, android.os.Handler(Looper.getMainLooper()), {})
        container.addView(stubRenderer)
        container.addView(touchpad)
        container.layout(0, 0, 2400, 1160)
        stubRenderer.layout(0, 80, 2400, 1160)
        touchpad.layout(0, 0, 2400, 1160)
        touchpad.setSimTouchScreen(true)

        val downAtRendererTop = MotionEvent.obtain(100L, 100L, MotionEvent.ACTION_DOWN, 1200f, 80f, 0)
        touchpad.onTouchEvent(downAtRendererTop)
        downAtRendererTop.recycle()
        assertEquals(640.toShort(), inputSink.pointerX)
        assertEquals(0.toShort(), inputSink.pointerY)
    }

    @Test
    fun touchpadViewDirectRightClickModeDispatchesRightTapAndDragAndResetsOnModeExit() {
        val activityController = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
        val activity = activityController.get()
        try {
            val delegate = NativeDisplayInputSink(ScreenInfo(1280, 720))
            val events = ArrayList<Pair<String, com.winlator.cmod.display.PointerButton>>()
            val sink = object : com.winlator.cmod.display.AndroidDisplayInputSink by delegate {
                override fun injectPointerButtonPress(button: com.winlator.cmod.display.PointerButton) {
                    events.add("press" to button)
                    delegate.injectPointerButtonPress(button)
                }

                override fun injectPointerButtonRelease(button: com.winlator.cmod.display.PointerButton) {
                    events.add("release" to button)
                    delegate.injectPointerButtonRelease(button)
                }
            }
            val touchpad = com.winlator.cmod.widget.TouchpadView(activity, sink, null, null)
            activity.setContentView(touchpad)
            touchpad.layout(0, 0, 1280, 720)
            touchpad.setSimTouchScreen(true)

            // Default left-click tap
            var down = MotionEvent.obtain(10L, 10L, MotionEvent.ACTION_DOWN, 200f, 200f, 0)
            var up = MotionEvent.obtain(10L, 40L, MotionEvent.ACTION_UP, 200f, 200f, 0)
            touchpad.onTouchEvent(down)
            touchpad.onTouchEvent(up)
            down.recycle()
            up.recycle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            assertEquals(
                listOf(
                    "press" to com.winlator.cmod.display.PointerButton.BUTTON_LEFT,
                    "release" to com.winlator.cmod.display.PointerButton.BUTTON_LEFT
                ),
                events
            )
            events.clear()

            // Enable right-click mode: single tap sends BUTTON_RIGHT
            touchpad.setDirectRightClickMode(true)
            assertTrue(touchpad.isDirectRightClickMode)
            down = MotionEvent.obtain(200L, 200L, MotionEvent.ACTION_DOWN, 300f, 300f, 0)
            up = MotionEvent.obtain(200L, 230L, MotionEvent.ACTION_UP, 300f, 300f, 0)
            touchpad.onTouchEvent(down)
            touchpad.onTouchEvent(up)
            down.recycle()
            up.recycle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            assertEquals(
                listOf(
                    "press" to com.winlator.cmod.display.PointerButton.BUTTON_RIGHT,
                    "release" to com.winlator.cmod.display.PointerButton.BUTTON_RIGHT
                ),
                events
            )
            events.clear()

            // Drag in right-click mode holds BUTTON_RIGHT and releases it cleanly when exiting direct touch
            down = MotionEvent.obtain(400L, 400L, MotionEvent.ACTION_DOWN, 400f, 400f, 0)
            val move = MotionEvent.obtain(400L, 420L, MotionEvent.ACTION_MOVE, 520f, 400f, 0)
            touchpad.onTouchEvent(down)
            touchpad.onTouchEvent(move)
            down.recycle()
            move.recycle()
            assertEquals(listOf("press" to com.winlator.cmod.display.PointerButton.BUTTON_RIGHT), events)

            // Switching off direct touch must release held BUTTON_RIGHT and reset right-click mode
            touchpad.setSimTouchScreen(false)
            assertFalse(touchpad.isDirectRightClickMode)
            assertEquals(
                listOf(
                    "press" to com.winlator.cmod.display.PointerButton.BUTTON_RIGHT,
                    "release" to com.winlator.cmod.display.PointerButton.BUTTON_RIGHT
                ),
                events
            )
        } finally {
            activityController.destroy()
        }
    }

    @Test
    fun androidKeyMapperHandlesUnicodeLendingLruEvictionActionMultipleAndDeadKeys() {
        val sink = NativeDisplayInputSink(ScreenInfo(640, 480))
        val events = ArrayList<Triple<String, Int, Int>>()
        sink.keyMapper.addOnKeyListener(object : AndroidKeyMapper.OnKeyListener {
            override fun onKeyPress(keycode: Byte, keysym: Int) {
                events.add(Triple("press", keycode.toInt() and 0xff, keysym))
            }

            override fun onKeyRelease(keycode: Byte) {
                events.add(Triple("release", keycode.toInt() and 0xff, 0))
            }
        })

        // ASCII, shifted ASCII, Enter, and control/surrogate rejection
        assertTrue(sink.injectCharacter('a'.code))
        assertEquals(
            listOf(
                Triple("press", XKeycode.KEY_A.id.toInt() and 0xff, 0),
                Triple("release", XKeycode.KEY_A.id.toInt() and 0xff, 0)
            ),
            events
        )
        events.clear()

        assertTrue(sink.injectCharacter('A'.code))
        assertEquals(
            listOf(
                Triple("press", XKeycode.KEY_SHIFT_L.id.toInt() and 0xff, 0),
                Triple("press", XKeycode.KEY_A.id.toInt() and 0xff, 0),
                Triple("release", XKeycode.KEY_A.id.toInt() and 0xff, 0),
                Triple("release", XKeycode.KEY_SHIFT_L.id.toInt() and 0xff, 0)
            ),
            events
        )
        events.clear()

        assertFalse(sink.injectCharacter(0x07))
        assertFalse(sink.injectCharacter(0xD800))
        assertTrue(events.isEmpty())

        // Unicode spare keycode lending, Mod4 reservation (133/134), reuse, and LRU eviction
        val keymapCodes = XKeycode.values().map { it.id.toInt() and 0xff }.toSet() + setOf(133, 134)
        val spareCount = (AndroidKeyMapper.MIN_KEYCODE..AndroidKeyMapper.MAX_KEYCODE).count { it !in keymapCodes }
        val lentCodes = (0 until spareCount).map { idx ->
            events.clear()
            val cp = 0x4e00 + idx
            assertTrue(sink.injectCharacter(cp))
            val kc = events.first().second
            assertEquals(0x01000000 or cp, events.first().third)
            assertFalse("Mod4/keymap code must not be lent", kc in keymapCodes)
            kc
        }
        assertEquals(spareCount, lentCodes.toSet().size)
        assertTrue("spare keycodes > 135 must be used", lentCodes.any { it > 135 })

        // Re-touch first lent codePoint -> next new character evicts the second (LRU)
        events.clear()
        assertTrue(sink.injectCharacter(0x4e00))
        assertEquals(lentCodes[0], events.first().second)
        events.clear()
        assertTrue(sink.injectCharacter('п'.code))
        assertEquals(lentCodes[1], events.first().second)
        assertEquals(0x0100043f, events.first().third)

        // ACTION_MULTIPLE soft keyboard burst
        events.clear()
        @Suppress("DEPRECATION")
        val burst = KeyEvent(SystemClock.uptimeMillis(), "hi 中", KeyCharacterMap.VIRTUAL_KEYBOARD, 0)
        assertTrue(sink.dispatchAndroidKeyEvent(burst))
        assertTrue(events.any { it.first == "press" && it.third == 0x01004e2d })

        // Dead keys / ISO control keysyms must not overwrite physical keymap
        val keyA = XKeycode.KEY_A.id.toInt() and 0xff
        val idxA = (keyA - AndroidKeyMapper.MIN_KEYCODE) * AndroidKeyMapper.KEYSYMS_PER_KEYCODE
        val origA = listOf(sink.keyMapper.keysyms[idxA], sink.keyMapper.keysyms[idxA + 1])
        sink.injectKeyPress(XKeycode.KEY_A, KeyCharacterMap.COMBINING_ACCENT or 0xB4)
        sink.injectKeyRelease(XKeycode.KEY_A)
        sink.injectKeyPress(XKeycode.KEY_A, 0x03)
        sink.injectKeyRelease(XKeycode.KEY_A)
        assertEquals(origA, listOf(sink.keyMapper.keysyms[idxA], sink.keyMapper.keysyms[idxA + 1]))

        // Non-Latin1 physical KeyEvent routes through spare keycode without clobbering physical KEY_E
        val keyE = XKeycode.KEY_E.id.toInt() and 0xff
        val idxE = (keyE - AndroidKeyMapper.MIN_KEYCODE) * AndroidKeyMapper.KEYSYMS_PER_KEYCODE
        val origE = listOf(sink.keyMapper.keysyms[idxE], sink.keyMapper.keysyms[idxE + 1])
        events.clear()
        val euroDown = object : KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_E) {
            override fun getUnicodeChar(): Int = 0x20AC
        }
        assertTrue(sink.dispatchAndroidKeyEvent(euroDown))
        assertEquals(2, events.size)
        assertNotEquals(keyE, events[0].second)
        assertEquals(0x010020AC, events[0].third)
        assertEquals(origE, listOf(sink.keyMapper.keysyms[idxE], sink.keyMapper.keysyms[idxE + 1]))
    }

    // --- B3: ContainerSessionGate abnormal-exit re-entry recovery ---

    @Test
    fun containerSessionGateRecoversStaleOwnedAndLegacyLocksWithoutPreemptingActiveEdits() {
        val containerId = 9042
        try {
            val alive = AtomicBoolean(true)
            val owner1 = Any()
            val token1 = ContainerSessionGate.startOrRecover(
                containerId,
                owner1,
                { alive.get() },
                { true }
            )
            assertNotEquals(0L, token1)
            assertTrue(ContainerSessionGate.isSessionActive(containerId))

            // While owner1 is alive, a second owner cannot steal the session lease.
            val owner2 = Any()
            assertEquals(
                0L,
                ContainerSessionGate.startOrRecover(containerId, owner2, { true }, { true })
            )

            // Simulate abnormal exit: owner1 liveness flips false without calling stop().
            alive.set(false)
            val token2 = ContainerSessionGate.startOrRecover(containerId, owner2, { true }, { false })
            assertNotEquals(0L, token2)
            assertNotEquals(token1, token2)

            // Stale stop with old token1 must not release owner2's active lease.
            assertFalse(ContainerSessionGate.stop(containerId, token1))
            assertTrue(ContainerSessionGate.isSessionActive(containerId))

            // Stopping with matching token2 releases the lease cleanly.
            assertTrue(ContainerSessionGate.stop(containerId, token2))
            assertFalse(ContainerSessionGate.isSessionActive(containerId))

            // Legacy unowned start(id) lock: blocked while Wine is alive, recovered when no Wine process exists.
            assertTrue(ContainerSessionGate.start(containerId))
            assertEquals(
                0L,
                ContainerSessionGate.startOrRecover(containerId, owner2, { true }, { true })
            )
            val recoveredToken = ContainerSessionGate.startOrRecover(containerId, owner2, { true }, { false })
            assertNotEquals(0L, recoveredToken)
            assertTrue(ContainerSessionGate.stop(containerId, recoveredToken))

            // Active component edit must never be preempted by startOrRecover.
            assertTrue(ContainerSessionGate.edit(containerId))
            assertEquals(
                0L,
                ContainerSessionGate.startOrRecover(containerId, owner2, { true }, { false })
            )
            ContainerSessionGate.edited(containerId)
        } finally {
            ContainerSessionGate.stop(containerId)
            ContainerSessionGate.edited(containerId)
            ContainerSessionGate.maintained()
        }
    }

    // --- Test helpers ---

    private data class KeyRecord(val pressed: Boolean, val keycode: Byte, val keysym: Int)

    private fun recordingKeyListener(out: MutableList<KeyRecord>): AndroidKeyMapper.OnKeyListener {
        return object : AndroidKeyMapper.OnKeyListener {
            override fun onKeyPress(keycode: Byte, keysym: Int) {
                out.add(KeyRecord(true, keycode, keysym))
            }

            override fun onKeyRelease(keycode: Byte) {
                out.add(KeyRecord(false, keycode, 0))
            }
        }
    }

    private class FakeClipboardBridge(initialText: String?) : PrismImeBridgeView.ClipboardBridge {
        var currentLabel: String? = if (initialText != null) "user" else null
        var currentText: String? = initialText
        var writeCount: Int = 0

        fun simulateExternalCopy(text: String) {
            currentLabel = "external"
            currentText = text
        }

        override fun snapshot(): ClipData? {
            val text = currentText ?: return null
            return ClipData.newPlainText(currentLabel ?: "", text)
        }

        override fun writeText(label: String, text: String): Boolean {
            currentLabel = label
            currentText = text
            writeCount++
            return true
        }

        override fun isCurrentClip(label: String, expectedText: String): Boolean {
            return currentLabel == label && currentText == expectedText
        }

        override fun restore(previousClip: ClipData?) {
            if (previousClip != null && previousClip.itemCount > 0) {
                currentLabel = previousClip.description?.label?.toString()
                currentText = previousClip.getItemAt(0).text?.toString()
            } else {
                currentLabel = null
                currentText = null
            }
        }
    }

    private data class EvdevEvent(val type: Short, val code: Short, val value: Int)

    private fun readEvdevEvents(file: File): List<EvdevEvent> {
        val bytes = file.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val result = mutableListOf<EvdevEvent>()
        while (buf.remaining() >= 24) {
            buf.long // tv_sec
            buf.long // tv_usec
            val type = buf.short
            val code = buf.short
            val value = buf.int
            result.add(EvdevEvent(type, code, value))
        }
        return result
    }

    private fun joystickMotionEvent(device: InputDevice, axes: Map<Int, Float>): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_UNKNOWN
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                for ((axis, value) in axes) {
                    setAxisValue(axis, value)
                }
            }
        )
        val event = MotionEvent.obtain(
            100L,
            100L,
            MotionEvent.ACTION_MOVE,
            1,
            props,
            coords,
            0,
            0,
            1.0f,
            1.0f,
            device.id,
            0,
            InputDevice.SOURCE_JOYSTICK,
            0
        )
        Shadows.shadowOf(event).setDevice(device)
        return event
    }

    private fun keyEventForDevice(device: InputDevice, action: Int, keyCode: Int): KeyEvent {
        val event = KeyEvent(
            100L,
            100L,
            action,
            keyCode,
            0,
            0,
            device.id,
            0,
            0,
            InputDevice.SOURCE_GAMEPAD
        )
        Shadows.shadowOf(event).setDevice(device)
        return event
    }

    private object InputDeviceBuilderCompat {
        fun gamepadWithRanges(
            id: Int,
            name: String,
            vendorId: Int,
            productId: Int,
            lMin: Float,
            rMin: Float
        ): InputDevice {
            return org.robolectric.shadows.InputDeviceBuilder.newBuilder()
                .setId(id)
                .setName(name)
                .setVendorId(vendorId)
                .setProductId(productId)
                .setExternal(true)
                .setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)
                .addMotionRange(MotionEvent.AXIS_LTRIGGER, InputDevice.SOURCE_JOYSTICK, lMin, 1.0f, 0.0f, 0.0f, 0.0f)
                .addMotionRange(MotionEvent.AXIS_BRAKE, InputDevice.SOURCE_JOYSTICK, lMin, 1.0f, 0.0f, 0.0f, 0.0f)
                .addMotionRange(MotionEvent.AXIS_RTRIGGER, InputDevice.SOURCE_JOYSTICK, rMin, 1.0f, 0.0f, 0.0f, 0.0f)
                .addMotionRange(MotionEvent.AXIS_GAS, InputDevice.SOURCE_JOYSTICK, rMin, 1.0f, 0.0f, 0.0f, 0.0f)
                .build()
        }
    }
}
